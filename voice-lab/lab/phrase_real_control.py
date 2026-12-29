"""One negative attempt per real, held-out one-second word window.

Run after replay_names.sh. Use python lab/get_sova.py --transcripts if the
original SOVA transcript sidecars are missing. No audio is joined or trained.
"""

import json
from itertools import pairwise
from pathlib import Path

import numpy as np
import soundfile as sf
from inventory import words
from mixed_real import OUT, scores
from phrase_matrix import SETS, load, ranking
from synth_data import LINES, centers, cut, mel
from train_whole import whole_features, whole_window


def check_sources(test, keys):
    # For Russian speech these keys identify utterances, not speakers.
    offsets = json.loads(Path("out/offsets.json").read_text())
    tt = json.loads(Path("cache/subset.json").read_text())
    ru = {
        r["sha256"]: r["sentence"]
        for r in json.loads(Path("lab/ru_names.json").read_text())
    }
    for row in json.loads(Path("lab/sova.json").read_text()):
        if row["source"] == "sova":
            path = Path("cache/sova") / (row["sha"] + ".txt")
            if path.is_file():
                ru[row["sha"]] = path.read_text()
            else:
                # A local transcript index from the original corpus search.
                index = Path("rus") / ("sova_rudevices_" + row["file"] + ".matches")
                if not index.is_file():
                    raise FileNotFoundError("Run python lab/get_sova.py --transcripts")
                ru[row["sha"]] = dict(json.loads(index.read_text()))[row["row"]][
                    "transcription"
                ]
    for i in test:
        if i < len(offsets):
            row = tt[offsets[i][0]]
            assert row["part"] == "test" and row["speaker"] == keys[i]
            tokens = row["seq"]
        else:
            tokens = words(ru[keys[i].split("-", 1)[1]])
        assert tokens and not any(
            a + " " + b in LINES[15:] for a, b in pairwise(tokens)
        ), i


def main():
    dataset = np.load("cache/names.npz")
    keys = dataset["speaker"]
    mask = dataset["split"] == "test"
    test = np.flatnonzero(mask)
    assert len(test) == 293
    assert set(keys[mask]).isdisjoint(keys[~mask])
    assert set(keys[mask]).isdisjoint(np.load("cache/guard.npz")["speaker"][-700:])
    check_sources(test, keys)
    paths = [f"cache/cuts/{i}.wav" for i in test]
    audio, parts, whole = [], [], []
    for f in paths:
        x, sr = sf.read(f, dtype="float32")
        assert sr == 16000 and x.shape == (16000,)
        audio.append(x)
        parts.extend(cut(x, c) for c in centers(x)[:2])
        whole.append(whole_window(x))
    # Exclude stale/misindexed wav files from an earlier run.
    np.testing.assert_allclose(mel(audio).numpy(), dataset["x"][test], atol=1e-5)
    parts, whole = mel(parts), whole_features(whole)
    data = {"files": paths, "truth": np.full(len(paths), -99)}
    for name in ("mixed", "balanced", "whole"):
        _, _, z = scores(OUT / (name + "-128"), whole if name == "whole" else parts)
        assert np.isfinite(z).all()
        data[name] = z if name == "whole" else z.reshape(len(paths), 2, 18)
    np.savez("cache/phrase_real.npz", **data)
    _, logits, _ = load("real")
    _, _, gap, score = ranking(logits["fused"], SETS[18])
    print(f"False accepts per {len(test)} real windows, minimum gaps 0, 1, 2")
    for cost in (2, 3, 4):
        print(
            "maxCost",
            cost,
            [int(np.sum((-score <= cost) & (gap >= g))) for g in (0, 1, 2)],
        )


if __name__ == "__main__":
    main()
