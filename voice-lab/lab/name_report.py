"""Disaggregate the original Tatar test, names and unrelated speech."""

import json
from pathlib import Path

import numpy as np
import torch
from align_ru import NAMES
from check import load_model


def audit():
    d = np.load("cache/names.npz")
    report = {}
    for source in ["center", "names", "retain"]:
        net, meta = load_model(Path("out") / (source + "-128"))
        test = d["split"] == "test"
        with torch.no_grad():
            p, y = net(torch.from_numpy(d["x"][test])).softmax(1).max(1)
        pred = np.array(meta["labels"])[y.numpy()]
        true = d["labels"][test]
        corp = d["corpus"][test]
        ru = np.isin(true, list(NAMES))
        tt = (corp == "tt") & ~np.isin(true, ["_other", "сул", "уң"])
        other = (corp != "tt") & (true == "_other")
        result = {}
        for threshold in [0, 0.5, 0.75, 0.9]:
            accepted = p.numpy() >= threshold
            hit = accepted & (pred == true)

            def metric(mask):
                return [int((mask & hit).sum()), int(mask.sum())]

            words = {w: metric(true == w) for w in np.unique(true)}
            r = dict(
                tt=metric(tt),
                ru=metric(ru),
                sova=metric(ru & (corp == "sova")),
                extra=metric(ru & (corp == "extra")),
                false_names_ru=[
                    int((other & accepted & np.isin(pred, list(NAMES))).sum()),
                    int(other.sum()),
                ],
                false_names_tt=[
                    int(((corp == "tt") & accepted & np.isin(pred, list(NAMES))).sum()),
                    int((corp == "tt").sum()),
                ],
                words=words,
            )
            if threshold == 0:
                print(
                    source,
                    {k: v for k, v in r.items() if k != "words"},
                    {w: words[w] for w in ["аня", "егор", "глеб", "алга", "табан"]},
                )
                print(
                    "extra",
                    list(
                        zip(true[(corp == "extra") & ru], pred[(corp == "extra") & ru])
                    ),
                )
            result[str(threshold)] = r
        report[source] = result
    Path("out/names-by-source.json").write_text(
        json.dumps(report, indent=2, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    audit()
