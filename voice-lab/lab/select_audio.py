import hashlib
import io
import json
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import soundfile as sf
from features import split_commands, split_key
from inventory import words

targets = [
    "алга",
    "табан",
    "бергә",
    "барыгыз",
    "булат",
    "илдар",
    "зилә",
    "ләйсән",
    "аида",
    "уң",
    "сул",
]


def split(s, tt):
    if s in tt:
        return tt[s]
    h = int(split_key(s)[:8], 16) % 100
    return "test" if h < 20 else "dev" if h < 31 else "train"


def select():
    tt = split_commands()
    candidates = defaultdict(list)
    speakers = set()
    for p in sorted(Path("data").glob("*/*.parquet")):
        rows = pq.read_table(
            p, columns=["text", "speaker_id", "file_id", "duration"]
        ).to_pylist()
        for index, row in enumerate(rows):
            sp = row["speaker_id"]
            speakers.add(sp)
            part = split(sp, tt)
            seq = words(row["text"])
            if not (1 <= len(seq) and 0.4 <= row["duration"] < 12):
                continue
            matches = set(targets) & set(seq)
            # Include genuine non-command speech. Only cut it after selecting the speaker split.
            if not matches and int(split_key(row["file_id"])[:7], 16) % 100 == 0:
                if len(seq) < 3:
                    continue
                matches = {"_other"}
            for word in sorted(matches):
                if word != "_other" and seq.count(word) != 1:
                    continue
                k = seq.index(word) if word != "_other" else len(seq) // 2
                candidates[word, part].append(
                    (row["duration"], sp, str(p), index, k, seq, row["file_id"])
                )
    print("number of overlapping IDs", len(speakers & set(tt)))
    take = defaultdict(dict)
    for (word, part), opts in sorted(candidates.items()):
        limit = (
            {"train": 135, "dev": 33, "test": 55}
            if word == "_other"
            else {"train": 54, "dev": 12, "test": 20}
        )[part]
        # prefer speaker diversity and shorter clips, without using model predictions
        counts = Counter()
        lst = []
        for o in sorted(opts):
            counts[o[1]] += 1
            lst.append((counts[o[1]], o))
        chosen = sorted(lst)[:limit]
        print(word, part, len(chosen), len(set(q[1][1] for q in chosen)))
        for _, (dur, sp, p, i, k, seq, fid) in chosen:
            take[p].setdefault(
                i, dict(path=p, speaker=sp, part=part, seq=seq, fid=fid, markers=[])
            )["markers"].append((word, k))
    vec = []
    manifest = []
    seen = set()
    for p, subset in sorted(take.items()):
        start = 0
        for b in pq.ParquetFile(p).iter_batches(batch_size=384, columns=["audio"]):
            for j in range(start, start + len(b)):
                if j not in subset:
                    continue
                audio = b[0][j - start].as_py()
                digest = hashlib.sha256(audio).hexdigest()
                if digest in seen:
                    continue
                seen.add(digest)
                v, sr = sf.read(io.BytesIO(audio), dtype="float32")
                assert sr == 16000 and v.ndim == 1
                manifest.append(dict(subset[j], n=len(v), sha=digest))
                vec.append(v)
            start += len(b)
    Path("cache/subset.json").write_text(json.dumps(manifest, ensure_ascii=False))
    np.savez("cache/audio.npz", *vec)
    print(len(manifest), "clips", sum(len(v) for v in vec) / 16000, "s")


if __name__ == "__main__":
    select()
