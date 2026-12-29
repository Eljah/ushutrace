#!/usr/bin/env bash
# Full CPU training, separate from the game build. Invoke from voice-lab.
set -euo pipefail
export OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 OMP_THREAD_LIMIT=1
export MAVEN_OPTS="${MAVEN_OPTS:-} -Xmx1200m"
(cd dl4j && sha256sum -c SHA256SUMS)
if [[ "${1:-}" == adapt ]]; then
    (cd out/java-base && sha256sum -c SHA256SUMS)
    mvn -B -ntp -f dl4j/pom.xml compile exec:java \
        "-Dexec.args=adapt . out/java-base dl4j/target/game"
    exit
fi
if [[ $# != 0 ]]; then
    echo "Usage: bash dl4j/retrain.sh [adapt]" >&2
    exit 2
fi
base=dl4j/target/from-scratch
if [[ -e $base ]]; then
    echo "Move $base before starting a fresh run." >&2
    exit 2
fi
test -d data/tt || bash lab/download.sh commands
java speech/Restore.java
mkdir -p "$base"
mvn -B -ntp -f dl4j/pom.xml compile
run_stage() {
    local stage=$1
    shift
    mvn -B -ntp -f dl4j/pom.xml exec:java "-Dexec.args=$*" | tee "$base/$stage.log"
}
OPENBLAS_NUM_THREADS=2 OMP_NUM_THREADS=2 OMP_THREAD_LIMIT=2 run_stage commands commands data/tt "$base" 34
run_stage names transfer . "$base" names 34
run_stage mixed transfer . "$base" mixed 24
run_stage balanced transfer . "$base" balanced 24
run_stage whole transfer . "$base" whole 32
run_stage adapt adapt . "$base" "$base/adapted"
