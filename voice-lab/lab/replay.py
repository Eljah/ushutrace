"""Reproduce 924 windows using recorded offsets with hash and partition checks.
No teacher model or forced alignment is required for replay."""

import hashlib
import json
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from cut import window
from features import mels, split_commands


def replay():
    table = json.loads(Path("out/offsets.json").read_text())
    metadata = json.loads(Path("cache/subset.json").read_text())
    audio = np.load("cache/audio.npz")
    Path("cache/cuts").mkdir(exist_ok=True)
    labels = []
    speakers = []
    parts = []
    xs = []
    known = split_commands()
    for n, (j, center, word, part, sha) in enumerate(table):
        r = metadata[j]
        assert r["part"] == part and any(w == word for w, i in r["markers"])
        assert known.setdefault(r["speaker"], part) == part
        v = window(audio[f"arr_{j}"], center)
        pcm = np.clip(np.round(v * 32768), -32768, 32767).astype("<i2")
        assert hashlib.sha256(pcm.tobytes()).hexdigest() == sha
        if part == "test":
            sf.write(f"cache/cuts/{n}.wav", pcm, 16000, subtype="PCM_16")
        labels.append(word)
        speakers.append(r["speaker"])
        parts.append(part)
        xs.append(pcm.astype("f") / 32768)
    feats = torch.cat(
        [mels(np.stack(xs[i : i + 128])) for i in range(0, len(xs), 128)]
    ).numpy()
    np.savez("cache/river.npz", x=feats, split=parts, labels=labels, speaker=speakers)
    print("Replayed", len(xs), "real speech windows")


if __name__ == "__main__":
    replay()
