"""Authoring tool for the GRU-independent, quantized windows used after full retraining."""

import gzip
import json
import struct
import sys
from pathlib import Path

import numpy as np
import torch
from ildar_data import examples
from train_ildar import inputs, load_examples


def verify_splits():
    seen = {}

    def assign(key, split):
        assert seen.setdefault(str(key), str(split)) == split

    corpus = np.load("cache/names.npz")
    for speaker, split in zip(corpus["speaker"], corpus["split"]):
        assign(speaker, split)
    for speaker in np.load("cache/guard.npz")["speaker"][-700:]:
        assign(speaker, "train")
    subset = json.loads(Path("cache/subset.json").read_text())
    for row in json.loads(Path(__file__).with_name("ildar_actions.json").read_text()):
        assign(subset[row["i"]]["speaker"], row["split"])
    for kind in ("real", "ru"):
        for row in json.loads(
            Path("cache/ildar_" + kind + "/manifest.json").read_text()
        ):
            assign(row["speaker"], row["split"])
    print("Checked speaker or source keys", len(seen))


def write(root, split, data):
    w, f, y, n = data
    words = w.numpy()[:, 12:37, :].reshape(len(y), -1)
    full = f.numpy().reshape(len(y), -1)
    features = np.concatenate([words, full], axis=1)
    scale = np.abs(features).max(axis=1) / 127
    assert np.isfinite(scale).all() and (scale > 0).all()
    q = np.rint(features / scale[:, None]).astype("i1")
    assert q.shape == (len(y), 6000)
    for i in range(0, len(y), 680):
        path = root / (split + f"-{i // 680}.gz")
        part = slice(i, i + 680)
        labels = y.numpy()[part].astype("u1")
        with (
            path.open("wb") as raw,
            gzip.GzipFile(filename="", fileobj=raw, mode="wb", mtime=0) as out,
        ):
            out.write(
                b"USHTSEQ1"
                + struct.pack("<II", len(labels), min(len(labels), max(0, n - i)))
            )
            out.write(labels.tobytes())
            out.write(scale[part].astype("<f4").tobytes())
            out.write(q[part].tobytes())
        print(path, len(labels), path.stat().st_size, flush=True)


if __name__ == "__main__":
    torch.set_num_threads(2)
    root = Path(sys.argv[1] if len(sys.argv) > 1 else "cache/dl4j-phrases")
    root.mkdir(exist_ok=True, parents=True)
    verify_splits()
    for split in ("train", "dev"):
        write(root, split, load_examples(split))
    write(
        root,
        "joined",
        (*inputs([(t, x) for *_, t, x in examples("test") if " " in t]), 0),
    )
