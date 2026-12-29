#!/usr/bin/env bash
# Release only an immutable image from our repository to the existing diary.
set -euo pipefail
cd "$(dirname "$0")"
image=${1:-}
[[ $image =~ ^europe-west1-docker\.pkg\.dev/ushutrace/ushu-releases/progress@sha256:[0-9a-f]{64}$ ]] ||
  { echo 'Expected the digest of a progress image' >&2; exit 2; }
tag=verify-${GITHUB_RUN_ID:?}-${GITHUB_RUN_ATTEMPT:?}
[[ $tag =~ ^verify-[0-9]+-[0-9]+$ ]] || exit 2
run() {
  local action=$1
  shift
  gcloud --project=ushutrace --quiet run services "$action" ushutrace --region=europe-west1 "$@"
}
describe() { run describe --format=json; }
# Do not disturb a manually configured traffic split or another deployment.
active() {
  jq -er '[.status.traffic[] | select(.percent==100) | .revisionName] |
          select(length==1) | .[0] | select(startswith("ushutrace-"))'
}
before=$(describe)
jq -e --arg tag "$tag" '
  .metadata.labels["ushu-module"]=="progress" and
  ((.metadata.annotations["run.googleapis.com/scalingMode"] // "automatic") | ascii_downcase) != "manual" and
  .spec.template.spec.serviceAccountName=="ushu-progress@ushutrace.iam.gserviceaccount.com" and
  .status.latestCreatedRevisionName==.status.latestReadyRevisionName and
  all(.status.traffic[]; .tag!=$tag)' <<<"$before" >/dev/null ||
  { echo 'Unexpected service, pending revision or existing release tag' >&2; exit 1; }
old=$(active <<<"$before")
EXPECTED_APP_ID=$(jq -er '.spec.template.spec.containers[0].env[] |
  select(.name=="FIREBASE_WEB_APP_ID") | .value | select(startswith("1:349405259296:web:"))' <<<"$before")
export EXPECTED_APP_ID
echo "Current revision: $old"
# Even a failed CLI call may have created a tagged URL.
# shellcheck disable=SC2329
cleanup() {
  local delay
  for delay in 0 3 8; do
    sleep "$delay"
    run update-traffic --remove-tags="$tag" && return 0
  done
  echo "Check temporary tag $tag" >&2
  exit 1
}
trap 'cleanup' EXIT
run update --max=1 --max-instances=1 --image="$image" --no-traffic --tag="$tag"
staged=$(describe)
candidate=$(jq -er --arg tag "$tag" '.status.traffic[] | select(.tag==$tag) |
  .revisionName | select(startswith("ushutrace-"))' <<<"$staged")
url=$(jq -er --arg tag "$tag" '.status.traffic[] | select(.tag==$tag) | .url' <<<"$staged")
[[ "$url" == "https://$tag---"*.run.app && $(active <<<"$staged") == "$old" ]] ||
  { echo 'Unexpected candidate or traffic changed' >&2; exit 1; }
bash check-live.sh "$url"
if [[ ${GITHUB_ACTIONS:-} == true ]]; then bash release-scope.sh current; fi
latest=$(describe)
[[ $(jq -r '(.metadata.annotations["run.googleapis.com/scalingMode"] // "automatic") | ascii_downcase' <<<"$latest") != manual &&
   $(active <<<"$latest") == "$old" && $(jq -r '.status.latestReadyRevisionName' <<<"$latest") == "$candidate" &&
   $(jq -r '.status.latestCreatedRevisionName' <<<"$latest") == "$candidate" ]] ||
  { echo 'Concurrent deployment detected. Leaving traffic unchanged.' >&2; exit 1; }
if [[ $candidate == "$old" ]]; then
  echo 'This image already serves the game.'
  bash check-live.sh
  exit
fi
if run update-traffic --to-revisions="$candidate=100" &&
   [[ $(describe | active) == "$candidate" ]] && bash check-live.sh; then
  echo "Live revision: $candidate"
  exit 0
fi
echo "Release failed. Checking whether to restore $old" >&2
if [[ $(describe | active) == "$candidate" ]]; then
  run update-traffic --to-revisions="$old=100"
  [[ $(describe | active) == "$old" ]]
  bash check-live.sh --previous
  echo "Restored $old" >&2
fi
exit 1
