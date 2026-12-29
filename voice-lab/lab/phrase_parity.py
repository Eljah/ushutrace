"""Compare one Java CLI pass with the NumPy replay of both held-out cohorts.

Run after lab/phrase_scores.py and Maven compile, from the voice-lab directory.
No transcript, duration or correct class is sent to the Java decoder.
"""

import subprocess
from pathlib import Path

import numpy as np
from scipy.special import log_softmax

MODELS = Path("out/synthetic")
TABLE = Path("lab/phrases.txt")
CALLS = TABLE.read_text(encoding="utf-8").lower().splitlines()[15:]


def reference(engine):
    with np.load(f"cache/phrase_{engine}.npz") as data:
        use = data["truth"] >= 0
        paths = ["cache/tts/" + p for p in data["files"][use]]
        total = np.zeros((len(paths), len(CALLS)))
        for model in ("mixed", "balanced", "whole"):
            labels = (
                (MODELS / f"{model}-128.labels")
                .read_text(encoding="utf-8")
                .splitlines()
            )
            z = log_softmax(data[model][use].astype(np.float64), axis=-1)
            if model == "whole":
                total += z[:, [labels.index(c) for c in CALLS]]
            else:
                actors, actions = zip(*(c.split() for c in CALLS))
                total += 0.5 * z[:, 0, [labels.index(a) for a in actors]]
                total += 0.5 * z[:, 1, [labels.index(a) for a in actions]]
    return paths, total


def run():
    mms, extra = reference("mms"), reference("extra")
    paths = mms[0] + extra[0]
    expected = np.vstack((mms[1], extra[1]))
    assert len(paths) == len(set(paths)) == 728
    rows = subprocess.check_output(
        [
            "java",
            "-cp",
            "java/target/classes",
            "ru.eljah.ushu.voice.PhraseTable",
            str(MODELS),
            str(TABLE),
            "fused",
            "26",
            "0",
            "--max-cost=3",
            *paths,
        ],
        encoding="utf-8",
    ).splitlines()
    rows = [line.split("\t") for line in rows]
    assert [line[0] for line in rows] == paths
    actual = np.asarray([line[5:] for line in rows], dtype=float)
    assert actual.shape == expected.shape == (728, 26)
    assert np.isfinite(actual).all() and np.isfinite(expected).all()
    for row, values in zip(rows, actual):
        winner, runner = np.argsort(-values, kind="stable")[:2]
        decision = CALLS[winner] if -values[winner] <= 3 else "_reject"
        assert row[1:4] == [decision, CALLS[winner], CALLS[runner]], row[0]
        assert float(row[4]) == values[winner] - values[runner], row[0]
    print("max absolute logit difference:", np.max(np.abs(actual - expected)))
    for n, indices in (
        (6, np.arange(18, 24)),
        (26, np.arange(26)),
        (24, np.arange(24)),
        (18, np.r_[0:12, 18:24]),
    ):
        # Keep all clips even when the correct name isn't in the smaller table.
        java = np.argsort(-actual[:, indices], axis=1, kind="stable")
        python = np.argsort(-expected[:, indices], axis=1, kind="stable")
        top = java[:, 0] == python[:, 0]
        second = java[:, 1] == python[:, 1]
        gate = (np.max(actual[:, indices], axis=1) >= -3) == (
            np.max(expected[:, indices], axis=1) >= -3
        )
        print(
            f"{n} calls: top-1 {top.sum()}/{len(top)}, runner-up {second.sum()}/{len(second)}, "
            f"cost gate {gate.sum()}/{len(gate)}"
        )
        assert top.all(), [p for p, ok in zip(paths, top) if not ok]
        assert second.all() and gate.all()
    np.testing.assert_allclose(actual, expected, atol=1e-3, rtol=0)


if __name__ == "__main__":
    run()
