"""Adapt the 15-class network to include synthetic Tatar commands.
Selection uses real dev and one reserved Silero voice. No MMS data or labels."""

import hashlib
import json
import math
import sys
from pathlib import Path

import numpy as np
import torch
from check import load_model
from export import export
from train import Net

BASE = Path("out/names-128")
DIR = Path("out/synthetic")


def run(conservative=False):
    OUT = DIR / ("balanced-128" if conservative else "mixed-128")
    DIR.mkdir(parents=True, exist_ok=True)
    torch.manual_seed(1807)
    old, meta = load_model(BASE)
    real = np.load("cache/names.npz")
    guard = np.load("cache/guard.npz")
    synth = np.load("cache/synth.npz")
    words = meta["labels"] + sorted(set(synth["labels"]) - set(meta["labels"]))
    assert words[-3:] == ["гөлназ", "суллар", "уңнар"]
    net = Net(128, len(words))
    net.gru.load_state_dict(old.gru.state_dict())
    nc = len(meta["labels"])
    with torch.no_grad():
        for key, p in net.out.named_parameters():
            p[:nc] = old.out.state_dict()[key]

    def split(d, k):
        mask = d["split"] == k
        return torch.from_numpy(d["x"][mask]), torch.tensor(
            [words.index(w) for w in d["labels"][mask]]
        )

    rx, ry = split(real, "train")
    dx, dy = split(real, "dev")
    sx, sy = split(synth, "train")
    vx, vy = split(synth, "dev")
    vx = vx[:, 0]
    assert len(vy) == 4 * 67
    assert (guard["split"][-700:] == "train").all() and (
        guard["labels"][-700:] == "_other"
    ).all()
    assert not set(guard["speaker"][-700:]) & set(
        real["speaker"][real["split"] != "train"]
    )
    extra = torch.from_numpy(guard["x"][-700:])
    with torch.no_grad():
        teacher = torch.cat([old(b) for b in rx.split(96)])
    opt = torch.optim.AdamW(net.parameters(), lr=0.0014, weight_decay=0.01)
    ce = torch.nn.CrossEntropyLoss(label_smoothing=0.02)

    def order(y, n):
        return torch.multinomial(
            y.bincount()[y].float().pow(-0.42), n, replacement=True
        )

    history = []
    best = -1
    epochs = 24
    batch = 16
    for epoch in range(epochs):
        for g in opt.param_groups:
            g["lr"] = 0.0015 * (
                0.13 + 0.87 * math.cos(epoch / epochs * math.pi / 2) ** 2
            )
        net.train()
        r = order(ry, 56 * batch).reshape(batch, 56)
        # The second recipe limits action overexposure in the synthetic set.
        # Each action occurs in all 13 calls, while each name occurs in two.
        if conservative:
            s = torch.multinomial(
                sy.bincount()[sy].float().reciprocal(), 42 * batch, replacement=True
            ).reshape(batch, 42)
        else:
            s = order(sy, 64 * batch).reshape(batch, 64)
        for ri, si in zip(r, s):
            # A real-only teacher helps retain the existing classes.
            aug = sx[si, torch.randint(3, (len(si),))]
            neg = extra[torch.randint(len(extra), (30 if conservative else 12,))]
            inputs = torch.cat([rx[ri], aug, neg])
            labels = torch.cat(
                [ry[ri], sy[si], torch.full((len(neg),), words.index("_other"))]
            )
            opt.zero_grad(set_to_none=True)
            pred = net(inputs)
            loss = ce(pred, labels) + (
                0.09 if conservative else 0.04
            ) * torch.nn.functional.mse_loss(pred[: len(ri), :nc], teacher[ri])
            if conservative:
                # Keep the 3 new outputs from claiming ordinary old training words.
                loss = (
                    loss
                    + 0.2
                    * torch.relu(
                        1 + pred[: len(ri), nc:].amax(1) - pred[: len(ri), :nc].amax(1)
                    ).mean()
                )
            loss.backward()
            torch.nn.utils.clip_grad_norm_(net.parameters(), 3.0)
            opt.step()
        net.eval()
        with torch.inference_mode():

            def best_class(x):
                return torch.cat([net(b) for b in x.split(96)]).argmax(1)

            real_ok = best_class(dx) == dy
            recall = (
                torch.stack([real_ok[dy == i].float().mean() for i in dy.unique()])
                .mean()
                .item()
            )
            correct = (best_class(vx) == vy).reshape(-1, 67)
            singles = correct[:, :15].float().mean().item()
            phrases = correct[:, 15:].reshape(-1, 2).all(1).float().mean().item()
            score = 0.55 * recall + 0.35 * phrases + 0.10 * singles
        history.append(
            dict(
                epoch=epoch + 1,
                real_dev_macro=recall,
                synthetic_single=singles,
                synthetic_phrase=phrases,
                score=score,
            )
        )
        if score > best:
            best = score
            best_epoch = epoch + 1
            torch.save(
                dict(gru=net.gru.state_dict(), out=net.out.state_dict()),
                OUT.with_suffix(".pt"),
            )
        print(
            epoch + 1,
            round(recall, 4),
            round(phrases, 4),
            round(singles, 4),
            best_epoch,
            flush=True,
        )
    result = dict(
        labels=words,
        best_epoch=best_epoch,
        history=history,
        parameters=sum(p.numel() for p in net.parameters()),
        base_sha256=hashlib.sha256(BASE.with_suffix(".bin").read_bytes()).hexdigest(),
    )
    OUT.with_suffix(".json").write_text(
        json.dumps(result, indent=1, ensure_ascii=False) + "\n"
    )
    export(str(OUT))
    trained, _ = load_model(OUT)
    torch.onnx.export(
        trained,
        torch.zeros(1, 50, 40),
        str(OUT) + ".onnx",
        opset_version=17,
        input_names=["mel"],
        output_names=["scores"],
    )
    print("locked", hashlib.sha256(OUT.with_suffix(".bin").read_bytes()).hexdigest())


if __name__ == "__main__":
    run("--balanced" in sys.argv)
