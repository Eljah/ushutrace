#!/usr/bin/env bash
# Run in Cloud Shell as an administrator of the game's own project.
set -euo pipefail
cd "$(dirname "$0")"
project=ushutrace
number=349405259296
region=europe-west1
service=ushutrace
origin=https://eljah.github.io
url="https://$service-$number.$region.run.app"
firebase=https://firebase.googleapis.com/v1beta1
identity=https://identitytoolkit.googleapis.com
rules=https://firebaserules.googleapis.com/v1
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
die() { echo "$*" >&2; exit 1; }
gc() { gcloud --project="$project" --quiet "$@"; }
[[ "$(gc projects describe "$project" --format='value(projectNumber)')" == "$number" ]] ||
  die "Expected project ushutrace (349405259296). Check gcloud auth list."
gc billing projects describe "$project" --format=json | jq -e '.billingEnabled == true' >/dev/null ||
  die "Link an active billing account first: https://console.cloud.google.com/billing/linkedaccount?project=ushutrace"
echo "Project $project ($number), $region. Cloud Run, Firebase Auth and Firestore may incur charges."
gc services enable run.googleapis.com iam.googleapis.com cloudbuild.googleapis.com \
  artifactregistry.googleapis.com firebase.googleapis.com firestore.googleapis.com \
  firebaserules.googleapis.com identitytoolkit.googleapis.com apikeys.googleapis.com

# Refuse to replace a service that isn't ours. Never switch gcloud's default project.
existing=$(gc run services list --region="$region" --format=json |
  jq -c --arg name "$service" '.[] | select(.metadata.name == $name)')
if [[ -n "$existing" ]]; then
  jq -e '.metadata.labels["ushu-module"] == "progress"' <<<"$existing" >/dev/null ||
    die "The existing Cloud Run service is not marked ushu-module=progress. No changes made to it."
fi

# Google API calls use the logged-in account. Keep the access token out of command lines and logs.
token=$(gc auth print-access-token)
request() {
  local method=$1 uri=$2 status
  local -a args=()
  if [[ $# -eq 3 ]]; then args=(-H "Content-Type: application/json" --data-binary "$3"); fi
  status=$(curl -sS --max-time 90 --output "$tmp/result" -w '%{http_code}' -X "$method" \
    -H "X-Goog-User-Project: $project" -H @- "${args[@]}" "$uri" <<< "Authorization: Bearer $token")
  case "$status" in
    2??) ;;
    404) [[ "$method" == GET ]] || die "Resource missing on $method $uri" ;;
    400) [[ "$method" == GET ]] && jq -e '.error.message | contains("CONFIGURATION_NOT_FOUND")' "$tmp/result" >/dev/null ||
         { jq -r '.error.message' "$tmp/result" >&2; die "Failed $method $uri"; }
         status=404 ;;
    *) jq -r '.error.message' "$tmp/result" >&2 || true
       die "HTTP $status on $method $uri. Check permissions and Firebase terms at https://console.firebase.google.com/" ;;
  esac
  code=$status
}
operation() {
  local name
  name=$(jq -er '.name | select(startswith("operations/"))' "$tmp/result")
  for i in {1..60}; do
    if jq -e '.done == true' "$tmp/result" >/dev/null; then
      if jq -e '.error' "$tmp/result" >/dev/null; then
        jq -r '.error.message' "$tmp/result" >&2; die "Firebase operation failed."
      fi
      return
    fi
    sleep 3
    request GET "$firebase/$name"
  done
  die "Firebase operation still pending. Rerun after it finishes."
}

request GET "$firebase/projects/$project"
if [[ $code == 404 ]]; then
  request POST "$firebase/projects/$project:addFirebase"
  operation
fi

# Only create a missing default database. Keep existing location, data and client policies.
database=$(gc firestore databases list --format=json |
  jq -c '.[] | select(.name | endswith("/databases/(default)"))')
if [[ -z "$database" ]]; then
  gc firestore databases create --database='(default)' --location="$region" --type=firestore-native --edition=standard
else
  jq -e '.type == "FIRESTORE_NATIVE"' <<<"$database" >/dev/null ||
    die "Default database is not Firestore Native. Existing database left intact."
fi
request GET "$rules/projects/$project/releases/cloud.firestore"
if [[ $code == 404 ]]; then
  # Creating a new release is intentionally different from updating any existing rules.
  request POST "$rules/projects/$project/rulesets" "$(jq -cn --rawfile content firestore.rules \
    '{source:{files:[{name:"firestore.rules",content:$content}]}}')"
  ruleset=$(jq -er '.name' "$tmp/result")
  request POST "$rules/projects/$project/releases" "$(jq -cn --arg name "projects/$project/releases/cloud.firestore" \
    --arg ruleset "$ruleset" '{name:$name,rulesetName:$ruleset}')"
