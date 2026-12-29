"""One decision per complete xSID clip. Negative control only, no training.

Run from voice-lab with python lab/negatives.py. Duration and active are
seconds. Active spans the first to last 10 ms energy block above the threshold
in centers(), including internal pauses. Whole sees the middle two seconds
(zero padded for short speech). The word models see two local windows.
"""

import io
import re
import zipfile
from itertools import pairwise
from pathlib import Path

import numpy as np
import soundfile as sf
from inventory import words
from mixed_real import OUT, scores
from scipy.signal import resample_poly
from synth_data import ACTIONS, ACTORS, LINES, centers, cut, mel
from train_whole import whole_features, whole_window


def inputs():
    parts, whole, duration, active = [], [], [], []
    contains = 0
    with zipfile.ZipFile("external/xsid.zip") as z:
        root = next(
            p for p in z.namelist() if p.endswith("/data/tatar/text/test_adapted.conll")
        )
        texts = dict(
            re.findall(
                r"# id: (test_\d+).*?\n# text TAT: ([^\n]+)",
                z.read(root).decode(),
                re.DOTALL,
            )
        )
        clips = sorted(
            p
            for p in z.namelist()
            if "/data/tatar/audio/test/" in p and p.endswith(".wav")
        )
        assert len(clips) == len({Path(p).stem.strip() for p in clips}) == 499
        for p in clips:
            tokens = words(texts[Path(p).stem.strip()])
            if any(a in ACTORS and b in ACTIONS for a, b in pairwise(tokens)):
                raise ValueError(f"Command in negative control: {p}")
            contains += int(bool(set(tokens).intersection(LINES[:15])))
            x, sr = sf.read(io.BytesIO(z.read(p)), dtype="float32")
            if sr == 48000:
                x = resample_poly(x, 1, 3)
                sr = 16000
            assert sr == 16000 and x.ndim == 1
            c1, c2, _ = centers(x)
            duration.append(len(x) / sr)
            # 76% - 26% is exactly half of a span quantized to 160 samples.
            active.append(2 * (c2 - c1) / sr)
            parts.extend(cut(x, c) for c in (c1, c2))
            whole.append(whole_window(x))
    print(f"{len(clips)} clips, {contains} containing a command word, no full commands")
    data = {
        "files": np.array(clips),
        "duration": np.array(duration),
        "active": np.array(active),
    }
    for key in ("duration", "active"):
        d = data[key]
        print(
            key,
            "min/median/max",
            np.quantile(d, [0, 0.5, 1]),
            "sum",
            d.sum(),
            "at most 2s",
            (d <= 2).sum(),
        )
    return data, mel(parts), whole_features(whole)


def main():
    data, parts, whole = inputs()
    thresholds = (0, 0.5, 0.75, 0.9, 0.95)
    print("Unconstrained top-1 command counts at confidence >=", thresholds)
    for name in ("mixed", "balanced", "whole"):
        y, p, logits = scores(
            OUT / (name + "-128"), whole if name == "whole" else parts
        )
        assert np.isfinite(logits).all()
        if name == "whole":
            assert logits.shape == (499, 44)
            valid = np.isin(y, LINES[15:])
            data[name] = logits
        else:
            assert logits.shape == (998, 18)
            valid = np.isin(y[::2], ACTORS) & np.isin(y[1::2], ACTIONS)
            p = p.reshape(-1, 2).min(1)
            data[name] = logits.reshape(499, 2, 18)
        print(name, [int(np.sum(valid & (p >= t))) for t in thresholds])
    Path("cache").mkdir(exist_ok=True)
    np.savez("cache/negative_phrases.npz", **data)


if __name__ == "__main__":
    main()
