#!/usr/bin/env bash
# Reproduce from this directory with preinstalled training dependencies and Java 17+.
set -euo pipefail
export OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
bash lab/download.sh replay
mvn -q -f java/pom.xml compile
python lab/features.py
python lab/inventory.py
python lab/select_audio.py
python lab/replay.py
python lab/center.py
python lab/background.py
OMP_NUM_THREADS=3 MKL_NUM_THREADS=3 python lab/train.py commands 128
python lab/train.py commands 192 256
python lab/train.py river 128 192 256
python lab/train.py center 128
python lab/train.py guard 128
python lab/verify.py out/commands-{128,192,256} out/river-{128,192,256} out/center-128 out/guard-128
python lab/external.py out/river-{128,192,256} out/center-128 out/guard-128
python lab/novel.py
if [[ ${1:-} == names ]]; then
  bash lab/replay_names.sh
  python lab/train.py names 128
  python lab/train.py retain 128
  python lab/verify.py out/names-128 out/retain-128
  python lab/external.py out/names-128 out/retain-128
  python lab/name_report.py
  python lab/stream_names.py
  python lab/tt_probe.py
fi
python lab/report.py
