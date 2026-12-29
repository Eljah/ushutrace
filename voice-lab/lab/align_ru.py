"""Build the public evaluation-window manifest once, using Russian CTC for timing only."""

import hashlib
import json
import re
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from cut import force
from scipy.signal import resample_poly

NAMES = {"аня", "егор", "глеб"}


def audio(file, sha):
    assert hashlib.sha256(file.read_bytes()).hexdigest() == sha
    a, rate = sf.read(file, dtype="float32")
    if a.ndim == 2:
        a = a.mean(axis=1)
    return a if rate == 16000 else resample_poly(a, 16000, rate)


def align():
    from transformers import Wav2Vec2ForCTC

    folder = Path("teacher/ru")
    model = Wav2Vec2ForCTC.from_pretrained(
        folder, local_files_only=True, weights_only=True
    ).eval()
    vocab = json.loads((folder / "vocab.json").read_text())
    items = []
    for d in json.loads(Path("lab/sova.json").read_text()):
        if d["source"] != "sova":
            continue
        file = Path("cache/sova") / (d["sha"] + ".wav")
        d.pop("windows")
        items.append((file.with_suffix(".txt").read_text(), audio(file, d["sha"]), d))
    for d in json.loads(Path("lab/ru_names.json").read_text()):
        items.append(
            (
                d["sentence"],
                audio(Path("cache/ru") / d["file"], d["sha256"]),
                dict(source="extra", file=d["file"], sha=d["sha256"]),
            )
        )
    rows = []
    with torch.inference_mode(), torch.autocast("cpu", dtype=torch.bfloat16):
        for text, a, d in items:
            seq = re.findall("[а-яё]+", text.lower())
            scorefile = Path("cache/ru") / (d["sha"] + ".npy")
            if not scorefile.exists():
                x = torch.tensor((a - a.mean()) / np.sqrt(a.var() + 1e-7))
                score = model(x[None, :]).logits[0].float().log_softmax(-1).numpy()
                np.save(scorefile, score)
            path = force(seq, np.load(scorefile), vocab, blank=0, unknown=3)
            if path is None:
                raise ValueError(d)
            times = []
            for i, word in enumerate(seq):
                start = sum(len(w) + 1 for w in seq[:i])
                frames = np.flatnonzero(
                    (path >= start * 2 + 1) & (path < 2 * (start + len(word)))
                )
                times.append((word, int((frames[0] + frames[-1]) * 160 + 200)))
            targets = [(w, c) for w, c in times if w in NAMES]
            assert targets, d
            neg = [
                c
                for w, c in times
                if len(w) >= 3 and all(abs(c - p) > 12800 for _, p in targets)
            ]
            print(len(rows), d["file"][:12], targets, flush=True)
            rows.append(
                dict(
                    d,
                    windows=targets + ([("_other", neg[len(neg) // 2])] if neg else []),
                )
            )
    Path("lab/sova.json").write_text(
        json.dumps(rows, indent=1, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    align()
