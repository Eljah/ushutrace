"""Build disjoint training and evaluation examples without storing user audio.
Run from voice-lab. See ILDAR.md for input preparation and split semantics.
"""

import hashlib
import json
import struct
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
import soundfile as sf
from align_ru import audio as read_golos
from synth_data import LINES, centers, read

CACHE = Path("cache/ildar")
BASE = Path("out/synthetic")
NAME = "илдар"
VERBS = ("алга", "табан")


def trimmed(x):
    a, b, _ = centers(x)
    n = (b - a) * 2
    start = a - round(0.26 * n)
    y = x[max(0, start - 250) : start + n + 250].copy()
    ramp = min(80, len(y) // 8)
    y[:ramp] *= np.linspace(0, 1, ramp)
    y[-ramp:] *= np.linspace(1, 0, ramp)
    return y / max(0.0001, float(np.max(np.abs(y))))


def join(x, y, pause, rng, train):
    name, verb = trimmed(x), trimmed(y)
    gain = rng.uniform(0.65, 1.25) if train else 0.95
    a = np.r_[name, np.zeros(16 * pause), verb * gain].astype("f")
    if train:
        speed = rng.uniform(0.86, 1.13)
        a = np.interp(np.arange(0, len(a), speed), np.arange(len(a)), a).astype("f")
    return a * (0.82 / max(0.001, float(np.max(np.abs(a)))))


def sources(partition):
    seen = {}
    groups = defaultdict(list)
    for k in ("real", "ru"):
        base = Path("cache/ildar_" + k)
        for r in json.loads((base / "manifest.json").read_text()):
            lang = r["lang"]
            text = r["text"].lower()
            if lang == "ru":
                assert text == "ильдар"
            else:
                assert lang == "tt" and text in (NAME, NAME + " алга", NAME + " табан")
            p = base / r["file"]
            assert seen.setdefault(r["speaker"], r["split"]) == r["split"]
            if r["split"] != partition:
                continue
            if k == "real":
                h = hashlib.sha256(
                    sf.read(p, dtype="int16")[0].astype("<i2").tobytes()
                ).hexdigest()
                src = r["source"] + ("-prior" if r["prior"] else "")
            else:
                h = hashlib.sha256(p.read_bytes()).hexdigest()
                src = "Silero-" + lang
            assert h == r["sha256"]
            groups[r["split"]].append((src, p, NAME + text[len(text.split()[0]) :]))
    return groups


def verbs(partition):
    audio = np.load("cache/audio.npz")
    meta = json.loads(Path("cache/subset.json").read_text())
    clips = defaultdict(list)
    for r in json.loads(Path(__file__).with_name("ildar_actions.json").read_text()):
        if r["split"] != partition:
            continue
        idx = r["i"]
        row = meta[idx]
        assert r["sha"] == row["sha"] and r["split"] == row["part"]
        assert r["text"] in VERBS and r["text"] in row["seq"]
        clips[r["split"], r["text"]].append(audio[f"arr_{idx}"][r["a"] : r["b"]])
    return clips


def original(split):
    for file, m in json.loads((BASE / "train-manifest.json").read_text()).items():
        if m["split"] != split:
            continue
        p = Path("cache/tts") / file
        assert hashlib.sha256(p.read_bytes()).hexdigest() == m["sha256"]
        yield p, LINES[int(p.stem)], read(p)


def confusable(split):
    # Same corpus, partition and alignment as names.py. Include other names
    # with the exact same edit and channel changes as the new recordings.
    for row in json.loads(Path("lab/golos.json").read_text()):
        if not 0.18 <= round(row["end"] - row["start"], 3) <= 0.8:
            continue
        part = "dev" if int(row["sha"][:8], 16) % 7 == 0 else "train"
        if part != split:
            continue
        assert row["word"] in ("егор", "аня", "глеб")
        p = Path("cache/golos/{shard}-{group}-{row}.opus".format(**row))
        audio = read_golos(p, row["sha"])
        yield (
            str(p),
            row["word"],
            audio[round(16000 * row["start"]) : round(16000 * row["end"])],
        )


def examples(split):
    # Held-out commands below are assembled only from held-out pieces.
    train = split == "train"
    rng = np.random.default_rng({"train": 2877, "dev": 2878, "test": 2879}[split])
    native = verbs(split)
    synthetic = defaultdict(list)
    count = Counter()
    if train:
        for p, t, a in original(split):
            if t in VERBS:
                synthetic[t].append(a)

    def command(x, t, repeat):
        choices = synthetic[t] if repeat % 2 else native[split, t]
        i = count[t, repeat]
        count[t, repeat] += 1
        pause = int(rng.integers(10, 106)) if train else 55
        return join(x, choices[i % len(choices)], pause, rng, train)

    for src, p, t in sources(split)[split]:
        a = read(p)
        yield src, p.name, t, a
        if " " in t:
            continue
        for j in range(2 if train else 1):
            for v in VERBS:
                yield (
                    src,
                    p.stem + "-" + str(j) + "-" + v,
                    t + " " + v,
                    command(a, v, j),
                )
    if split != "test":
        for p, t, a in confusable(split):
            for v in VERBS:
                yield "Golos-control", p, t + " " + v, command(a, v, 0)
    if train:
        # Other actors with the same seams and action sources protect against
        # learning the splice, the pause or the speaker change as a name cue.
        for p, t, a in original(split):
            if t in LINES[:13] and t != NAME:
                for j in range(2):
                    for v in VERBS:
                        yield "contrast", str(p), t + " " + v, command(a, v, j)


def pcm(a):
    return np.clip(np.rint(32768 * a), -32768, 32767).astype(">i2")


def export_test():
    CACHE.mkdir(exist_ok=True, parents=True)
    rows = list(examples("test"))
    rows = [(src, f, t, a) for src, f, t, a in rows if " " in t]
    with (
        (CACHE / "test.bin").open("wb") as output,
        (CACHE / "test.tsv").open("w") as names,
    ):
        output.write(struct.pack(">i", len(rows)))
        for src, f, t, a in rows:
            names.write(f"joined\t{LINES.index(t) - 15}\t{t}\t{src}/{f}\n")
            output.write(struct.pack(">i", len(a)) + pcm(a).tobytes())
    print("held-out composite commands", Counter(k for k, *_ in rows))


if __name__ == "__main__":
    export_test()
