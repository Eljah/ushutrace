"""Supplementary 19 unseen voices and single-pass utterance classification."""

import csv
import io
import json
import zipfile
from pathlib import Path

import numpy as np
import onnxruntime as ort
import soundfile as sf
from mixed_real import MODELS, OUT, scores
from scipy.signal import resample_poly
from synth_data import LINES, ROOT, centers, cut, files, mel, read
from test_mixed import java
from train_whole import whole_features, whole_window

WHOLE = OUT / "whole-128"


def summary(rows):
    def metric(group):
        return dict(
            total=len(group),
            correct=sum(r["correct"] for r in group),
            accepted_correct=sum(r["expected"] == r["decision"] for r in group),
            accepted_wrong=sum(
                r["decision"] not in ("_reject", r["expected"]) for r in group
            ),
        )

    return dict(
        words=metric([r for r in rows if r["kind"] == "word"]),
        phrases=metric([r for r in rows if r["kind"] == "phrase"]),
        by_prompt={s: metric([r for r in rows if r["expected"] == s]) for s in LINES},
    )


def group(engine, n, manifest):
    seen = {
        r["sha256"]
        for r in json.loads((OUT / "train-manifest.json").read_text()).values()
    }
    rows = list(files(engine, n))
    hashes = [r[3] for r in rows]
    assert len(set(hashes)) == len(rows) == n * 41
    assert not set(hashes) & seen
    assert {str(f.relative_to(ROOT)): s for f, t, a, s in rows} == {
        d["file"]: d["sha256"] for d in manifest
    }
    items = []
    features = []
    whole = []
    for f, text, a, sha in rows:
        c = centers(a)
        i = len(features)
        features.extend(cut(a, k) for k in (c[:2] if " " in text else c[2:]))
        items.append((f, text, slice(i, len(features))))
        whole.append(whole_window(a))
    x = whole_features(whole)
    w = mel(features)
    report = {}
    for name, model in {**MODELS, "whole": WHOLE}.items():
        if engine == "mms" and name != "whole":
            continue
        direct = name == "whole"
        y, p, logits = scores(model, x if direct else w)
        if direct:
            paths = [f for f, _, _ in items]
            j = java(model, "whole", paths)
            labels = [r[1] for r in j]
            assert labels == y.tolist(), [
                i for i, (a, b) in enumerate(zip(labels, y)) if a != b
            ]
            opts = ort.SessionOptions()
            opts.intra_op_num_threads = 1
            onnx = ort.InferenceSession(
                str(model) + ".onnx", opts, providers=["CPUExecutionProvider"]
            )
            check = np.vstack([onnx.run(None, {"mel": a[None]})[0] for a in x.numpy()])
            assert np.array_equal(logits.argmax(1), check.argmax(1))
            np.testing.assert_allclose(logits, check, rtol=0.0001, atol=0.0001)
        predictions = []
        for i, (f, text, s) in enumerate(items):
            prediction = str(y[i]) if direct else " ".join(y[s])
            confidence = float(p[i] if direct else min(p[s]))
            decision = (
                prediction if prediction in LINES and confidence >= 0.75 else "_reject"
            )
            if direct:
                assert j[i][3] == decision
            predictions.append(
                dict(
                    file=str(f.relative_to(ROOT)),
                    kind="phrase" if " " in text else "word",
                    expected=text,
                    predicted=prediction,
                    correct=text == prediction,
                    confidence=round(confidence, 6),
                    decision=decision,
                )
            )
        with (OUT / (engine + "-" + name + ".csv")).open(
            "w", encoding="utf8", newline=""
        ) as fp:
            wri = csv.DictWriter(
                fp, fieldnames=list(predictions[0]), lineterminator="\n"
            )
            wri.writeheader()
            wri.writerows(predictions)
        report[name] = summary(predictions)
        print(engine, name, report[name]["words"], report[name]["phrases"], flush=True)
    return report


def real():
    data = np.load("cache/names.npz")
    mask = data["split"] == "test"
    true = data["labels"][mask]
    x = whole_features(
        [whole_window(read(Path(f"cache/cuts/{i}.wav"))) for i in np.flatnonzero(mask)]
    )
    y, p, _ = scores(WHOLE, x)
    target = np.isin(true, LINES)
    report = dict(
        words=int((y == true).sum()),
        total=len(y),
        targets=int(((y == true) & target).sum()),
        n=int(target.sum()),
    )
    # The whole-utterance classifier scans external negatives with two-second windows.
    frames = []
    spans = []
    with zipfile.ZipFile("external/xsid.zip") as z:
        for f in sorted(z.namelist()):
            if "/data/tatar/audio/test/" not in f or not f.endswith(".wav"):
                continue
            a, sr = sf.read(io.BytesIO(z.read(f)), dtype="float32")
            if sr == 48000:
                a = resample_poly(a, 1, 3)
                sr = 16000
            assert sr == 16000
            v = np.lib.stride_tricks.sliding_window_view(
                np.pad(a, (16000, 16000)), 32000
            )[::4000]
            spans.append(slice(len(frames), len(frames) + len(v)))
            frames.extend(v)
    assert len(spans) == 499
    y, p, _ = scores(WHOLE, whole_features(frames))
    pairs = np.isin(y, LINES[15:])
    report["false_pairs_xsid"] = {
        t: sum(bool(np.any(pairs[s] & (p[s] >= t))) for s in spans)
        for t in (0, 0.5, 0.75, 0.9, 0.95)
    }
    print(report, flush=True)
    return report


if __name__ == "__main__":
    result = {
        "mms": group(
            "mms", 9, json.loads((OUT / "mms-manifest.json").read_text())["clips"]
        ),
        "extra": group(
            "extra", 19, json.loads((OUT / "ext-manifest.json").read_text())
        ),
        "real": real(),
    }
    (OUT / "supplement.json").write_text(
        json.dumps(result, indent=1, ensure_ascii=False) + "\n"
    )
