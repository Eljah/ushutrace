"""Replay the SOVA evaluation set. Read one source shard at a time."""

import hashlib
import json
import re
import subprocess
import sys
import tempfile
from collections import defaultdict
from pathlib import Path

import pyarrow.parquet as pq

ROOT = "https://huggingface.co/datasets/bond005/sova_rudevices/resolve/d9197eacfb0afff29d90a2d4e7d0d98a5dfb54bc/data/"
OUT = Path("cache/sova")


def fetch(file, rows, transcripts=False):
    def dest(row):
        return OUT / (row["sha"] + ".wav")

    needed = {
        d["row"]: d
        for d in rows
        if transcripts
        or not dest(d).exists()
        or hashlib.sha256(dest(d).read_bytes()).hexdigest() != d["sha"]
    }
    if not needed:
        return
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        shard = Path(temp) / "source.parquet"
        subprocess.run(
            ["curl", "--retry", "3", "-fsSL", ROOT + file, "-o", str(shard)], check=True
        )
        offset = 0
        for batch in pq.ParquetFile(shard).iter_batches(batch_size=96):
            for idx in list(needed):
                if not offset <= idx < offset + len(batch):
                    continue
                d = needed.pop(idx)
                row = batch.slice(idx - offset, 1).to_pylist()[0]
                a = row["audio"]["bytes"]
                if (
                    d["windows"][0][0]
                    not in re.findall("[а-яё]+", row["transcription"].lower())
                    or hashlib.sha256(a).hexdigest() != d["sha"]
                ):
                    raise ValueError((file, idx))
                dest(d).write_bytes(a)
                if transcripts:
                    dest(d).with_suffix(".txt").write_text(row["transcription"])
            if not needed:
                break
            offset += len(batch)
        if needed:
            raise ValueError(file)
    print("Checked", file, flush=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    grouped = defaultdict(list)
    for row in json.loads(Path("lab/sova.json").read_text()):
        if row["source"] == "sova":
            grouped[row["file"]].append(row)
    for file, rows in grouped.items():
        fetch(file, rows, "--transcripts" in sys.argv)
