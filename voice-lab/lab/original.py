"""Count text entries in the original distribution, without writing personal data."""

import collections
import json
import re
import tarfile
from pathlib import Path

w = [
    "алга",
    "табан",
    "суллар",
    "уңлар",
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
c = collections.Counter()
dirs = collections.Counter()
matches = collections.Counter()
with tarfile.open("data/original.tgz", "r|gz", bufsize=1048576) as t:
    for f in t:
        if not f.isfile():
            continue
        p = Path(f.name)
        dirs[(p.parts[1], p.suffix)] += 1
        if p.suffix != ".txt":
            continue
        s = t.extractfile(f).read().decode("utf-8-sig")
        a = re.findall("[а-яёңҗһөәү]+", s.lower())
        c.update(a)
        for x, y in zip(a, a[1:]):
            if x in w[2:-4] and y in w[:2]:
                matches[x + " " + y] += 1
res = {
    "files": {"/".join(k): v for k, v in dirs.items()},
    "words": {k: c[k] for k in w},
    "phrases": dict(matches),
}
print(res)
Path("out/original.json").write_text(json.dumps(res, ensure_ascii=False, indent=1))
