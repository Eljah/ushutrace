"""Train on existing natural speech only. Run from the experiment root."""

import json
import math
import sys
import time
from pathlib import Path

import numpy as np
import torch
from features import prepare
from torch import nn


class Net(nn.Module):
    def __init__(self, width, n):
        super().__init__()
        self.gru = nn.GRU(40, width, num_layers=2, batch_first=True, dropout=0.17)
        self.out = nn.Linear(width, n)

    def forward(self, x):
        y, _ = self.gru(x)
        return self.out(y.mean(1))


def run(width, source, epochs=34):
    torch.manual_seed(1807)
    path = Path("out") / f"{source}-{width}"
    cache = "names" if source == "retain" else source
    d = np.load(f"cache/{cache}.npz")
    labels, y = np.unique(d["labels"], return_inverse=True)
    x = torch.from_numpy(d["x"])
    y = torch.tensor(y, dtype=torch.long)
    groups = {
        k: torch.tensor(np.where(d["split"] == k)[0]) for k in ["train", "dev", "test"]
    }
    train, dev, test = groups.values()
    seen = [set(d["speaker"][idx.numpy()]) for idx in (train, dev, test)]
    assert sum(map(len, seen)) == len(set.union(*seen))
    model = Net(width, len(labels))
    print(
        path,
        len(train),
        len(dev),
        len(test),
        sum(p.numel() for p in model.parameters()),
        "parameters",
    )
    opt = torch.optim.AdamW(model.parameters(), lr=0.003, weight_decay=0.01)
    best = (-1, 0)
    if source == "retain":
        # Match the original Tatar logits while learning a shared 15-way head.
        base = Path("out") / f"center-{width}"
        old = torch.load(str(base) + ".pt", weights_only=True)
        old_labels = json.loads(base.with_suffix(".json").read_text())["labels"]
        keep = torch.tensor([list(labels).index(w) for w in old_labels])
        model.gru.load_state_dict(old["gru"])
        with torch.no_grad():
            for k, v in model.out.named_parameters():
                v[keep] = old["out"][k]
            model.eval()
            tt = torch.tensor(d["corpus"] == "tt")
            target = torch.zeros(len(x), len(keep))
            for b in train[tt[train]].split(96):
                target[b] = model(x[b])[:, keep]
    elif source != "commands":
        model.gru.load_state_dict(
            torch.load(f"out/commands-{width}.pt", weights_only=True)["gru"]
        )

    def metrics(idx):
        model.eval()
        with torch.no_grad():
            scores = torch.cat([model(x[b]) for b in idx.split(128)])
            pred = scores.argmax(-1)
            cm = torch.bincount(
                len(labels) * y[idx] + pred, minlength=len(labels) ** 2
            ).view(len(labels), -1)
            macro = ((cm.diag() / cm.sum(1)).nanmean()).item()
            return (pred == y[idx]).float().mean().item(), macro, cm.tolist()

    loss = nn.CrossEntropyLoss(label_smoothing=0.025)
    history = []
    for ep in range(epochs):
        for g in opt.param_groups:
            g["lr"] = 0.0028 * (0.12 + 0.88 * math.cos(ep / epochs * math.pi / 2) ** 2)
        if source == "retain":
            for g in opt.param_groups:
                g["lr"] *= 0.48
        model.train()
        if source == "commands":
            order = train[torch.randperm(len(train))]
        else:
            counts = y[train].bincount(minlength=len(labels))
            order = train[
                torch.multinomial(
                    counts[y[train]].float().pow(-0.65), len(train), replacement=True
                )
            ]
        t = time.monotonic()
        good = 0
        for idx in order.split(96):
            opt.zero_grad(set_to_none=True)
            pred = model(x[idx])
            v = loss(pred, y[idx])
            if source == "retain":
                selected = idx[tt[idx]]
                if selected.numel():
                    v = v + 0.12 * nn.functional.mse_loss(
                        pred[tt[idx]][:, keep], target[selected]
                    )
            v.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 3.0)
            opt.step()
            good += int((pred.argmax(1) == y[idx]).sum())
        acc, macro, _ = metrics(dev)
        history.append([ep + 1, good / len(order), acc, macro])
        if macro > best[0]:
            best = macro, ep + 1
            torch.save(
                dict(gru=model.gru.state_dict(), out=model.out.state_dict()),
                str(path) + ".pt",
            )
        print(
            ep + 1,
            round(time.monotonic() - t, 2),
            "train %.3f dev %.3f macro %.3f best %d"
            % (good / len(order), acc, macro, best[1]),
            flush=True,
        )
    model.eval()
    weights = torch.load(str(path) + ".pt", weights_only=True)
    model.gru.load_state_dict(weights["gru"])
    model.out.load_state_dict(weights["out"])
    acc, macro, cm = metrics(test)
    result = dict(
        labels=labels.tolist(),
        best_epoch=best[1],
        history=history,
        accuracy=acc,
        balanced_accuracy=macro,
        confusion=cm,
    )
    print("TEST", acc, macro)
    Path(str(path) + ".json").write_text(
        json.dumps(result, ensure_ascii=False, indent=1)
    )
    torch.onnx.export(
        model,
        torch.zeros(1, 50, 40),
        str(path) + ".onnx",
        opset_version=17,
        input_names=["mel"],
        output_names=["scores"],
    )


if __name__ == "__main__":
    if not Path("cache/commands.npz").exists():
        prepare()
    for n in sys.argv[2:]:
        run(int(n), sys.argv[1])
