"""Generate word windows from the training TTS only. No test synthesizer here."""

import hashlib
import json
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from features import mels

ROOT = Path("cache/tts")
LINES = Path("lab/phrases.txt").read_text().lower().splitlines()
ACTORS = LINES[:13]
ACTIONS = LINES[13:15]
assert LINES[15:] == [a + " " + b for a in ACTORS for b in ACTIONS]
ENGINES = {"silero": 8, "alt": 6, "espeak": 4}


def read(f):
    a, sr = sf.read(f, dtype="float32")
    assert sr == 16000 and a.ndim == 1 and len(a) >= 1600 and abs(a).max() > 0.001
    return a


def centers(a):
    """Fixed acoustic segmentation. No transcript or word length hint."""
    blocks = np.pad(a, (0, -len(a) % 160)).reshape(-1, 160)
    energy = (blocks.astype("d") ** 2).sum(1)
    active = np.flatnonzero(energy > energy.max() * 0.0025)
    start, end = active[0] * 160, (active[-1] + 1) * 160
    duration = end - start
    return [start + duration * k // 100 for k in (26, 76, 50)]


def cut(a, c):
    return np.pad(a, (8000, 8000))[c : c + 16000]


def mel(windows):
    x = torch.cat(
        [mels(np.stack(windows[i : i + 96])) for i in range(0, len(windows), 96)]
    )
    x[:, :12] = 0
    x[:, 37:] = 0
    return x


def files(engine, count):
    folders = sorted(d for d in (ROOT / engine).iterdir() if d.is_dir())
    assert len(folders) == count, (engine, len(folders))
    for directory in folders:
        for i, phrase in enumerate(LINES):
            f = directory / f"{i:03d}.wav"
            yield f, phrase, read(f), hashlib.sha256(f.read_bytes()).hexdigest()


def prepare():
    words = []
    part = []
    windows = []
    ids = []
    manifest = {}
    seen = set()
    for engine, n in ENGINES.items():
        for f, phrase, a, digest in files(engine, n):
            assert digest not in seen
            seen.add(digest)
            split = "dev" if "tat_albina" in f.parent.name else "train"
            manifest[str(f.relative_to(ROOT))] = dict(
                split=split, sha256=digest, samples=len(a)
            )
            w = phrase.split()
            c = centers(a)
            for word, center in zip(w, c[2:] if len(w) == 1 else c[:2]):
                words.append(word)
                part.append(split)
                ids.append(f.parent.name + "/" + f.name)
                for jitter in (0, -800, 800):
                    windows.append(cut(a, center + jitter))
    x = mel(windows).reshape(len(words), 3, 50, 40)
    assert len(words) == 1206
    np.savez("cache/synth.npz", x=x.numpy(), split=part, labels=words, clip=ids)
    Path("out/synthetic/train-manifest.json").write_text(
        json.dumps(manifest, indent=1) + "\n"
    )
    print(
        "total files", len(seen), "train", part.count("train"), "dev", part.count("dev")
    )


if __name__ == "__main__":
    prepare()
