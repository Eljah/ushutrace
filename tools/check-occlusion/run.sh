#!/usr/bin/env bash
# Disposable colour probe. All generated classes, pages and screenshots live under target.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="${USHU_ROOT:-$(cd "$here/../.." && pwd)}"
cd "$root"
mkdir -p target
work="$(mktemp -d "$root/target/occlusion-XXXXXXXX")"
echo "Diagnostic copy and captures: $work"
mkdir -p "$work"/{core,web,classes}
cp pom.xml "$work/"
for module in core web; do cp -R "$module"/{pom.xml,src} "$work/$module/"; done
cd "$work"
python3 - <<'PY'
from pathlib import Path
def insert(path, before, after):
    data = path.read_text(encoding="utf-8")
    if data.count(before) != 1:
        raise RuntimeError(f"Check instrumentation against {path}: expected exactly one {before}")
    path.write_text(data.replace(before, before + "\n" + after), encoding="utf-8")
def omit(path, terms):
    data = path.read_text(encoding="utf-8").splitlines()
    path.write_text("\n".join(line for line in data if not any(t in line for t in terms))+"\n", encoding="utf-8")

# The preview needs the game, not a second offline run of the basin simulation.
omit(Path("pom.xml"),["<module>desktop</module>", "<module>hydro</module>"])
omit(Path("web/pom.xml"),["ushutrace-hydro","target/site/atlas"])
src = Path("core/src/main/java/ru/eljah/ushu")
insert(src/"RowPose.java", "static final class Arm {", "int qaSide;")
insert(src/"RowPose.java", "void bend(double sign,double power){", "qaSide=sign<0?-1:1;")
insert(src/"Raft.java", "void arm(RowPose.Arm a,int coat,int skin){", "coat=a.qaSide<0?0x00fffe:0xff00ff;")
insert(src/"Raft.java", "int shade=mix(OUTLINE,coat,.55),light=mix(coat,0xffe1a5,.24);", "shade=light=coat;")
PY
mvn -pl web -am -Pweb package -DskipTests -Dgwt.optimize=0 > build.log 2>&1 || { tail -50 build.log; exit 1; }
javac -cp core/target/classes -d classes "$here/DepthQA.java"

# An ephemeral loopback port prevents accidental capture of a different local build.
python3 -u - <<'PY' >server.log 2>&1 &
from functools import partial
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
with ThreadingHTTPServer(("127.0.0.1",0), partial(SimpleHTTPRequestHandler, directory="web/target/site")) as httpd:
    Path("port").write_text(str(httpd.server_port))
    httpd.serve_forever()
PY
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
while [[ ! -s port ]]; do kill -0 "$pid"; sleep .1; done
export PORT="$(cat port)"
for action in rest stroke reverse; do
    mkdir -p "$action"
    unset REVERSE
    case "$action" in
        rest) export PHASE=0;;
        stroke) export PHASE=626;;
        reverse) export PHASE=780 REVERSE=1;;
    esac
    echo "Testing $action"
    node "$here/orbit.cjs" "$action" | tee "$action/render.log"
    java -cp classes:core/target/classes ru.eljah.ushu.DepthQA "$action" "$PHASE" ${REVERSE:+reverse} | tee "$action/visibility.log"
done
