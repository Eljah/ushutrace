"""Small reproducibility checks without GPU or training data. Run after phrase_matrix.py."""

import csv
from itertools import combinations

import numpy as np
from phrase_matrix import CREWS, OUT, SETS, calibrated, load, pair_stats, ranking


def rows(name):
    with (OUT / (name + ".csv")).open() as f:
        return list(csv.DictReader(f))


def main():
    # Both groups can fall to the same side of zero despite perfect ordering.
    sample = np.array([[[1.0, 2.0], [1.0, 4.0]], [[1.0, 3.0], [1.0, 5.0]]])
    _, _, l, r, auc, _, _ = pair_stats(sample)
    assert l[0] == 0 and r[0] == 2 and auc[0] == 1
    assert calibrated(sample, sample) == 4
    assert pair_stats(np.zeros_like(sample))[4][0] == 0.5
    assert len(set(map(tuple, CREWS))) == 84
    assert all(len(set(c)) == 18 and set(SETS[6]).issubset(c) for c in CREWS)
    assert len(rows("pairs")) == len(list(combinations(range(26), 2))) * 2 * 4
    for row in rows("rejection"):
        assert sum(int(row[k]) for k in ("correct", "wrong", "rejected")) == int(
            row["clips"]
        )
    for row in rows("summary"):
        assert sum(
            int(row[k]) for k in ("correct", "address_only", "action_only", "both")
        ) == int(row["clips"])
        assert int(row["correct"]) <= int(row["top2"]) <= int(row["clips"])
    for e in ("mms", "extra"):
        y, z, _ = load(e)
        for n, cols in SETS.items():
            assert (ranking(z["fused"], cols)[2] > 0).all()
            mask = np.isin(y, cols)
            win = ranking(z["fused"][mask], cols)[0]
            table = rows(f"{e}-{n}")
            assert len(table) == n
            for row, i in zip(table, cols):
                actual = [int(k) for k in list(row.values())[1:]]
                expected = np.bincount(win[y[mask] == i], minlength=26)[cols].tolist()
                assert actual == expected
    print("Phrase table and report invariants OK")


if __name__ == "__main__":
    main()
