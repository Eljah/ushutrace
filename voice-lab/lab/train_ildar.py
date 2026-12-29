"""Adapt only the name and its two whole commands. Frozen feature extractors.
Run with python lab/train_ildar.py from voice-lab. No test waveform is used in the fit or model selection.
"""

import hashlib
import json
import shutil
import struct
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F
from check import load_model
from ildar_data import BASE, NAME, examples, original
from synth_data import LINES, centers, cut, mel
from train_whole import whole_features, whole_window

OUT = Path("out/ildar")
NETS = ("mixed", "balanced", "whole")
LABELS = (BASE / "mixed-128.labels").read_text().splitlines()
WHOLE = (BASE / "whole-128.labels").read_text().splitlines()
assert (
    WHOLE == LABELS + LINES[15:]
    and (BASE / "balanced-128.labels").read_text().splitlines() == LABELS
)
assert LABELS.index(NAME) == 10 and WHOLE[26:28] == ["илдар алга", "илдар табан"]


def inputs(rows):
    one, two = [], []
    truth = []
    for label, x in rows:
        c = centers(x)
        if " " not in label:
            c[0] = c[1] = c[2]
        one.extend(cut(x, t) for t in c[:2])
        two.append(whole_window(x))
        truth.append(WHOLE.index(label))
    return mel(one), whole_features(two), torch.tensor(truth)


def load_examples(split):
    original_rows = [(t, x) for _, t, x in original(split)]
    new = [(t, x) for *_, t, x in examples(split)]
    print(split, len(original_rows), len(new), flush=True)
    w, f, y = inputs(original_rows + new)
    return w, f, y, len(original_rows)


def embed(net, x):
    with torch.no_grad():
        return torch.cat([net.gru(b)[0].mean(1) for b in x.split(64)])


def save(model, net, labels, coeff, rows, directory):
    directory.mkdir(parents=True, exist_ok=True)
    with torch.no_grad():
        net.out.weight[rows] += coeff[:, :-1]
        net.out.bias[rows] += coeff[:, -1]
    src = BASE / (model + "-128")
    dest = directory / src.name
    shutil.copyfile(src.with_suffix(".labels"), dest.with_suffix(".labels"))
    with dest.with_suffix(".bin").open("wb") as file:
        file.write(struct.pack("<ii", 128, len(labels)))
        for p in net.parameters():
            file.write(p.detach().numpy().astype("<f4").tobytes())
    digest = lambda p: hashlib.sha256(p.with_suffix(".bin").read_bytes()).hexdigest()
    result = {
        "base_sha256": digest(src),
        "sha256": digest(dest),
        "labels": labels,
        "trainable_rows": [labels[i] for i in rows],
        "parameters": sum(p.numel() for p in net.parameters()),
    }
    dest.with_suffix(".json").write_text(
        json.dumps(result, indent=1, ensure_ascii=False) + "\n"
    )
    print(dest, digest(dest), flush=True)


def residual(x, z, y, idx, old, penalty):
    # Fit a small correction to the original logit. Minimize turn-taking
    # errors by replaying unrelated commands, their near misses and noise.
    x = F.pad(x, (0, 1), value=1)
    delta = torch.zeros((len(idx), x.shape[1]), requires_grad=True)
    opt = torch.optim.Adam([delta], lr=0.025)
    target = torch.isin(y, torch.tensor(idx))
    pos = target & ~old
    keep = ~target & old
    contrast = ~(target | old)
    for _ in range(170):
        opt.zero_grad()
        d = x @ delta.T
        scores = z.clone()
        scores[:, idx] += d
        ce = F.cross_entropy(scores, y, reduction="none")
        # Penalize chiefly gains on protected examples. Do not teach the model
        # that an isolated name is a valid two-word command.
        cost = (
            ce[pos].mean()
            + 0.18 * ce[old & target].mean()
            + 0.08 * ce[keep].mean()
            + 0.85 * ce[contrast].mean()
        )
        cost += penalty * (
            F.relu(d[keep]).square().mean()
            + 0.85 * F.relu(d[contrast]).square().mean()
            + 0.035 * delta.square().sum()
        )
        # Pay extra attention to competitors that already have nontrivial
        # posterior mass on other names. A rise there can steal a valid call.
        near = ~target & ((z[:, idx].amax(1) - z.amax(1)) > -4)
        cost += 0.012 * d[keep].square().mean() + 0.12 * F.relu(d[near]).square().mean()
        cost.backward()
        opt.step()
    return delta.detach()


