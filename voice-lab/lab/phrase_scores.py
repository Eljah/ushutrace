"""Replay both synthetic cohorts without supplying word counts or boundaries."""

import csv
import json

import numpy as np
from mixed_real import OUT, scores
from synth_data import LINES, ROOT, centers, cut, files, mel
from train_whole import whole_features, whole_window


def run(engine, variants, metadata, seen, *, dev=False):
    parts, whole, paths, truth = [], [], [], []
    manifest = {c["file"]: c["sha256"] for c in metadata}
    for f, phrase, a, digest in files(engine, variants):
        p = str(f.relative_to(ROOT))
        if dev and p not in manifest:
            continue
        assert digest not in seen and manifest[p] == digest
        seen.add(digest)
        paths.append(p)
        truth.append(LINES.index(phrase) - 15)
        parts.extend(cut(a, c) for c in centers(a)[:2])
        whole.append(whole_window(a))
    assert len(paths) == len(manifest) == (4 * 26 if dev else variants * 41)
    parts, whole = mel(parts), whole_features(whole)
    data = {"files": paths, "truth": truth}
    for name in ("mixed", "balanced", "whole"):
        y, _, z = scores(OUT / (name + "-128"), whole if name == "whole" else parts)
        assert np.isfinite(z).all()
        if name != "whole":
            z = z.reshape(len(paths), 2, 18)
            y = [a + " " + b for a, b in y.reshape(-1, 2)]
        data[name] = z
        if dev:
            continue
        # A strict replay check against the earlier unrestricted decisions.
        fname = (
            "extra-" + name
            if engine == "extra"
            else ("mms-whole" if name == "whole" else name + "-calls")
        )
        with (OUT / (fname + ".csv")).open() as f:
            prior = {r["file"]: r for r in csv.DictReader(f)}
        for p, t, guess in zip(paths, truth, y):
            if t >= 0:
                assert (
                    LINES[t + 15] == prior[p]["expected"]
                    and guess == prior[p]["predicted"]
                ), (p, guess, prior[p])
        print(
            engine, name, sum(t >= 0 and g == LINES[t + 15] for t, g in zip(truth, y))
        )
    np.savez("cache/phrase_" + ("dev" if dev else engine) + ".npz", **data)


if __name__ == "__main__":
    train = json.loads((OUT / "train-manifest.json").read_text())
    seen = {c["sha256"] for c in train.values()}
    run("mms", 9, json.loads((OUT / "mms-manifest.json").read_text())["clips"], seen)
    run("extra", 19, json.loads((OUT / "ext-manifest.json").read_text()), seen)

    dev = [
        dict(file=p, **m)
        for p, m in train.items()
        if m["split"] == "dev" and int(p[-7:-4]) >= 15
    ]
    run("silero", 8, dev, set(), dev=True)
