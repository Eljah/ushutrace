"""Add background examples only from existing *training* speakers in TatSC."""

import io
import json
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import soundfile as sf
import torch
from features import mels, split_commands, split_key
from inventory import w, words
from select_audio import split


def prepare():
    d = dict(np.load("cache/center.npz"))
    ids = split_commands()
    selected = {r["fid"] for r in json.load(open("cache/subset.json"))}
    bg = []
    speakers = []
    # Keep the evaluation sets byte-for-byte identical and in the original order.
    # No xSID recording participates in training or choosing a checkpoint.
    for p in [
        Path("data/crowdsourced_web/train.parquet"),
        Path("data/crowdsourced_tg/train.parquet"),
    ]:
        options = []
        for j, r in enumerate(
            pq.read_table(
                p, columns=["text", "file_id", "speaker_id", "duration"]
            ).to_pylist()
        ):
            if r["file_id"] in selected or r["duration"] < 1.1:
                continue
            if split(r["speaker_id"], ids) != "train":
                continue
            if set(words(r["text"])) & set(w):
                continue
            options.append((split_key("negative:" + r["file_id"]), j, r["speaker_id"]))
        sub = {j: sp for _, j, sp in sorted(options)[:350]}
        start = 0
        for b in pq.ParquetFile(p).iter_batches(batch_size=400, columns=["audio"]):
            for j in range(start, start + len(b)):
                if j not in sub:
                    continue
                a, sr = sf.read(io.BytesIO(b[0][j - start].as_py()), dtype="float32")
                assert sr == 16000 and a.ndim == 1 and len(a) >= 16000
                i = len(a) // 2 - 8000
                bg.append(a[i : i + 16000])
                speakers.append(sub[j])
            start += len(b)
    assert not set(speakers) & set(d["speaker"][d["split"] != "train"])
    x = torch.cat(
        [mels(np.stack(bg[i : i + 100])) for i in range(0, len(bg), 100)]
    ).numpy()
    x[:, :12] = 0
    x[:, 37:] = 0
    d["x"] = np.concatenate([d["x"], x])
    for key, vals in [
        ("labels", ["_other"] * len(x)),
        ("speaker", speakers),
        ("split", ["train"] * len(x)),
    ]:
        d[key] = np.concatenate([d[key], vals])
    np.savez("cache/guard.npz", **d)
    print("additional training negatives", len(bg), len(set(speakers)), "speakers")


if __name__ == "__main__":
    prepare()
