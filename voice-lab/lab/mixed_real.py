"""Test old and new models on exactly the same held-out real audio."""

import json
from pathlib import Path

import numpy as np
import torch
from check import load_model
from synth_data import ACTIONS, ACTORS

OUT = Path("out/synthetic")
MODELS = {
    "names": Path("out/names-128"),
    "mixed": OUT / "mixed-128",
    "balanced": OUT / "balanced-128",
}


def scores(base, x):
    net, meta = load_model(base)
    with torch.inference_mode():
        logits = torch.cat([net(b) for b in torch.as_tensor(x).split(96)])
        p, y = logits.softmax(1).max(1)
    return np.array(meta["labels"])[y.numpy()], p.numpy(), logits.numpy()


def real():
    data = np.load("cache/names.npz")
    test = data["split"] == "test"
    true = data["labels"][test]
    target = np.isin(true, ACTORS + ACTIONS)
    ru = np.isin(true, ["аня", "егор", "глеб"])
    x = data["x"][test]
    if not Path("cache/xsid.npz").is_file():
        from external import external as prepare_xsid

        prepare_xsid()
    external = np.load("cache/xsid.npz")
    background = external["x"].copy()
    background[:, :12] = 0
    background[:, 37:] = 0
    report = {}
    for name, base in MODELS.items():
        y, p, _ = scores(base, x)
        bg, bp, _ = scores(base, background)
        table = {}
        for t in (0, 0.5, 0.75, 0.9, 0.95):
            ok = (y == true) & (p >= t)
            hits = 0
            offset = 0
            for n in external["spans"]:
                first = None
                for i in range(offset, offset + n):
                    if bp[i] < t:
                        continue
                    if bg[i] in ACTORS:
                        first = i
                    elif bg[i] in ACTIONS and first is not None and 1 <= i - first <= 6:
                        hits += 1
                        break
                offset += n
            assert offset == len(bg)

            def metric(mask):
                return [int((ok & mask).sum()), int(mask.sum())]

            table[t] = dict(
                all=metric(np.ones_like(target)),
                targets=metric(target),
                tatar=metric(target & ~ru),
                russian_names=metric(ru),
                false_crew_on_non_command=int(
                    ((p >= t) & (~target) & np.isin(y, ACTORS)).sum()
                ),
                false_pairs_xsid=hits,
                by_word={w: metric(true == w) for w in sorted(set(true))},
            )
            print(
                name,
                t,
                {k: v for k, v in table[t].items() if k != "by_word"},
                flush=True,
            )
        report[name] = table
    result = dict(
        clips=len(external["spans"]),
        seconds=float(external["seconds"]),
        windows=len(bg),
        models=report,
    )
    (OUT / "real.json").write_text(
        json.dumps(result, indent=1, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    real()
