#!/usr/bin/env bash
# Offline regression for the Cloud Shell verification path. No real SDK calls.
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export work
export PATH="$work:$PATH"
cat >"$work/sleep" <<'STUB'
#!/usr/bin/env bash
echo "$(( $(cat "$work/clock") + $1 ))" >"$work/clock"
STUB
cat >"$work/curl" <<'STUB'
#!/usr/bin/env bash
[[ "$*" == *https://ushu-budget-guard-test.run.app/v1/check && $(cat) == 'Authorization: Bearer fake' ]] || exit 1
echo 204
STUB
cat >"$work/gcloud" <<'STUB'
#!/usr/bin/env bash
set -eu
[[ $1 == --quiet && $2 == --project=ushutrace ]] || exit 1
shift 2
url=https://ushu-budget-guard-test.run.app
topic=projects/ushutrace/topics/ushu-budget
account=AAAAAA-BBBBBB-CCCCCC
id=12345678-1234-1234-1234-123456789012
case "$*" in
  "projects describe ushutrace "*) echo 349405259296 ;;
  "billing projects describe "*) echo "{\"billingEnabled\":true,\"billingAccountName\":\"billingAccounts/$account\"}" ;;
  "run services describe ushutrace "*) echo '{"metadata":{"labels":{"ushu-module":"progress"}},"spec":{"template":{"spec":{"serviceAccountName":"ushu-progress@ushutrace.iam.gserviceaccount.com"}}},"status":{"traffic":[{}]}}' ;;
  "billing budgets list "*) echo "[{\"name\":\"billingAccounts/$account/budgets/$id\",\"displayName\":\"UshuTrace progress guard (349405259296)\",\"notificationsRule\":{\"pubsubTopic\":\"$topic\",\"schemaVersion\":\"1.0\"},\"amount\":{\"specifiedAmount\":{}},\"budgetFilter\":{\"projects\":[\"projects/349405259296\"],\"calendarPeriod\":\"MONTH\"}}]" ;;
  "run services list "*) echo "[{\"metadata\":{\"name\":\"ushu-budget-guard\",\"labels\":{\"ushu-module\":\"budget\"}},\"spec\":{\"template\":{\"spec\":{\"serviceAccountName\":\"ushu-budget-guard@ushutrace.iam.gserviceaccount.com\"}}},\"status\":{\"url\":\"$url\"}}]" ;;
  "run services get-iam-policy "*|"pubsub topics get-iam-policy "*) echo '{}' ;;
  "pubsub topics list "*) echo "[{\"name\":\"$topic\",\"labels\":{\"ushu-module\":\"budget\"}}]" ;;
  "pubsub subscriptions list "*|"pubsub subscriptions describe "*)
    cfg=$(jq -cn --arg url "$url" --arg topic "$topic" '{
      name:"projects/ushutrace/subscriptions/ushu-budget-push",topic:$topic,labels:{"ushu-module":"budget"},
      pushConfig:{pushEndpoint:($url+"/budget"),oidcToken:{
        audience:$url,serviceAccountEmail:"ushu-budget-push@ushutrace.iam.gserviceaccount.com"}}}')
    if [[ $3 == list ]]; then
      if [[ $testcase == missing ]]; then echo '[]'; else echo "[$cfg]"; fi
    else echo "$cfg"; fi ;;
  "run services describe ushu-budget-guard "*) echo "$url" ;;
  "auth print-identity-token") echo fake ;;
  "pubsub topics publish ushu-budget "*)
    [[ $5 == "--attribute=billingAccountId=$account,budgetId=$id,schemaVersion=1.0" ]]
    jq -er 'select(.costAmount==0) | .ushuProbe | select(length==36)' <<<"${6#--message=}" >>"$work/probes" ;;
  "logging read "*)
    [[ $testcase != denied ]] || exit 1
    probe=$(head -1 "$work/probes")
    if [[ $* == *httpRequest.requestMethod* ]]; then echo 'POST 403'
    elif [[ $testcase == stale ]]; then echo 'UshuTrace push check 00000000-0000-0000-0000-000000000000'
    elif [[ $(cat "$work/clock") -ge $testcase ]]; then echo "UshuTrace push check $probe"; fi ;;
  *) echo "$*" >>"$work/unexpected"; exit 1 ;;
esac
STUB
chmod +x "$work"/{sleep,gcloud,curl}
export testcase
# First delivery was forbidden twice. The log appeared after 141 s on 2026-12-29.
for testcase in 0 141 480 stale denied missing; do
  echo 0 >"$work/clock"
  : >"$work/probes"
  result=0
  bash protect.sh --check-only >"$work/output" 2>&1 || result=$?
  if [[ $result != 0 && $testcase =~ ^[0-9]+$ ]]; then cat "$work/output"; fi
  [[ ! -s $work/unexpected ]] || { cat "$work/unexpected"; exit 1; }
  case $testcase in
    stale) [[ $result != 0 ]]; grep -q 'not seen' "$work/output" ;;
    denied) [[ $result != 0 ]]; grep -q 'Could not read' "$work/output" ;;
    missing) [[ $result != 0 && ! -s $work/probes ]]; grep -q 'subscription missing' "$work/output" ;;
    *) [[ $result == 0 ]]; grep -q 'Guard ready' "$work/output"
       [[ $(sort -u "$work/probes" | wc -l) == 1 ]]
       if [[ $testcase == 480 ]]; then
         [[ $(wc -l <"$work/probes") == 2 ]]
       else
         [[ $(wc -l <"$work/probes") == 1 ]]
       fi ;;
  esac
  printf 'PASS %s after %s simulated seconds, %s publishes\n' "$testcase" "$(cat "$work/clock")" "$(wc -l <"$work/probes")"
done
