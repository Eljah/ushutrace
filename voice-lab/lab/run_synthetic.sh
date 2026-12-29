#!/usr/bin/env bash
# From voice-lab, after the setup in SYNTHETIC.md.
set -euo pipefail
export OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
mkdir -p cache/tts out/synthetic
mvn -q -f java/pom.xml compile
python lab/silero_tt.py
python lab/espeak_tt.py
python lab/alt_tt.py
python lab/synth_data.py
python lab/train_mixed.py
python lab/train_mixed.py --balanced
python lab/train_whole.py
python lab/mixed_real.py
python lab/mms_test.py
python lab/test_mixed.py
python lab/extra_voices.py
python lab/test_whole.py
