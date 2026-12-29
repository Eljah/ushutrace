#!/usr/bin/env bash
# Exercise the same shallow fetch and multi-commit comparison used by the runner.
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp "$(dirname "$0")/release-scope.sh" "$tmp/"
git init -q -b main "$tmp/repo"
cd "$tmp/repo"
git config user.email fixture@example.invalid
git config user.name Fixture
git config uploadpack.allowFilter true
commit() {
  mkdir -p "$(dirname "$1")"
  echo "$1" >>"$1"
  git add "$1"
  git commit -qm "$1"
}
commit server/src/main/Progress.java
before=$(git rev-parse HEAD)
commit server/src/test/ProgressTest.java
commit server/guard/src/main/BudgetGuard.java
commit server/README.md
git clone -q --depth=1 --filter=blob:none --sparse "file://$tmp/repo" "$tmp/runner"
cd "$tmp/runner"
git sparse-checkout set server
scope() { bash "$tmp/release-scope.sh" "$@"; }
[[ $(scope changed "$before") == publish=false ]]
scope current
for path in server/Dockerfile server/.dockerignore server/pom.xml server/src/main/Progress.java; do
  before=$(git rev-parse HEAD)
  (cd "$tmp/repo"; commit "$path"; commit web/site.js)
  if scope current 2>/dev/null; then echo "Stale release of $path allowed" >&2; exit 1; fi
  git fetch -q --depth=1 origin main
  git reset --hard -q FETCH_HEAD
  [[ $(scope changed "$before") == publish=true ]]
  scope current
done
(cd "$tmp/repo"; commit core/Game.java)
scope current
(cd "$tmp/repo"; commit .github/workflows/cloud-run.yml)
if scope current 2>/dev/null; then echo 'Stale workflow allowed' >&2; exit 1; fi
echo 'Verified server-only releases and stale revision checks.'
