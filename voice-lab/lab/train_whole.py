"""Exploratory alternative: a single decision over a two-second utterance.
Only sees the original three training engines, the training and dev voices
are unchanged. MMS did not enter optimization, but earlier results motivated this trial.
"""

import hashlib
import json
import math
from pathlib import Path

import numpy as np
import torch
from check import load_model
from export import export
from features import mels
from synth_data import ENGINES, LINES, centers, files
from train import Net

OUT = Path("out/synthetic/whole-128")


def whole_window(a):
    c = centers(a)[2]
    return np.pad(a, (16000, 16000))[c : c + 32000]


def whole_features(windows):
    return torch.cat(
        [mels(np.stack(windows[i : i + 64])) for i in range(0, len(windows), 64)]
    )


def fit():
    torch.manual_seed(4628)
    old, meta = load_model(Path("out/names-128"))
    labels = meta["labels"] + [s for s in LINES if s not in meta["labels"]]
    assert len(labels) == 44
    net = Net(128, len(labels))
    net.gru.load_state_dict(old.gru.state_dict())
    with torch.no_grad():
        for k, p in net.out.named_parameters():
            p[:15] = old.out.state_dict()[k]
    train = []
    dev = []
    ty = []
    dy = []
    manifest = json.loads(Path("out/synthetic/train-manifest.json").read_text())
    for engine, n in ENGINES.items():
        for path, text, a, sha in files(engine, n):
            m = manifest[str(path.relative_to("cache/tts"))]
            assert m["sha256"] == sha
            if m["split"] == "dev":
                dev.append(whole_window(a))
                dy.append(labels.index(text))
            else:
                train.append(whole_window(a))
                ty.append(labels.index(text))
    x = whole_features(train)
    y = torch.tensor(ty)
    vx = whole_features(dev)
    vy = torch.tensor(dy)
    d = np.load("cache/names.npz")

    def part(name):
        mask = d["split"] == name
        return torch.nn.functional.pad(
            torch.tensor(d["x"][mask]), (0, 0, 25, 25)
        ), torch.tensor([labels.index(w) for w in d["labels"][mask]])

    rx, ry = part("train")
    dx, dy = part("dev")
    neg = torch.nn.functional.pad(
        torch.tensor(np.load("cache/guard.npz")["x"][-700:]), (0, 0, 25, 25)
    )
    assert len(x) == 574 and len(vx) == 164
    opt = torch.optim.AdamW(net.parameters(), lr=0.0025)
    loss = torch.nn.CrossEntropyLoss(label_smoothing=0.02)
    best = -1
    history = []
    epochs = 32
    for ep in range(epochs):
        net.train()
        for g in opt.param_groups:
            g["lr"] = 0.003 * (0.15 + 0.85 * math.cos(ep / epochs * math.pi / 2) ** 2)
        order = torch.randperm(len(x))
        for i in order.split(64):
            ri = torch.multinomial(
                ry.bincount()[ry].float() ** (-0.5), 48, replacement=True
            )
            a = x[i].clone()
            # The same shift applies to the entire example. No fragment splicing.
            a = torch.roll(a, int(torch.randint(-4, 5, (1,))), 1)
            a += torch.randn_like(a) * 0.04
            for b in range(len(i)):
                j = int(torch.randint(0, 37, (1,)))
                a[b, :, j : j + 3] = 0
            z = torch.cat([a, rx[ri], neg[torch.randint(0, len(neg), (12,))]])
            t = torch.cat([y[i], ry[ri], torch.zeros(12, dtype=torch.long)])
            opt.zero_grad(set_to_none=True)
            v = loss(net(z), t)
            v.backward()
            torch.nn.utils.clip_grad_norm_(net.parameters(), 3.0)
            opt.step()
        net.eval()
        with torch.no_grad():
            matches = (net(vx).argmax(1) == vy).reshape(-1, 41)
            single = matches[:, :15].float().mean().item()
            calls = matches[:, 15:].float().mean().item()
            original = (net(dx).argmax(1) == dy).float().mean().item()
        score = 0.50 * calls + 0.20 * single + 0.30 * original
        history.append(
            dict(
                epoch=ep + 1,
                real_dev=original,
                single=single,
                phrase=calls,
                score=score,
            )
        )
        if score > best:
            best = score
            best_epoch = ep + 1
            torch.save(
                dict(gru=net.gru.state_dict(), out=net.out.state_dict()),
                OUT.with_suffix(".pt"),
            )
        print(ep + 1, original, single, calls, best_epoch, flush=True)
    OUT.with_suffix(".json").write_text(
        json.dumps(
            dict(
                labels=labels,
                best_epoch=best_epoch,
                history=history,
                parameters=sum(p.numel() for p in net.parameters()),
            ),
            indent=1,
            ensure_ascii=False,
        )
        + "\n"
    )
    export(str(OUT))
    model, _ = load_model(OUT)
    torch.onnx.export(
        model,
        torch.zeros(1, 100, 40),
        str(OUT) + ".onnx",
        opset_version=17,
        input_names=["mel"],
        output_names=["scores"],
    )
    print("locked", hashlib.sha256(OUT.with_suffix(".bin").read_bytes()).hexdigest())


if __name__ == "__main__":
    fit()