else
  ruleset=$(jq -er '.rulesetName' "$tmp/result")
  request GET "$rules/$ruleset"
  # Recognize a locked database. For custom policies stop before enabling any new sign-in method.
  jq -er '.source.files[].content' "$tmp/result" | sed -E 's|//.*$||' | tr -d '[:space:]' > "$tmp/active"
  tr -d '[:space:]' <firestore.rules >"$tmp/locked"
  if ! cmp -s "$tmp/active" "$tmp/locked" && [[ ${USHU_RULES_REVIEWED:-} != yes ]]; then
    die "Existing Firestore rules left untouched. Check that all clients are denied access to ushuProgress/*, then run USHU_RULES_REVIEWED=yes bash server/deploy.sh."
  fi
fi

config="$identity/admin/v2/projects/$project/config"
request GET "$config"
if [[ $code == 404 ]]; then
  request POST "$identity/v2/projects/$project/identityPlatform:initializeAuth"
  request GET "$config"
fi
[[ $code == 200 ]] || die "Check Firebase Authentication in Firebase console and rerun."
# Preserve passwordless e-mail settings if already enabled. Only append missing authorized origins.
mask=""
body='{}'
if ! jq -e '.signIn.email.enabled' "$tmp/result" >/dev/null; then
  mask=signIn.email.enabled,signIn.email.passwordRequired
  body='{"signIn":{"email":{"enabled":true,"passwordRequired":true}}}'
fi
if ! jq -e '(.authorizedDomains // []) | index("eljah.github.io")' "$tmp/result" >/dev/null; then
  mask="${mask:+$mask,}authorizedDomains"
  body=$(jq -c --argjson patch "$body" '$patch + {authorizedDomains:((.authorizedDomains // []) + ["eljah.github.io"])}' "$tmp/result")
fi
if [[ -n "$mask" ]]; then request PATCH "$config?updateMask=$mask" "$body"; fi

request GET "$firebase/projects/$project/webApps?pageSize=100"
[[ $code == 200 ]] || die "Cannot list Firebase web apps."
app=$(jq -r '[.apps[]? | select(.displayName=="UshuTrace Pages" and .state!="DELETED")][0].appId // empty' "$tmp/result")
if [[ -z "$app" ]]; then
  request POST "$firebase/projects/$project/webApps" '{"displayName":"UshuTrace Pages"}'
  operation
  app=$(jq -er '.response.appId' "$tmp/result")
fi
[[ $app == "1:$number:web:"* ]] || die "Unexpected Firebase app ID."
request GET "$firebase/projects/$project/webApps/$app/config"
key=$(jq -er --arg p "$project" 'select(.projectId==$p) | .apiKey | select(length>10)' "$tmp/result")
unset token

# Isolate the runtime identity from the build identity. Neither needs a JSON key.
account() {
  local id=$1 addr="$1@$project.iam.gserviceaccount.com"
  local current
  current=$(gc iam service-accounts list --format=json | jq -r --arg addr "$addr" '.[] | select(.email == $addr) | .displayName')
  if [[ -n "$current" && "$current" != "UshuTrace $id" ]]; then
    die "Unexpected existing service account $addr. Review the project before deploying."
  elif [[ -z "$current" ]]; then
    gc iam service-accounts create "$id" --display-name="UshuTrace $id"
  fi
  shift
  for role in "$@"; do
    for delay in 0 5 10 20; do
      sleep "$delay"
      if gc projects add-iam-policy-binding "$project" --condition=None --role="roles/$role" \
          --member="serviceAccount:$addr" >/dev/null; then break; fi
      if [[ $delay == 20 ]]; then die "Cannot bind role $role to $addr."; fi
    done
  done
}
account ushu-progress datastore.user firebaseauth.viewer
account ushu-build run.builder
gc run deploy "$service" --source=. --region="$region" \
  --service-account="ushu-progress@$project.iam.gserviceaccount.com" \
  --build-service-account="projects/$project/serviceAccounts/ushu-build@$project.iam.gserviceaccount.com" \
  --update-labels=ushu-module=progress --no-invoker-iam-check \
  --min-instances=0 --max-instances=2 --cpu=1 --memory=512Mi --concurrency=8 --timeout=60 \
  --update-env-vars="GOOGLE_CLOUD_PROJECT=$project,FIREBASE_WEB_API_KEY=$key,FIREBASE_WEB_APP_ID=$app"

curl -fsS --retry 4 --retry-all-errors -H "Origin: $origin" "$url/v1/config" |
  jq -e --arg app "$app" '.firebase.appId==$app' >/dev/null
[[ $(curl -sS -o /dev/null -w '%{http_code}' -H "Origin: $origin" "$url/v1/progress") == 401 ]] ||
  die "Expected HTTP 401 on unauthenticated progress request."
echo "Ready: $url/v1/config"
echo "Email/password enabled. Optional Google login: https://console.firebase.google.com/project/$project/authentication/providers"
echo "Game: $origin/ushutrace/?lang=ru"
