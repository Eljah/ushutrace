"""Build byte-identical Java replay inputs and compare decisions in both releases."""

import csv
import io
import struct
import sys
import zipfile
from collections import Counter
from pathlib import Path

import numpy as np
import soundfile as sf
from ildar_data import CACHE, export_test, pcm
from scipy.signal import resample_poly
from synth_data import LINES, ROOT


def save(path, clips):
    with path.open("wb") as f:
        f.write(struct.pack(">i", len(clips)))
        for clip in clips:
            signal, rate = sf.read(clip, dtype="float32")
            if rate == 48000:
                signal = resample_poly(signal, 1, 3)
            else:
                assert rate == 16000
            assert signal.ndim == 1
            f.write(struct.pack(">i", len(signal)) + pcm(signal).tobytes())


def prepare():
    export_test()
    commands = []
    with (CACHE / "list.tsv").open("w", encoding="utf8") as out:
        for k, voices in [("mms", 9), ("extra", 19)]:
            parts = sorted(d for d in (ROOT / k).iterdir() if d.is_dir())
            assert len(parts) == voices
            for folder in parts:
                for i, label in enumerate(LINES[15:]):
                    name = folder / f"{i + 15:03d}.wav"
                    commands.append(name)
                    print(k, i, label, name.relative_to(ROOT), sep="\t", file=out)
    save(CACHE / "pcm.bin", commands)
    test = np.flatnonzero(np.load("cache/names.npz")["split"] == "test")
    assert len(test) == 293
    save(CACHE / "real.bin", [Path("cache/cuts") / f"{i}.wav" for i in test])
    with zipfile.ZipFile("external/xsid.zip") as z:
        clips = sorted(
            p
            for p in z.namelist()
            if "/data/tatar/audio/test/" in p and p.endswith(".wav")
        )
        assert len(clips) == 499
        save(CACHE / "xsid.bin", [io.BytesIO(z.read(q)) for q in clips])


def compare():
    def read(tag):
        with (CACHE / (tag + ".tsv")).open(encoding="utf8") as f:
            return {
                (r["set"], r["mode"], r["file"]): r
                for r in csv.DictReader(f, delimiter="\t")
            }

    old, new = read("before"), read("after")
    assert len(old) == len(new) == 504 + 168 + 98 + 2 * (499 + 293)
    assert old.keys() == new.keys()
    for trial in [old, new]:
        stats = Counter()
        for key, r in trial.items():
            group, mode, file = key
            exp = r["expected"]
            guess = r["accepted"]
            status = "match" if guess == exp else ("skip" if guess == "-" else "wrong")
            if group == "joined":
                group = file.split("/")[0]
            stats[mode, group, status] += 1
            if exp.startswith("Илдар") and key[0] != "joined":
                stats[mode, "Илдар", status] += 1
        for mode, group in sorted({(m, g) for m, g, _ in stats}):
            print(
                "before" if trial is old else "after",
                mode,
                group,
                *[stats[mode, group, s] for s in ["match", "wrong", "skip"]],
            )
    changes = Counter(
        (r["set"], r["expected"])
        for k, r in old.items()
        if new[k]["accepted"] != r["accepted"]
    )
    print("changed outcomes", changes)


if __name__ == "__main__":
    if "--compare" in sys.argv:
        compare()
    else:
        prepare()
