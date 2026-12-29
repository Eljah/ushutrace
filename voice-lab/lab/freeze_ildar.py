"""Optional one-time conversion of existing corpora, with frozen *base* GRUs only.
No gradients, optimizer, learned output scores or test labels in the fit files.
Run from voice-lab after preparing the corpora described in ILDAR.md.
"""

import gzip
import hashlib
import struct
import sys
from pathlib import Path

import torch
from ildar_data import examples
from train_ildar import BASE, NETS, data, embed, inputs, load_examples, load_model


def write_data(path, model, labels, old, features):
    digest = hashlib.sha256((BASE / (model + "-128.bin")).read_bytes()).digest()
    assert features.shape == (len(labels), 128)
    assert len(labels) == len(old)
    with (
        path.open("wb") as out,
        gzip.GzipFile(
            filename="", mode="wb", fileobj=out, mtime=0, compresslevel=6
        ) as file,
    ):
        file.write(b"USHTGRU1" + digest)
        file.write(struct.pack("<ii", *features.shape))
        file.write(labels.numpy().astype("u1").tobytes())
        file.write(old.numpy().astype("u1").tobytes())
        file.write(features.numpy().astype("<f4").tobytes())
    print(path, len(labels), hashlib.sha256(path.read_bytes()).hexdigest(), flush=True)


if __name__ == "__main__":
    torch.set_num_threads(2)
    root = Path(sys.argv[1] if len(sys.argv) > 1 else "cache/dl4j-frozen")
    root.mkdir(exist_ok=True, parents=True)
    train = load_examples("train")
    dev = load_examples("dev")
    test = (*inputs([(t, x) for *_, t, x in examples("test") if " " in t]), 0)
    for model in NETS:
        net, _ = load_model(BASE / (model + "-128"))
        features, _, labels, old = data(net, model, train)
        write_data(root / (model + "-train.gz"), model, labels, old, features)
        for split, (w, f, y, n) in [("dev", dev), ("joined", test)]:
            xx = f if model == "whole" else w
            count = 1 if model == "whole" else 2
            write_data(
                root / (model + "-" + split + ".gz"),
                model,
                y.repeat_interleave(count),
                (torch.arange(len(y)) < n).repeat_interleave(count),
                embed(net, xx),
            )
