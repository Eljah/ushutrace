#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="${USHU_ROOT:-$(cd "$here/../.." && pwd)}"
cd "$root"
mkdir -p target
work="$(mktemp -d "$root/target/illustration-XXXXXXXX")"
echo "Diagnostic copy and results: $work"
mkdir -p "$work"/{core,web}
cp pom.xml "$work/"
for module in core web; do cp -R "$module"/{pom.xml,src} "$work/$module/"; done
cd "$work"
python3 "$here/instrument.py"
mvn -pl web -am -Pweb package -DskipTests -Dgwt.optimize=0 > build.log 2>&1 || { tail -50 build.log; exit 1; }

python3 -u - <<'PY' >server.log 2>&1 &
from functools import partial
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
with ThreadingHTTPServer(("127.0.0.1", 0), partial(SimpleHTTPRequestHandler, directory="web/target/site")) as server:
    Path("port").write_text(str(server.server_port))
    server.serve_forever()
PY
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
while [[ ! -s port ]]; do kill -0 "$pid"; sleep .1; done
PORT="$(cat port)" node "$here/orbit.cjs" | tee orbit.log
