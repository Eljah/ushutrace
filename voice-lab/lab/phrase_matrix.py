"""Closed vocabulary replay, confusion and pairwise discrimination for ÜšütRace."""

import csv
import itertools as it
from pathlib import Path

import numpy as np
from scipy.special import log_softmax
from scipy.stats import binom

SRC = Path("out/synthetic")
OUT = Path("out/phrases")
PHRASES = Path("lab/phrases.txt").read_text().splitlines()[15:]
LABELS = (SRC / "mixed-128.labels").read_text().splitlines()
assert LABELS == (SRC / "balanced-128.labels").read_text().splitlines()
WHOLE = (SRC / "whole-128.labels").read_text().splitlines()
PH = [p.lower() for p in PHRASES]
A, B = np.array([[LABELS.index(w) for w in p.split()] for p in PH]).T
C = [WHOLE.index(p) for p in PH]
CREWS = [
    np.array([2 * i + j for i in (*crew, 9, 10, 11) for j in range(2)])
    for crew in it.combinations(range(9), 6)
]
SETS = {6: np.arange(18, 24), 18: CREWS[0], 24: np.arange(24), 26: np.arange(26)}


def load(engine):
    src = "negative_phrases" if engine == "xsid" else "phrase_" + engine
    data = np.load("cache/" + src + ".npz")
    y = data["truth"] if engine != "xsid" else np.full(len(data["files"]), -99)
    z = {}
    for k in ("mixed", "balanced"):
        x = log_softmax(data[k].astype(float), axis=2)
        z[k] = x[:, 0, A] + x[:, 1, B]
    z["whole"] = log_softmax(data["whole"].astype(float), axis=1)[:, C]
    z["fused"] = (z["mixed"] + z["balanced"]) / 2 + z["whole"]
    return y, z, data


def ranking(s, cols):
    order = cols[np.argsort(-s[:, cols], kind="stable")]
    win, alt = order[:, 0], order[:, 1]
    i = np.arange(len(s))
    return win, alt, s[i, win] - s[i, alt], s[i, win]


def save(file, fields, rows):
    with (OUT / file).open("w", newline="", encoding="utf-8") as f:
        table = csv.writer(f, lineterminator="\n")
        table.writerow(fields.split() if isinstance(fields, str) else fields)
        table.writerows(rows)


def cube(y, s, cols):
    ok = np.isin(y, cols)
    ids = y[ok].reshape(-1, len(cols))
    assert np.all(ids == cols)
    return s[ok][:, cols].reshape(len(ids), len(cols), len(cols))


def pair_stats(x):
    """Axis 0 is variant, 1 is truth, 2 is candidate. Ties count as half."""
    i, j = np.triu_indices(x.shape[1], 1)
    a = x[:, i, i] - x[:, i, j]
    b = x[:, j, i] - x[:, j, j]
    # ROC AUC of s_i-s_j for truth i vs j, over all cross-comparisons.
    diff = a[:, None, :] - b[None, :, :]
    auc = ((diff > 0) + 0.5 * (diff == 0)).mean((0, 1))
    paired = ((a > b) + 0.5 * (a == b)).mean(0)
    first = ((a > 0) + 0.5 * (a == 0)).sum(0)
    second = ((b < 0) + 0.5 * (b == 0)).sum(0)
    return i, j, first, second, auc, paired, a.min(0) - b.max(0)


def compare(x, prior):
    """The same voice contributes all phrases in one bootstrap draw."""
    n = x.shape[1]

    def hits(a):
        return (a.argmax(2) == np.arange(n)).mean(1)

    ok = hits(x)
    ids = np.random.default_rng(57).integers(0, len(ok), size=(10000, len(ok)))

    def ci(a):
        return np.quantile(a[ids].mean(1), [0.025, 0.975]).round(6)

    delta = ok - hits(prior)
    return [*ci(ok), round(delta.mean(), 6), *ci(delta)]


