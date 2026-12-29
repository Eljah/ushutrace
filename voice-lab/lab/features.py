"""40 log-mel bands, 25ms Hann, hop 10ms, two frames per GRU step."""

import hashlib
from pathlib import Path

import numpy as np
import soundfile as sf
import torch


def split_key(x):
    return hashlib.sha256(("ushut-v1:" + x).encode()).hexdigest()


def split_commands():
    ids = sorted({p.stem for p in Path("data/tt").glob("*/*.wav")}, key=split_key)
    assert len(ids) == 153
    return {
        s: ("test" if i < 30 else "dev" if i < 46 else "train")
        for i, s in enumerate(ids)
    }


def mels(x):
    t = torch.as_tensor(x, dtype=torch.float32)
    # One or two seconds, with zero padding of shorter utterances.
    t = t - t.mean(dim=1, keepdim=True)
    t = torch.cat([t[:, :1], t[:, 1:] - 0.97 * t[:, :-1]], 1)
    spec = (
        torch.stft(
            t,
            512,
            160,
            400,
            torch.hann_window(400),
            center=True,
            pad_mode="constant",
            return_complex=True,
        )
        .abs()
        .square()
    )
    edges = 700 * (
        torch.exp(torch.linspace(np.log(1 + 50 / 700), np.log(1 + 7600 / 700), 42)) - 1
    )
    f = torch.linspace(0, 8000, 257)[:, None]
    h = torch.minimum(
        (f - edges[:-2]) / (edges[1:-1] - edges[:-2]),
        (edges[2:] - f) / (edges[2:] - edges[1:-1]),
    ).clamp_min(0)
    e = spec.transpose(1, 2) @ h
    e = torch.maximum(e, e.amax((1, 2), keepdim=True) * 1.0e-7 + 1.0e-12).log()
    e = (e - e.mean((1, 2), keepdim=True)) / (
        e.std((1, 2), keepdim=True, correction=0) + 0.001
    )
    frames = (e.shape[1] // 2) * 2
    return (e[:, :frames:2] + e[:, 1:frames:2]) * 0.5


def prepare():
    group = split_commands()
    rows = []
    seen = {}
    for f in sorted(Path("data/tt").glob("*/*.wav")):
        x, sr = sf.read(f, dtype="float32")
        assert sr == 16000 and x.ndim == 1
        digest = hashlib.sha256(x.tobytes()).hexdigest()
        if digest in seen:
            print("duplicate audio", f, seen[digest])
            continue
        seen[digest] = f
        rows.append(
            (
                f.parent.name,
                group[f.stem],
                np.pad(x[:16000], (0, 16000 - min(len(x), 16000))),
                f.stem,
            )
        )
    feats = torch.cat(
        [
            mels(np.stack([r[2] for r in rows[i : i + 128]]))
            for i in range(0, len(rows), 128)
        ]
    )
    np.savez(
        "cache/commands.npz",
        x=feats.numpy(),
        labels=[r[0] for r in rows],
        split=[r[1] for r in rows],
        speaker=[r[3] for r in rows],
    )


if __name__ == "__main__":
    prepare()