def data(net, model, training):
    w, f, y, n = training
    whole = model == "whole"
    labels = WHOLE if whole else LABELS
    real = np.load("cache/names.npz")
    guard = np.load("cache/guard.npz")
    split = real["split"] == "train"
    assert set(guard["split"][-700:]) == {"train"} and set(guard["labels"][-700:]) == {
        "_other"
    }
    rx = torch.tensor(np.vstack([real["x"][split], guard["x"][-700:]]))
    ry = torch.tensor([labels.index(t) for t in real["labels"][split]] + [0] * 700)
    old = torch.arange(len(y)) < n
    if whole:
        xx = torch.cat([f, F.pad(rx, (0, 0, 25, 25))])
    else:
        xx = torch.cat([w, rx])
        idx = [
            [LABELS.index(t) for t in (text.split() if " " in text else (text, text))]
            for text in WHOLE
        ]
        y = torch.tensor(idx)[y].flatten()
        old = old.repeat_interleave(2)
    feats = embed(net, xx)
    return (
        feats,
        net.out(feats).detach(),
        torch.cat([y, ry]),
        torch.cat([old, torch.ones(len(ry), dtype=torch.bool)]),
    )


def assess(pred, y, n):
    a, b, c = pred
    order = torch.tensor(
        [[LABELS.index(t) for t in text.split()] for text in LINES[15:]]
    )
    combined = c.log_softmax(1)[:, 18:]
    for z in (a, b):
        v = z.log_softmax(1).reshape(-1, 2, len(LABELS))
        combined += 0.5 * (v[:, 0, order[:, 0]] + v[:, 1, order[:, 1]])
    columns = torch.tensor(list(range(12)) + list(range(18, 24)))
    best, k = combined[:, columns].topk(2, dim=1)
    win = columns[k[:, 0]]
    accept = (best[:, 0] >= -3) & (best[:, 0] - best[:, 1] >= 1)
    t = y - 18
    ix = torch.arange(len(y))
    mask = torch.isin(t, columns)

    def report(m):
        return [
            int(u[m].sum()) for u in (accept & (win == t), accept & (win != t), ~accept)
        ]

    focus = (ix >= n) & mask
    return {
        "original": report((ix < n) & mask),
        "joined": report(focus & ((t == 8) | (t == 9))),
        "other": report(focus & (t != 8) & (t != 9)),
        "isolated": report(t < 0),
    }


def fit():
    torch.set_num_threads(2)
    torch.manual_seed(728)
    train = load_examples("train")
    w, f, y, n = load_examples("dev")
    candidates = [0.035, 0.08, 0.18, 0.4, 0.8]
    trials = {p: [] for p in [0] + candidates}
    corrections = {}
    for model in NETS:
        net, meta = load_model(BASE / (model + "-128"))
        idx = [10, 26, 27] if model == "whole" else [10]
        feats, z, ty, old = data(net, model, train)
        test = embed(net, f if model == "whole" else w)
        baseline = net.out(test).detach()
        trials[0].append(baseline)
        for p in candidates:
            change = residual(feats, z, ty, idx, old, p)
            pred = baseline.clone()
            pred[:, idx] += F.pad(test, (0, 1), value=1) @ change.T
            trials[p].append(pred)
            corrections[model, p] = change
        print(model, "complete", flush=True)
    metrics = {p: assess(row, y, n) for p, row in trials.items()}
    for key, v in metrics.items():
        print(key, v, flush=True)

    def score(p):
        r = metrics[p]
        return sum(
            m * (r[k][0] - 4 * r[k][1])
            for m, k in [(2, "original"), (1, "joined"), (2, "other"), (3, "isolated")]
        )

    best = max(candidates, key=lambda p: (score(p), p))
    print("selected", best, flush=True)
    assert score(best) > score(0)
    for model in NETS:
        net, meta = load_model(BASE / (model + "-128"))
        idx = [10, 26, 27] if model == "whole" else [10]
        save(model, net, meta["labels"], corrections[model, best], idx, OUT)
    (OUT / "selection.json").write_text(
        json.dumps({"selected": best, "validation": metrics}, indent=1) + "\n"
    )


if __name__ == "__main__":
    fit()