def calibrated(test, ref):
    # Midpoint between the two means of s_i-s_j in the reference set.
    means = ref.mean(0)
    off = means - np.diag(means)[:, None]
    mid = (off.T - off) / 2
    d = test[:, :, :, None] - test[:, :, None, :] - mid
    u = np.arange(test.shape[1])
    d[:, :, u, u] = np.inf
    # Maximize the worst signed pair margin. No test labels in selection.
    return (d.min(axis=3).argmax(axis=2) == u).sum()


def calibration_checks(engine, cohorts, cols):
    def profile(x):
        x = x - x.mean(-1, keepdims=True)
        return x / np.maximum(np.linalg.norm(x, axis=-1, keepdims=True), 1e-12)

    def raw(e):
        y, z, _ = cohorts[e]
        return z["fused"][y >= 0].reshape(-1, 26, 26)

    def subset(e):
        return raw(e)[:, cols, :][:, :, cols]

    test = subset(engine)
    other = "mms" if engine == "extra" else "extra"
    group = 3 if engine == "mms" else 1
    ids = cohorts[engine][2]["files"].reshape(-1, 41)[:, 0]
    keys = [Path(p).parent.name.split("_take")[0] for p in ids]
    assert len(set(keys)) == len(keys) // group
    # For MMS hold out all 3 seeds of the same rate. Still a single speaker.
    cv = 0
    for key in sorted(set(keys)):
        mask = np.array(keys) == key
        assert mask.sum() == group
        cv += calibrated(test[mask], test[~mask])
    dev = profile(raw("dev")).mean(0)
    dev /= np.linalg.norm(dev, axis=1, keepdims=True)
    cos = profile(raw(engine)[:, cols, :]) @ dev[cols].T
    correct = np.arange(len(cols))
    return [
        engine,
        len(cols),
        len(test) * len(cols),
        (test.argmax(2) == correct).sum(),
        calibrated(test, subset("dev")),
        calibrated(test, subset(other)),
        cv,
        (cos.argmax(2) == correct).sum(),
    ]


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    cohorts = {k: load(k) for k in ("extra", "mms", "dev", "xsid", "real")}
    summary, calibration, crews, checks, pairs = [], [], [], [], []
    for e in ("extra", "mms"):
        y, z, _ = cohorts[e]
        for n, cols in SETS.items():
            calibration.append(calibration_checks(e, cohorts, cols))
            pos = np.isin(y, cols)
            truth = y[pos]
            for model, s in z.items():
                x = cube(y, s, cols)
                win, alt, gap, v = ranking(s[pos], cols)
                assert (gap > 0).all()
                addr = win // 2 != truth // 2
                act = win % 2 != truth % 2
                sides = ((win // 2 == 9) & (truth // 2 == 10)) | (
                    (win // 2 == 10) & (truth // 2 == 9)
                )
                i, j, l, r, auc, paired, separation = pair_stats(x)
                ci = compare(x, cube(y, z["mixed"], cols)) if e == "extra" else [""] * 5
                summary.append(
                    [
                        e,
                        n,
                        model,
                        len(truth),
                        (win == truth).sum(),
                        ((win == truth) | (alt == truth)).sum(),
                        (addr & ~act).sum(),
                        (act & ~addr).sum(),
                        (addr & act).sum(),
                        sides.sum(),
                        (ranking(s[pos], SETS[24])[0] == truth).sum()
                        if n <= 24
                        else "",
                        (ranking(s[pos], SETS[26])[0] == truth).sum(),
                        len(i),
                        ((l + r) == 2 * len(x)).sum(),
                        (auc == 1).sum(),
                        *ci,
                    ]
                )
                if n == 26:
                    # Within-voice sign test under symmetric label exchange,
                    # omitting ties. Four modes x 325 pairs per Ext table.
                    corrected = [""] * len(i)
                    if e == "extra":
                        signed = (x[:, i, i] - x[:, i, j]) - (x[:, j, i] - x[:, j, j])
                        plus = (signed > 0).sum(0)
                        minus = (signed < 0).sum(0)
                        corrected = np.minimum(
                            1.0,
                            2
                            * len(z)
                            * len(i)
                            * binom.cdf(np.minimum(plus, minus), plus + minus, 0.5),
                        )
                    for k, (a, b) in enumerate(zip(i, j)):
                        pairs.append(
                            [
                                e,
                                model,
                                PHRASES[a],
                                PHRASES[b],
                                len(x),
                                l[k],
                                r[k],
                                round((l[k] + r[k]) / (2 * len(x)), 6),
                                round(auc[k], 6),
                                round(paired[k], 6),
                                round(separation[k], 6),
                                corrected[k],
                            ]
                        )
                if model == "fused":
                    mat = np.zeros((26, 26), dtype=int)
                    np.add.at(mat, (truth, win), 1)
                    assert np.all(mat[cols].sum(1) == len(x))
                    save(
                        f"{e}-{n}.csv",
                        ["spoken", *[PHRASES[i] for i in cols]],
                        [[PHRASES[i], *mat[i, cols]] for i in cols],
                    )
        for k, cols in enumerate(CREWS, 1):
            ids = np.isin(y, cols)
            w, alt, gap, v = ranking(z["fused"][ids], cols)
            hits = w == y[ids]
            crews.append(
                [
                    e,
                    k,
                    " ".join(PHRASES[i].split()[0] for i in cols[:12:2]),
                    len(w),
                    hits.sum(),
                    (hits | (alt == y[ids])).sum(),
                    ((w % 2) != (y[ids] % 2)).sum(),
                    (hits & (v >= -2)).sum(),
                    (~hits & (v >= -2)).sum(),
                ]
            )
    for num in (6, 18):
        for e in ("extra", "mms", "xsid", "real"):
            y, z, d = cohorts[e]
            w, alt, gap, v = ranking(z["fused"], SETS[num])
            masks = {e: y < 0}
            if e in ("extra", "mms"):
                masks = {
                    e + "_calls": np.isin(y, SETS[num]),
                    e + "_singles": y < 0,
                    e + "_absent": (y >= 0) & (y < 18) & ~np.isin(y, SETS[num]),
                }
            if e == "xsid":
                masks["xsid_short"] = d["active"] <= 2
            for name, m in masks.items():
                for cost, g in it.product((np.inf, 4, 3, 2, 1), (0, 1, 2, 3)):
                    sel = m & (v >= -cost) & (gap >= g) & (gap > 0)
                    checks.append(
                        [
                            num,
                            name,
                            cost,
                            g,
                            m.sum(),
                            (sel & (y == w)).sum(),
                            (sel & (y != w)).sum(),
                            (m & ~sel).sum(),
                            (sel & (y % 2 != w % 2)).sum()
                            if name.endswith("_calls")
                            else "",
                        ]
                    )
    save(
        "summary.csv",
        "engine size mode clips correct top2 address_only action_only both opposite_bank correct_mask24_same_audio correct_mask26_same_audio pairs pairs_perfect pairs_auc1 ci_low ci_high delta_vs_mixed delta_ci_low delta_ci_high",
        summary,
    )
    save(
        "pairs.csv",
        "engine mode first second n_each first_correct second_correct accuracy auc matched_order min_first_minus_max_second sign_test_bonferroni",
        pairs,
    )
    save(
        "calibration.csv",
        "engine size clips fused dev_boundary other_engine_boundary same_family_cv dev_cosine",
        calibration,
    )
    save(
        "crews.csv",
        "engine id names clips correct top2 wrong_action cost2_correct cost2_wrong",
        crews,
    )
    save(
        "rejection.csv",
        "size control max_cost min_margin clips correct wrong rejected wrong_action",
        checks,
    )
    assert len(pairs) == 2600 and len(crews) == 168
    for a in summary:
        print(*a[:10])


if __name__ == "__main__":
    main()
