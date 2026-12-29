"""Diagnostics: evaluate held-out speakers with and without repeated source prompts."""

import json
from pathlib import Path

import numpy as np
import torch
from train import Net

meta = json.loads(Path("cache/subset.json").read_text())
rows = json.loads(Path("out/offsets.json").read_text())
prompts = {tuple(meta[j]["seq"]) for j, _, _, split, _ in rows if split == "train"}
test_rows = [
    (tuple(meta[j]["seq"]) in prompts, w) for j, _, w, s, _ in rows if s == "test"
]
targets = {
    "бергә",
    "барыгыз",
    "булат",
    "илдар",
    "зилә",
    "ләйсән",
    "аида",
    "алга",
    "табан",
}
result = {}
for source in ("center", "river"):
    d = np.load("cache/" + source + ".npz")
    x = torch.from_numpy(d["x"][d["split"] == "test"])
    for width in [128] if source == "center" else [128, 192, 256]:
        key = f"{source}-{width}"
        prefix = "out/" + key
        w = torch.load(prefix + ".pt", weights_only=True)
        lab = Path(prefix + ".labels").read_text().splitlines()
        m = Net(width, len(lab))
        m.gru.load_state_dict(w["gru"])
        m.out.load_state_dict(w["out"])
        m.eval()
        with torch.inference_mode():
            pred = [lab[i] for i in m(x).argmax(1)]
        result[key] = {}
        for seen in (True, False):
            a = [
                k == ref
                for (old, ref), k in zip(test_rows, pred)
                if old == seen and ref in targets
            ]
            result[key]["seen" if seen else "unseen"] = {"correct": sum(a), "n": len(a)}
print(result)
Path("out/novel.json").write_text(json.dumps(result, indent=2))
