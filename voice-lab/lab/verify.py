"""Run Java/ONNX/PyTorch parity check on held-out real WAVs."""

import json
import subprocess
import sys
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch
from export import export
from train import Net


def verify(prefix):
    export(prefix)
    labels = Path(prefix + ".labels").read_text().splitlines()
    weights = torch.load(prefix + ".pt", weights_only=True)
    source = Path(prefix).name.split("-")[0]
    d = np.load("cache/names.npz" if source == "retain" else "cache/" + source + ".npz")
    idx = np.where(d["split"] == "test")[0]
    m = Net(weights["out"]["weight"].shape[1], len(labels))
    m.gru.load_state_dict(weights["gru"])
    m.out.load_state_dict(weights["out"])
    m.eval()
    x = d["x"][idx]
    with torch.inference_mode():
        scores = m(torch.from_numpy(x)).numpy()
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 1
    model = ort.InferenceSession(
        prefix + ".onnx", opts, providers=["CPUExecutionProvider"]
    )
    res = np.vstack([model.run(None, {"mel": i[None, :]})[0] for i in x])
    if source == "commands":
        paths = [
            str(Path("data/tt") / d["labels"][i] / (d["speaker"][i] + ".wav"))
            for i in idx
        ]
    else:
        paths = [f"cache/cuts/{i}.wav" for i in idx]
    j = subprocess.check_output(
        [
            "java",
            "-XX:-UsePerfData",
            "-Dushut.center="
            + str(source in ("center", "guard", "names", "retain")).lower(),
            "-cp",
            "java/target/classes",
            "ru.eljah.ushu.voice.GruClassifier",
            prefix + ".bin",
            prefix + ".labels",
            *paths,
        ],
        text=True,
    )
    j = np.array([[float(r) for r in line.split("\t")[2:]] for line in j.splitlines()])
    report = {"tested": len(idx)}
    for key, e in [("onnx", res), ("java", j)]:
        assert scores.shape == e.shape
        report[key] = {
            "max_abs": float(np.max(abs(scores - e))),
            "argmax_matches": int(np.sum(scores.argmax(1) == e.argmax(1))),
        }
    print(prefix, report, flush=True)
    Path(prefix + "-check.json").write_text(json.dumps(report, indent=2))
    assert all(report[k]["argmax_matches"] == len(idx) for k in ["java", "onnx"])


if __name__ == "__main__":
    for prefix in sys.argv[1:]:
        verify(prefix)
