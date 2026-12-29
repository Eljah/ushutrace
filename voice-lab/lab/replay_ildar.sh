#!/usr/bin/env bash
# Run inside voice-lab after preparing the four corpora in ILDAR.md.
set -euo pipefail
export OMP_NUM_THREADS=2 MKL_NUM_THREADS=2 OPENBLAS_NUM_THREADS=1
python lab/ildar_stream.py
mvn -q -f ../pom.xml -pl core -am test-compile
gdx_version=$(sed -n 's:.*<gdx.version>\(.*\)</gdx.version>.*:\1:p' ../pom.xml)
gdx_jar="${MAVEN_REPO_LOCAL:-$HOME/.m2/repository}/com/badlogicgames/gdx/gdx/$gdx_version/gdx-$gdx_version.jar"
test -s "$gdx_jar"
cp="../core/target/classes:../core/target/test-classes:$gdx_jar"
run_model() {
    java -cp "$cp" ru.eljah.ushu.voice.IldarReplay "$1" > "cache/ildar/$2.tsv"
}
run_model out/synthetic before
run_model "${1:-../core/src/main/resources/assets/voice}" after
python lab/ildar_stream.py --compare
