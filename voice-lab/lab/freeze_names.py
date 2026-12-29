"""Regenerate centered log-mel windows from names.py and background.py. No test windows."""

import gzip
import struct
import sys
from pathlib import Path

import numpy as np


def write(path, d, mask, labels):
    features = d["x"][mask]
    assert (
        np.isfinite(features).all()
        and not features[:, :12].any()
        and not features[:, 37:].any()
    )
    assert not (set(d["split"][mask]) - {"train", "dev"})
    with (
        path.open("wb") as raw,
        gzip.GzipFile(filename="", fileobj=raw, mode="wb", mtime=0) as out,
    ):
        out.write(b"USHTMEL1" + struct.pack("<I", len(features)))
        out.write(bytes(labels.index(t) for t in d["labels"][mask]))
        out.write(features[:, 12:37].astype("<f4").tobytes())
    print(path, len(features))


if __name__ == "__main__":
    root = Path(sys.argv[1] if len(sys.argv) > 1 else "cache/dl4j-names")
    root.mkdir(exist_ok=True, parents=True)
    labels = Path("out/names-128.labels").read_text().splitlines()
    d = np.load("cache/names.npz")
    for split in ("train", "dev"):
        mask = d["split"] == split
        assert set(d["corpus"][mask]) == {"tt", "golos"}
        write(root / (split + ".gz"), d, mask, labels)
    bg = np.load("cache/guard.npz")
    assert set(bg["split"][-700:]) == {"train"} and set(bg["labels"][-700:]) == {
        "_other"
    }
    assert set(bg["speaker"][-700:]).isdisjoint(d["speaker"][d["split"] != "train"])
    write(root / "background.gz", bg, slice(-700, None), labels)
