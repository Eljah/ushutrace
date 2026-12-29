#!/usr/bin/env bash
# One-time upgrade in the project administrator's Cloud Shell. No key files.
set -euo pipefail
cd "$(dirname "$0")"
project=ushutrace
number=349405259296
region=europe-west1
guard=ushu-budget-guard
role=ushuBudgetPause
topic=ushu-budget
sub=ushu-budget-push
budget_name="UshuTrace progress guard ($number)"
target="ushu-progress@$project.iam.gserviceaccount.com"
runner="$guard@$project.iam.gserviceaccount.com"
sender="$sub@$project.iam.gserviceaccount.com"
topic_path="projects/$project/topics/$topic"
sub_path="projects/$project/subscriptions/$sub"
die() { echo "$*" >&2; exit 1; }
gc() { gcloud --quiet --project="$project" "$@"; }
# Only retry reads and idempotent IAM grants.
retry() {
  local delay
  for delay in 0 4 10 20 40 60; do
    sleep "$delay"
    if "$@"; then return 0; fi
  done
  return 1
}
grant() { retry gc "$@" --condition=None --format=none; }

check_only=false
[[ $# -le 1 ]] || die "Expected at most one option"
case "${1:-}" in
  '') bash deploy.sh ;;
  --guard-only) ;; # Retry setup after the progress deployment has succeeded.
  --check-only) check_only=true ;; # No builds, configuration changes or IAM grants.
  *) die "Usage: bash server/protect.sh [--guard-only|--check-only]" ;;
esac
[[ $(gc projects describe "$project" --format='value(projectNumber)') == "$number" ]] || die "Wrong project"
account=$(gc billing projects describe "$project" --format=json |
  jq -er 'select(.billingEnabled) | .billingAccountName | split("/") | last')
