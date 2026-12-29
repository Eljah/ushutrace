#!/usr/bin/env bash
# Probe only public endpoints. No secrets, users, or database writes.
set -euo pipefail
# The initial Cloud Run revision only exposes /healthz, which Google intercepts.
# After a rollback we can check its real API instead. New releases must pass /v1/health.
path=/v1/health
status=204
if [[ ${1:-} == --previous ]]; then path=/v1/config; status=200; shift; fi
url=${1:-https://ushutrace-349405259296.europe-west1.run.app}
origin=https://eljah.github.io
case "$url" in
  https://*.run.app|http://127.0.0.1:*) ;;
  *) echo 'Expected a Cloud Run or loopback URL' >&2; exit 2 ;;
esac
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
probe() {
  local expected=$1 method=$2 path=$3 actual
  shift 3
  actual=$(curl -sS -o "$tmp/body" -D "$tmp/headers" -w '%{http_code}' --connect-timeout 10 \
    --max-time 50 -X "$method" -H "Origin: $origin" "$@" "$url$path") || return 1
  if [[ "$actual" != "$expected" ]]; then
    echo "$method $path: HTTP $actual (expected $expected)" >&2
    return 1
  fi
  if ! tr -d '\r' < "$tmp/headers" | grep -Fxiq "access-control-allow-origin: $origin"; then
    echo "$method $path: missing CORS permission for $origin" >&2
    return 1
  fi
}
ready=false
for delay in 0 2 4 8 12; do
  sleep "$delay"
  if probe "$status" GET "$path"; then ready=true; break; fi
done
[[ $ready == true ]] || { echo "Not ready: $url$path" >&2; exit 1; }
probe 200 GET /v1/config
if [[ $path == /v1/health ]]; then
  tr -d '\r' < "$tmp/headers" | grep -Fxiq 'x-ushu-journal: 1' &&
    grep -Eiq '^access-control-expose-headers:.*[ ,]x-ushu-journal([ ,]|[[:space:]]*$)' "$tmp/headers" ||
    { echo 'Missing journal API or CORS exposure' >&2; exit 1; }
fi
jq -e --arg app "${EXPECTED_APP_ID:-}" '
  .firebase | .projectId=="ushutrace" and .authDomain=="ushutrace.firebaseapp.com"
  and (.appId|startswith("1:349405259296:web:")) and ($app=="" or .appId==$app)
  and (.apiKey|type=="string" and length>0)' "$tmp/body" >/dev/null ||
  { echo 'Firebase configuration mismatch' >&2; exit 1; }
probe 204 OPTIONS /v1/progress -H 'Access-Control-Request-Method: POST' \
  -H 'Access-Control-Request-Headers: authorization,content-type'
grep -Eiq '^access-control-allow-methods:.*POST' "$tmp/headers"
grep -Eiq '^access-control-allow-headers:.*authorization' "$tmp/headers"
grep -Eiq '^access-control-allow-headers:.*content-type' "$tmp/headers"
probe 401 GET /v1/progress
probe 401 POST /v1/progress -H 'Content-Type: application/json' --data-binary '{}'
echo "Ready: $url/v1/config ($path, Firebase config, CORS, protected GET/POST)"
