#!/usr/bin/env bash
# Run after replay.py and center.py. The original 924 samples retain their splits.
set -euo pipefail
export OMP_NUM_THREADS=1 MKL_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1
python lab/golos.py
python lab/fetch_ru_names.py
python lab/get_sova.py
python lab/names.py