[[ $account =~ ^[A-Z0-9]{6}(-[A-Z0-9]{6}){2}$ ]] || die "Unexpected billing account format"
service=$(gc run services describe ushutrace --region="$region" --format=json)
jq -e --arg runtime "$target" '.metadata.labels["ushu-module"]=="progress" and
  .spec.template.spec.serviceAccountName==$runtime and
  all(.status.traffic[]; (.tag // "") == "")' <<<"$service" >/dev/null ||
  die "Check the managed service and remove any remaining release tags before enabling the guard."

if [[ $check_only == true ]]; then
  echo "Checking the existing budget service and delivery without redeploying."
else
  echo "Setting up the private budget service. Existing budgets will be left untouched."
  gc services enable billingbudgets.googleapis.com pubsub.googleapis.com iamcredentials.googleapis.com
fi
# Use an independent monthly notification budget, scoped to the project, including all credits.
# Never attach a topic to an unrelated account-wide budget or alter a user's spend cap.
budget=$(retry gc billing budgets list --billing-account="$account" --format=json |
  jq -ce --arg name "$budget_name" '[.[] | select(.displayName==$name)] | if length>1 then error("duplicate budget") else . end') ||
  die "Cannot read budgets. Check billing.budgets.list on the billing account."
existing=$(gc run services list --region="$region" --format=json |
  jq -c --arg name "$guard" '.[] | select(.metadata.name==$name)')
if [[ $check_only == true ]]; then
  [[ -n $existing && $budget != '[]' ]] || die "Missing budget or guard. No changes made."
fi
if [[ -n "$existing" ]]; then
  jq -e --arg sa "$runner" '.metadata.labels["ushu-module"]=="budget" and
    .spec.template.spec.serviceAccountName==$sa and
    .metadata.annotations["run.googleapis.com/invoker-iam-disabled"]!="true"' <<<"$existing" >/dev/null ||
      die "Existing guard is not the private service expected here"
  gc run services get-iam-policy "$guard" --region="$region" --format=json |
    jq -e 'all(.bindings[]?.members[]?; .!="allUsers" and .!="allAuthenticatedUsers")' >/dev/null ||
      die "Check access to the existing guard before continuing"
fi
topics=$(retry gc pubsub topics list --format=json)
if jq -e --arg t "$topic_path" 'any(.[]; .name==$t)' <<<"$topics" >/dev/null; then
  jq -e --arg t "$topic_path" 'any(.[]; .name==$t and .labels["ushu-module"]=="budget")' <<<"$topics" >/dev/null ||
    die "Refusing to reuse a different topic"
else
  [[ $check_only == false ]] || die "Budget topic missing. No changes made."
  gc pubsub topics create "$topic" --labels=ushu-module=budget
fi
gc pubsub topics get-iam-policy "$topic" --format=json |
  jq -e 'all(.bindings[]?.members[]?; .!="allUsers" and .!="allAuthenticatedUsers")' >/dev/null ||
    die "Check access to the budget topic"
verify_subscription() {
  jq -e --arg topic "$topic_path" --arg url "$1" --arg sa "$sender" '
    .labels["ushu-module"]=="budget" and .topic==$topic and .pushConfig.pushEndpoint==($url+"/budget")
    and .pushConfig.oidcToken.serviceAccountEmail==$sa and .pushConfig.oidcToken.audience==$url
    and .pushConfig.noWrapper==null and (.filter // "")=="" and .state!="RESOURCE_ERROR"' >/dev/null
}
# Subscribe *before* creating the budget. Hold notifications in a pull subscription
# until the private service passes its validation, including after a partial install.
needs_push=true
sub_info=$(gc pubsub subscriptions list --format=json | jq -c --arg s "$sub_path" '.[] | select(.name==$s)')
if [[ -z $sub_info ]]; then
  [[ $check_only == false ]] || die "Budget subscription missing. No changes made."
  gc pubsub subscriptions create "$sub" --topic="$topic" --labels=ushu-module=budget \
    --ack-deadline=120 --min-retry-delay=60s --max-retry-delay=600s --expiration-period=never
elif jq -e '(.pushConfig.pushEndpoint // "")!=""' <<<"$sub_info" >/dev/null; then
  [[ -n "$existing" ]] || die "A push subscription already exists without a managed guard"
  verify_subscription "$(jq -er '.status.url' <<<"$existing")" <<<"$sub_info" ||
    die "Unexpected destination for the existing push subscription"
  needs_push=false
else
  [[ $check_only == false ]] || die "The budget subscription does not push. No changes made."
  jq -e --arg topic "$topic_path" '.topic==$topic and .labels["ushu-module"]=="budget"
      and (.filter // "")=="" and .bigqueryConfig==null and .cloudStorageConfig==null' \
      <<<"$sub_info" >/dev/null || die "Refusing to reuse an unrelated subscription"
fi
if [[ $budget == '[]' ]]; then
  [[ $check_only == false ]] || die "Missing budget. No changes made."
  budget=$(gc billing budgets create --billing-account="$account" --display-name="$budget_name" \
    --budget-amount=0 --filter-projects="projects/$number" --calendar-period=month \
    --credit-types-treatment=include-all-credits --disable-default-iam-recipients \
    --notifications-rule-pubsub-topic="$topic_path" --format=json)
else
  budget=$(jq -c '.[0]' <<<"$budget")
fi
budget_id=$(jq -er --arg acct "$account" --arg topic "$topic_path" '
  select(.name|startswith("billingAccounts/"+$acct+"/budgets/")) |
  select(.notificationsRule.pubsubTopic==$topic and .notificationsRule.schemaVersion=="1.0"
    and .amount.specifiedAmount!=null and ((.amount.specifiedAmount.units // 0)|tonumber)==0
    and (.amount.specifiedAmount.nanos // 0)==0 and .spendCap==null) |
  select(.budgetFilter | (.projects==["projects/349405259296"] or .projects==["projects/ushutrace"])
    and .calendarPeriod=="MONTH" and (.creditTypesTreatment // "INCLUDE_ALL_CREDITS")=="INCLUDE_ALL_CREDITS"
    and ([.services[]?,.subaccounts[]?,.resourceAncestors[]?,.labels[]?]|length)==0) |
  .name | split("/") | last' <<<"$budget") || die "Check the project scope and topic of the guard budget"
[[ $budget_id =~ ^[0-9a-fA-F-]{36}$ ]] || die "Invalid budget ID"

if [[ $check_only == false ]]; then
  accounts=$(gc iam service-accounts list --format=json)
  for name in "$guard" "$sub"; do
    sa="$name@$project.iam.gserviceaccount.com"
    if jq -e --arg sa "$sa" 'any(.[]; .email==$sa)' <<<"$accounts" >/dev/null; then
      jq -e --arg sa "$sa" --arg label "UshuTrace $name" 'any(.[]; .email==$sa and .displayName==$label and .disabled!=true)' \
        <<<"$accounts" >/dev/null || die "Unexpected service account $sa"
      gc iam service-accounts keys list --iam-account="$sa" --managed-by=user --format=json |
        jq -e 'length==0' >/dev/null || die "Unexpected keys for $sa"
    else
      gc iam service-accounts create "$name" --display-name="UshuTrace $name"
    fi
  done
  # Grant update only on the existing diary service. No billing or project-wide roles.
  roles=$(gcloud iam roles list --project="$project" --show-deleted --format=json)
  if jq -e --arg role "projects/$project/roles/$role" 'any(.[]; .name==$role)' <<<"$roles" >/dev/null; then
    gcloud iam roles describe "$role" --project="$project" --format=json |
      jq -e '.deleted!=true and .stage=="GA" and (.includedPermissions|sort)==["run.services.get","run.services.update"]' >/dev/null ||
        die "Unexpected permissions on existing guard role"
  else
    gcloud iam roles create "$role" --project="$project" --title="UshuTrace budget pause" \
      --stage=GA --permissions=run.services.get,run.services.update
  fi
  grant run services add-iam-policy-binding ushutrace --region="$region" \
    --member="serviceAccount:$runner" --role="projects/$project/roles/$role"
  grant iam service-accounts add-iam-policy-binding "$target" --role=roles/iam.serviceAccountUser --member="serviceAccount:$runner"

  gc run deploy "$guard" --source=guard --region="$region" --invoker-iam-check --no-allow-unauthenticated \
    --update-labels=ushu-module=budget --min=0 --max=1 --min-instances=0 --max-instances=1 \
    --concurrency=1 --timeout=90 --cpu=1 --memory=512Mi --service-account="$runner" \
    --build-service-account="projects/$project/serviceAccounts/ushu-build@$project.iam.gserviceaccount.com" \
    --set-env-vars="GUARD_BILLING_ACCOUNT=$account,GUARD_BUDGET_ID=$budget_id,GUARD_SUBSCRIPTION=$sub_path,GUARD_LIMIT=0"
  grant run services add-iam-policy-binding "$guard" --region="$region" \
    --member="serviceAccount:$sender" --role=roles/run.invoker
fi
url=$(gc run services describe "$guard" --region="$region" --format='value(status.url)')
[[ "$url" == https://ushu-budget-guard-*.run.app ]] || die "Unexpected guard URL"
# Verify the administrator can reach the private service and the guard can
# validate a scale-to-zero request. validateOnly never changes the target.
# Invoked by retry below.
# shellcheck disable=SC2329
verify_guard() {
  local token code
  token=$(gc auth print-identity-token) || return 1
  code=$(curl -sS --max-time 60 -o /dev/null -w '%{http_code}' -H @- "$url/v1/check" <<<"Authorization: Bearer $token") || return 1
  [[ $code == 204 ]] || { echo "Guard validation HTTP $code" >&2; return 1; }
}
retry verify_guard || die "Guard dry run failed. Inspect the ushu-budget-guard logs and retry with --check-only."
if [[ $check_only == false && $needs_push == true ]]; then
  retry gc pubsub subscriptions modify-push-config "$sub" \
    --push-endpoint="$url/budget" --push-auth-service-account="$sender" --push-auth-token-audience="$url"
fi
gc pubsub subscriptions describe "$sub" --format=json | verify_subscription "$url" ||
  die "Unexpected push configuration. Check the budget subscription."
# Check the actual OIDC push route. A 2xx from an unrelated request or an older
# check does not confirm this particular delivery. Only log our random probe id.
probe=$(cat /proc/sys/kernel/random/uuid)
echo "Checking Pub/Sub receipt $probe"
publish_probe() {
  local month start payload
  month=$(TZ=America/Los_Angeles date +%Y-%m-01)
  start=$(TZ=America/Los_Angeles date -d "$month 00:00:00" -Iseconds)
  payload=$(jq -cn --arg start "$start" --arg probe "$probe" '{costAmount:0,costIntervalStart:$start,ushuProbe:$probe}')
  gc pubsub topics publish "$topic" --attribute="billingAccountId=$account,budgetId=$budget_id,schemaVersion=1.0" \
    --message="$payload" --format=none
}
publish_probe
service_filter="resource.type=\"cloud_run_revision\" AND resource.labels.service_name=\"$guard\""
filter="$service_filter AND textPayload:\"UshuTrace push check $probe\""
# New IAM bindings can take minutes. With 60-600s Pub/Sub retry delays the first
# delivery can still be pending long after the previous 135s check finished.
elapsed=0
reads=0
for delay in 5 10 15 30 30 30 30 30 60 60 60 60 60 60 60; do
  sleep "$delay"
  elapsed=$((elapsed + delay))
  if message=$(gc logging read "$filter" --freshness=30m --limit=1 --format='value(textPayload)'); then
    reads=$((reads + 1))
    if [[ "$message" == *"UshuTrace push check $probe"* ]]; then
      echo "Guard ready: scale-to-zero dry run and Pub/Sub delivery verified."
      exit 0
    fi
  fi
  if (( elapsed == 60 )); then
    echo "Still waiting for Pub/Sub. New IAM grants may take several minutes."
  elif (( elapsed == 300 && reads > 0 )); then
    # A fresh zero-cost message can be delivered while the first one is in backoff.
    echo "Repeating the zero-cost delivery check once."
    publish_probe
  fi
done
if (( reads == 0 )); then
  die "Could not read Cloud Logging. Check logging.logEntries.list before retrying --check-only."
fi
echo "Recent push HTTP responses (GETs are unrelated):" >&2
gc logging read "$service_filter AND httpRequest.requestMethod=\"POST\"" \
  --freshness=30m --limit=8 --format='table(timestamp,httpRequest.status)' >&2 || true
die "Receipt $probe not seen. Check guard logs and retry with --check-only. No rebuild needed."
