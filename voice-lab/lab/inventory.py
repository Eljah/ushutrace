import collections
import re
from pathlib import Path

import pyarrow.parquet as pq

w = [
    "алга",
    "табан",
    "суллар",
    "уңнар",
    "бергә",
    "барыгыз",
    "ләйсән",
    "лейсан",
    "булат",
    "аня",
    "егор",
    "илдар",
    "ильдар",
    "зилә",
    "зиля",
    "глеб",
    "аида",
    "гөлназ",
    "гульназ",
    "сулга",
    "уңга",
    "сул",
    "уң",
]


def words(s):
    return re.findall("[а-яёңҗһөәү]+", s.lower())


def count():
    c = collections.defaultdict(list)
    for p in sorted(Path("data").glob("*/*.parquet")):
        t = pq.read_table(
            p, columns=["text", "speaker_id", "duration", "file_id"]
        ).to_pylist()
        print(
            p,
            len(t),
            len(set(r["speaker_id"] for r in t)),
            sum(r["duration"] for r in t) / 3600,
        )
        for r in t:
            a = words(r["text"])
            for i, x in enumerate(a):
                if x in w:
                    c[x].append(
                        (str(p), r["speaker_id"], len(a), i, r["duration"], r["text"])
                    )
                if i and x in ["алга", "табан"] and a[i - 1] in w[2:-4]:
                    print("CORPUS MATCH", a[i - 1], x)
    for x in w:
        print(
            x,
            len(c[x]),
            len(set(r[1] for r in c[x])),
            sum(r[2] <= 3 for r in c[x]),
            sum(r[2] == 1 for r in c[x]),
            sum(r[3] == 0 or r[3] == r[2] - 1 for r in c[x]),
        )


if __name__ == "__main__":
    count()
