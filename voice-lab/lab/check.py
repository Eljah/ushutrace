"""Validate the committed models and evaluate them using just ONNX or the manual exports."""

import json
import sys
import struct
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch
from train import Net


def load_model(base):
    meta = json.loads(base.with_suffix(".json").read_text())
    classes = base.with_suffix(".labels").read_text().splitlines()
    assert classes == meta["labels"]
    raw = base.with_suffix(".bin").read_bytes()
    width, n = struct.unpack("<ii", raw[:8])
    assert len(classes) == n
    net = Net(width, n)
    floats = torch.from_numpy(np.frombuffer(raw, dtype="<f4", offset=8).copy())
    assert len(floats) == sum(p.numel() for p in net.parameters())
    torch.nn.utils.vector_to_parameters(floats, net.parameters())
    net.eval()
    return net, meta


def check(include_names=False):
    for model in sorted(Path("out").glob("*.bin")):
        base = model.with_suffix("")
        if not include_names and base.stem.split("-")[0] in {"names", "retain"}:
            continue
        net, meta = load_model(base)
        source = base.name.split("-")[0]
        d = np.load("cache/names.npz" if source == "retain" else f"cache/{source}.npz")
        ids = d["split"] == "test"
        x = d["x"][ids]
        y = d["labels"][ids]
        with torch.no_grad():
            scores = net(torch.from_numpy(x)).numpy()
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        session = ort.InferenceSession(
            str(base) + ".onnx", options, providers=["CPUExecutionProvider"]
        )
        ort_out = np.concatenate([session.run(None, {"mel": i[None]})[0] for i in x])
        np.testing.assert_allclose(scores, ort_out, rtol=0.0001, atol=0.0001)
        cm = np.zeros_like(meta["confusion"])
        for label, k in zip(y, scores.argmax(1)):
            cm[meta["labels"].index(label), k] += 1
        assert cm.tolist() == meta["confusion"]
        print(base, cm.trace(), cm.sum(), "OK", flush=True)


if __name__ == "__main__":
    check("--names" in sys.argv)
