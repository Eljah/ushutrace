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
# APIs and IAM bindings become usable asynchronously. Don't retry unrelated failures
# (in particular errors in builds) or blind-retry non-idempotent creation calls.
retry_gc() {
  local delay err
  err=$(mktemp "$tmp/gcloud.XXXXXX")
  for delay in 0 5 10 20 30 60 90; do
    sleep "$delay"
    if gc "$@" 2>"$err"; then cat "$err" >&2; return 0; fi
    cat "$err" >&2
    grep -Eiq 'SERVICE_DISABLED|has not been used in project|please wait a few minutes|service account .*(does not exist|not found)|service agent .*permission|permission.*service agent|build service account .*permission|permission .*(storage.objects.get|artifactregistry.repositories.uploadArtifacts|iam.serviceAccounts.actAs)' "$err" || return 1
  done
  return 1
}
[[ -f check-live.sh && -f firestore.rules && -f Dockerfile && -f pom.xml && -d src ]] ||
  die "Incomplete server checkout. Refresh the server directory first."
[[ "$(gc projects describe "$project" --format='value(projectNumber)')" == "$number" ]] ||
  die "Expected project ushutrace (349405259296). Check gcloud auth list."
gc billing projects describe "$project" --format=json | jq -e '.billingEnabled == true' >/dev/null ||
  die "Link an active billing account first: https://console.cloud.google.com/billing/linkedaccount?project=ushutrace"
echo "Project $project ($number), $region. Cloud Run, Firebase Auth and Firestore may incur charges."
gc services enable run.googleapis.com iam.googleapis.com cloudbuild.googleapis.com \
  artifactregistry.googleapis.com firebase.googleapis.com firestore.googleapis.com \
  firebaserules.googleapis.com identitytoolkit.googleapis.com apikeys.googleapis.com

# Refuse to replace a service that isn't ours. Never switch gcloud's default project.
existing=$(retry_gc run services list --region="$region" --format=json |
  jq -c --arg name "$service" '.[] | select(.metadata.name == $name)')
if [[ -n "$existing" ]]; then
  jq -e '.metadata.labels["ushu-module"] == "progress"' <<<"$existing" >/dev/null ||
    die "The existing Cloud Run service is not marked ushu-module=progress. No changes made to it."
  jq -e '((.metadata.annotations["run.googleapis.com/scalingMode"] // "automatic") | ascii_downcase) != "manual"' <<<"$existing" >/dev/null ||
    die "Service in manual mode. Check the budget before any release. No automatic resume."
fi

