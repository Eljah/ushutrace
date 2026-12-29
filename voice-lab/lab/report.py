import json
from pathlib import Path

for source in ["commands", "river", "center", "guard", "names", "retain"]:
    for width in (128, 192, 256):
        p = Path(f"out/{source}-{width}.json")
        if not p.is_file():
            continue
        d = json.loads(p.read_text())
        print(
            p,
            d["best_epoch"],
            round(d["history"][d["best_epoch"] - 1][3], 4),
            round(d["accuracy"], 4),
            round(d["balanced_accuracy"], 4),
            sum(r[i] for i, r in enumerate(d["confusion"])),
        )
        print(
            " ".join(
                f"{k}={r[i]}/{sum(r)}"
                for i, (k, r) in enumerate(zip(d["labels"], d["confusion"]))
                if source != "commands" or k in ["forward", "left", "right"]
            )
        )
        p = Path(f"out/{source}-{width}-external.json")
        if p.is_file():
            ex = json.loads(p.read_text())
            print(
                " ".join(
                    f"{t} -> {a['clips_with_hit']}, {a['correct_target']}/{ex['target_words']}"
                    for t, a in ex["thresholds"].items()
                )
            )
