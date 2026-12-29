"""Compare fixed models on uncut MMS recordings and cross-check Java/ONNX."""

import csv
import hashlib
import json
import subprocess

import numpy as np
import onnxruntime as ort
from mixed_real import MODELS, OUT, scores
from synth_data import LINES, ROOT, centers, cut, files, mel


def java(base, mode, paths):
    s = subprocess.check_output(
        [
            "java",
            "-XX:-UsePerfData",
            "-cp",
            "java/target/classes",
            "ru.eljah.ushu.voice.CommandProbe",
            str(base) + ".bin",
            str(base) + ".labels",
            mode,
            *map(str, paths),
        ],
        text=True,
    )
    j = [line.split("\t") for line in s.splitlines()]
    assert [s[0] for s in j] == list(map(str, paths))
    return j


def run():
    train = {
        v["sha256"]
        for v in json.loads((OUT / "train-manifest.json").read_text()).values()
    }
    held = json.loads((OUT / "mms-manifest.json").read_text())
    assert (
        held["recognizer_sha256"]
        == hashlib.sha256((OUT / "mixed-128.bin").read_bytes()).hexdigest()
    )
    truth = {r["file"]: r["sha256"] for r in held["clips"]}
    assert (
        len(train) == 738
        and len(truth) == 369
        and not train.intersection(truth.values())
    )
    assert len(set(truth.values())) == 369
    items = []
    windows = []
    for path, phrase, a, sha in files("mms", 9):
        assert truth[str(path.relative_to(ROOT))] == sha
        c = centers(a)
        # Isolated words and two-word calls are separate tasks. No word boundaries supplied.
        word = " " not in phrase
        i = len(windows)
        windows.extend(cut(a, k) for k in (c[2:] if word else c[:2]))
        items.append(
            (path, phrase, "word" if word else "phrase", slice(i, len(windows)))
        )
    x = mel(windows).numpy()
    human = np.load("cache/names.npz")
    human_x = human["x"][human["split"] == "test"]
    results = {}
    for model, base in MODELS.items():
        print("evaluating", model, flush=True)
        y, p, logits = scores(base, x)
        z, q, real_logits = scores(base, human_x)
        api = {}
        for mode in ("word", "phrase"):
            paths = [path for path, _, kind, _ in items if mode == kind]
            api.update(
                {path: line for path, line in zip(paths, java(base, mode, paths))}
            )
        err = 0
        rows = []
        for path, expected, kind, s in items:
            predicted = " ".join(y[s])
            confidence = float(p[s].min())
            ok = predicted == expected
            j = api[path]
            assert j[1] == predicted, (path, j[1], predicted)
            err = max(err, abs(float(j[2]) - confidence))
            valid = predicted in LINES and (kind == "phrase") == (" " in predicted)
            accepted = valid and confidence >= 0.75
            assert j[3] == (predicted if accepted else "_reject")
            rows.append(
                dict(
                    file=str(path.relative_to(ROOT)),
                    kind=kind,
                    expected=expected,
                    predicted=predicted,
                    correct=ok,
                    confidence=round(confidence, 6),
                    decision=j[3],
                )
            )
        opts = ort.SessionOptions()
        opts.intra_op_num_threads = 1
        onnx = ort.InferenceSession(
            str(base) + ".onnx", opts, providers=["CPUExecutionProvider"]
        )
        xx = np.concatenate([x, human_x])
        yy = np.concatenate([logits, real_logits])
        other = np.vstack([onnx.run(None, {"mel": i[None]})[0] for i in xx])
        np.testing.assert_allclose(yy, other, rtol=0.0001, atol=0.0001)
        assert np.array_equal(yy.argmax(1), other.argmax(1))
        clips = [
            f"cache/cuts/{i}.wav" for i in np.flatnonzero(human["split"] == "test")
        ]
        raw = subprocess.check_output(
            [
                "java",
                "-Dushut.center=true",
                "-cp",
                "java/target/classes",
                "ru.eljah.ushu.voice.GruClassifier",
                str(base) + ".bin",
                str(base) + ".labels",
                *clips,
            ],
            text=True,
        )
        assert [a.split("\t")[1] for a in raw.splitlines()] == z.tolist()

        def summary(group):
            return dict(
                total=len(group),
                correct=sum(r["correct"] for r in group),
                accepted_correct=sum(r["expected"] == r["decision"] for r in group),
                accepted_wrong=sum(
                    r["decision"] not in ("_reject", r["expected"]) for r in group
                ),
            )

        calls = [r for r in rows if r["kind"] == "phrase"]
        report = dict(
            words=summary([r for r in rows if r["kind"] == "word"]),
            phrases=summary(calls),
            actor_correct=sum(
                r["expected"].split()[0] == r["predicted"].split()[0] for r in calls
            ),
            verb_correct=sum(
                r["expected"].split()[1] == r["predicted"].split()[1] for r in calls
            ),
            by_prompt={
                s: summary([r for r in rows if r["expected"] == s]) for s in LINES
            },
            checks=dict(
                java_mms=len(api),
                java_real=len(clips),
                java_confidence_max_error=err,
                onnx_windows=len(xx),
                onnx_max_error=float(abs(yy - other).max()),
            ),
        )
        results[model] = report
        print(
            model,
            report["words"],
            report["phrases"],
            report["actor_correct"],
            report["verb_correct"],
            flush=True,
        )
        with (OUT / (model + "-calls.csv")).open(
            "w", encoding="utf8", newline=""
        ) as fp:
            w = csv.DictWriter(fp, fieldnames=list(rows[0]), lineterminator="\n")
            w.writeheader()
            w.writerows(rows)
    (OUT / "mms.json").write_text(
        json.dumps(results, indent=1, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    run()