# Google API calls use the logged-in account. Keep the access token out of command lines and logs.
token=$(gc auth print-access-token)
request() {
  local method=$1 uri=$2 status delay
  local -a args=()
  if [[ $# -eq 3 ]]; then
    args=(-H "Content-Type: application/json" --data-binary "$3")
  elif [[ "$method" == POST ]]; then
    args=(-H "Content-Length: 0")
  fi
  for delay in 0 3 6 12 24; do
    sleep "$delay"
    status=$(curl -sS --connect-timeout 10 --max-time 90 --output "$tmp/result" -w '%{http_code}' -X "$method" \
      -H "X-Goog-User-Project: $project" -H @- "${args[@]}" "$uri" <<< "Authorization: Bearer $token")
    if [[ $status == 403 ]] && jq -e 'any(.error.details[]?; .reason == "SERVICE_DISABLED")' "$tmp/result" >/dev/null; then
      continue
    fi
    [[ $method == GET && $status =~ ^(429|50[0234])$ ]] || break
  done
  case "$status" in
    2??) ;;
    404) [[ "$method" == GET ]] || die "Resource missing on $method $uri" ;;
    400) if [[ "$method" == GET && $uri == "$identity/admin/v2/projects/$project/config" ]] &&
            jq -e '.error.message | contains("CONFIGURATION_NOT_FOUND")' "$tmp/result" >/dev/null; then
           status=404
         else
           jq -r '.error.message' "$tmp/result" >&2
           die "Failed $method $uri"
         fi ;;
    *) jq -r '.error.message' "$tmp/result" >&2 || true
       die "HTTP $status on $method $uri. Check permissions and Firebase terms at https://console.firebase.google.com/" ;;
  esac
  code=$status
}
operation() {
  local api=$1 name i
  name=$(jq -er '.name | select(type == "string")' "$tmp/result")
  case "$api/$name" in
    "$firebase"/operations/*|https://firestore.googleapis.com/v1/projects/*/databases/*/operations/*) ;;
    *) die "Unexpected operation name from $api" ;;
  esac
  for ((i=0; i<=60; ++i)); do
    if jq -e '.done == true' "$tmp/result" >/dev/null; then
      if jq -e '.error' "$tmp/result" >/dev/null; then
        jq -r '.error.message' "$tmp/result" >&2; die "Operation $name failed."
      fi
      return
    fi
    if ((i == 60)); then break; fi
    sleep 3
    request GET "$api/$name"
  done
  die "Operation $name still pending. Rerun after it finishes."
}

request GET "$firebase/projects/$project"
if [[ $code == 404 ]]; then
  request POST "$firebase/projects/$project:addFirebase"
  operation "$firebase"
fi

# Only create a missing default database. Keep existing location, data and client policies.
database=$(retry_gc firestore databases list --format=json |
  jq -c '.[] | select(.name | endswith("/databases/(default)"))')
if [[ -z "$database" ]]; then
  # gcloud returns a long-running operation even when creation is not complete.
  gc firestore databases create --database='(default)' --location="$region" \
    --type=firestore-native --edition=standard --format=json >"$tmp/result"
  operation https://firestore.googleapis.com/v1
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
    die "Existing Firestore rules left untouched. Check that all clients are denied access to ushuProgress/* and ushuDailyBudget/*, then run USHU_RULES_REVIEWED=yes bash server/deploy.sh."
  fi
fi

config="$identity/admin/v2/projects/$project/config"
request GET "$config"
if [[ $code == 404 ]]; then
  request POST "$identity/v2/projects/$project/identityPlatform:initializeAuth"
  for delay in 1 3 6 12 24; do
    sleep "$delay"
    request GET "$config"
    if [[ $code == 200 ]]; then break; fi
  done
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
if [[ -n "$mask" ]]; then
  request PATCH "$config?updateMask=$mask" "$body"
fi
jq -e '.signIn.email.enabled == true and ((.authorizedDomains // []) | index("eljah.github.io") != null)' "$tmp/result" >/dev/null ||
  die "Firebase Authentication did not confirm email sign-in and the Pages domain."

app=""
page=""
while [[ -z "$app" ]]; do
  request GET "$firebase/projects/$project/webApps?pageSize=100${page:+&pageToken=$page}"
  [[ $code == 200 ]] || die "Cannot list Firebase web apps."
  app=$(jq -r '[.apps[]? | select(.displayName=="UshuTrace Pages" and .state!="DELETED")][0].appId // empty' "$tmp/result")
  page=$(jq -r '(.nextPageToken // "") | @uri' "$tmp/result")
  [[ -n "$page" ]] || break
done
if [[ -z "$app" ]]; then
  request POST "$firebase/projects/$project/webApps" '{"displayName":"UshuTrace Pages"}'
  operation "$firebase"
  app=$(jq -er '.response.appId' "$tmp/result")
fi
[[ $app == "1:$number:web:"* ]] || die "Unexpected Firebase app ID."
# New web apps may briefly have no provisioned API key.
for delay in 0 3 6 12 24 45; do
  sleep "$delay"
  request GET "$firebase/projects/$project/webApps/$app/config"
  if key=$(jq -er --arg p "$project" --arg app "$app" \
    'select(.projectId==$p and .appId==$app) | .apiKey | select(type=="string" and length>10)' "$tmp/result"); then
    break
  fi
done
[[ -n "$key" ]] || die "Firebase did not provision the expected public web configuration. Check Firebase web app settings."
unset token

# Isolate the runtime identity from the build identity. Neither needs a JSON key.
account() {
  local id=$1 addr="$1@$project.iam.gserviceaccount.com"
  local current
  current=$(retry_gc iam service-accounts list --format=json | jq -c --arg addr "$addr" '.[] | select(.email == $addr)')
  if [[ -z "$current" ]]; then
    gc iam service-accounts create "$id" --display-name="UshuTrace $id"
  else
    jq -e --arg label "UshuTrace $id" '.displayName == $label and .disabled != true' <<<"$current" >/dev/null ||
      die "Unexpected or disabled service account $addr. Review the project before deploying."
  fi
  shift
  for role in "$@"; do
    retry_gc projects add-iam-policy-binding "$project" --condition=None --role="roles/$role" \
      --member="serviceAccount:$addr" >/dev/null || die "Cannot bind role $role to $addr."
  done
}
account ushu-progress datastore.user firebaseauth.viewer
account ushu-build run.builder
retry_gc run deploy "$service" --source=. --region="$region" \
  --service-account="ushu-progress@$project.iam.gserviceaccount.com" \
  --build-service-account="projects/$project/serviceAccounts/ushu-build@$project.iam.gserviceaccount.com" \
  --update-labels=ushu-module=progress --no-invoker-iam-check \
  --min=0 --min-instances=0 --max=1 --max-instances=1 --cpu=1 --memory=512Mi --concurrency=8 --timeout=60 \
  --update-env-vars="GOOGLE_CLOUD_PROJECT=$project,FIREBASE_WEB_API_KEY=$key,FIREBASE_WEB_APP_ID=$app"

EXPECTED_APP_ID="$app" bash check-live.sh "$url"
echo "Email/password enabled. Optional Google login: https://console.firebase.google.com/project/$project/authentication/providers"
echo "Game: $origin/ushutrace/?lang=ru"
