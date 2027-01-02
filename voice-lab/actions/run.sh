#!/usr/bin/env bash
# Run from the repository root. See voice-lab/ACTIONS.md for WAV preparation.
set -euo pipefail
root=${1:-voice-lab/cache/actions}
out="$root/classes"
mkdir -p "$out"
gdx="$HOME/.m2/repository/com/badlogicgames/gdx/gdx/1.13.1/gdx-1.13.1.jar"
test -r "$gdx" || mvn -q -pl core -DskipTests compile
src=core/src/main/java/ru/eljah/ushu/voice
javac -encoding UTF-8 -cp "$gdx" -d "$out" "$src"/{PhraseEngine,LocalPhraseScorer,LocalLogMels,Endpoint,Features}.java voice-lab/actions/*.java
run_task() {
    java -XX:-UsePerfData -XX:ActiveProcessorCount=5 -Xmx1200m -cp "$out:$gdx" "ru.eljah.ushu.voice.$@"
}
run_task TrainActions "$root" "$root/actions.bin"
run_task ReplayActions "$root/actions.bin" "$root/dev" > "$root/dev.tsv"
run_task ReplayActions "$root/actions.bin" "$root/dev/v5_cis_base/tat_albina_plain" --parity > "$root/parity.tsv"
if test -d "$root/eval"; then
    run_task ReplayActions "$root/actions.bin" "$root/eval" > "$root/eval.tsv"
fi
