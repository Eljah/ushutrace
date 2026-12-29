#!/usr/bin/env bash
# Compare Git trees, not a truncated GitHub push payload. The repository is public.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
runtime=(server/Dockerfile server/.dockerignore server/pom.xml server/src/main)
controls=(server/rollout.sh server/check-live.sh server/release-scope.sh .github/workflows/cloud-run.yml)
fetch_tree() {
  git fetch --quiet --no-tags --depth=1 --filter=blob:none origin "$1"
}
case ${1:-} in
  changed)
    [[ ${2:-} =~ ^[0-9a-f]{40}$ && $2 != 0000000000000000000000000000000000000000 ]] ||
      { echo 'Missing push base. Run a manual release.' >&2; exit 1; }
    fetch_tree "$2"
    if git diff --quiet --no-renames FETCH_HEAD HEAD -- "${runtime[@]}"; then
      echo publish=false
    else
      rc=$?
      [[ $rc == 1 ]] || exit "$rc"
      echo publish=true
    fi
    ;;
  current)
    fetch_tree refs/heads/main
    git diff --quiet --no-renames FETCH_HEAD HEAD -- "${runtime[@]}" "${controls[@]}" ||
      { echo 'The service or its release scripts have changed on main. Skipping stale deployment.' >&2; exit 1; }
    ;;
  *) echo 'Usage: release-scope.sh changed BEFORE | current' >&2; exit 2 ;;
esac
