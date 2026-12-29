"""Align the transcript with CTC, then extract genuine unresampled one-second
windows centred on each target. Never join recordings or synthesize speech."""

import hashlib
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from features import mels


def force(seq, probs, vocab, blank=48, unknown=47):
    # Viterbi with blank, stay, next and (only for unequal labels) skip-blank.
    ref = "|".join(seq)
    n = 2 * len(ref) + 1
    ids = np.full(n, blank, dtype=np.int32)
    ids[1::2] = [vocab.get(c, unknown) for c in ref]
    prev = np.full(n, -np.inf)
    prev[0] = 0
    jump = (ids != blank) & (ids != np.roll(ids, 2))
    jump[:2] = False
    back = np.empty((len(probs), n), dtype=np.int8)
    pos = np.arange(n)
    for t, p in enumerate(probs):
        best = np.stack((prev, np.roll(prev, 1), np.roll(prev, 2)))
        best[1, 0] = -np.inf
        best[2, ~jump] = -np.inf
        back[t] = best.argmax(0)
        prev = best[back[t], pos] + p[ids]
    k = n - 1 if prev[-1] >= prev[-2] else n - 2
    if not np.isfinite(prev[k]):
        return None
    path = np.empty(len(probs), dtype=int)
    for t in range(len(probs) - 1, -1, -1):
        path[t] = k
        k -= int(back[t, k])
    return path


def window(audio, mid):
    off = max(0, min(len(audio) - 16000, mid - 8000))
    z = audio[off : off + 16000]
    return np.pad(z, (0, 16000 - len(z)))


def extract(allow_partial=False):
    vocab = json.loads(Path("teacher/vocab.json").read_text())
    meta = json.loads(Path("cache/subset.json").read_text())
    wav = np.load("cache/audio.npz")
    cuts = []
    labels = []
    splits = []
    speakers = []
    seen = set()
    rows = []
    excluded = Counter()
    for j, r in enumerate(meta):
        file = Path(f"cache/scores/{j}.npy")
        v = wav[f"arr_{j}"]
        for word, idx in r["markers"]:
            if word == "_other":
                center = len(v) // 2
            else:
                if allow_partial and not file.exists():
                    continue
                logits = np.load(file)
                path = force(r["seq"], logits, vocab)
                if path is None:
                    excluded["no_path"] += 1
                    continue
                start = sum(len(s) + 1 for s in r["seq"][:idx])
                frames = np.flatnonzero(
                    (path >= start * 2 + 1) & (path < 2 * (start + len(word)))
                )
                center = (frames[0] + frames[-1]) * 160 + 200
            z = window(v, center)
            pcm = np.clip(np.round(z * 32768), -32768, 32767).astype("<i2")
            key = hashlib.sha256(pcm.tobytes()).hexdigest()
            if key in seen:
                excluded["duplicate"] += 1
                continue
            seen.add(key)
            rows.append([j, int(center), word, r["part"], key])
            if r["part"] == "test":
                Path("cache/cuts").mkdir(exist_ok=True)
                sf.write(f"cache/cuts/{len(cuts)}.wav", pcm, 16000, subtype="PCM_16")
            cuts.append(pcm.astype("f") / 32768)
            splits.append(r["part"])
            labels.append(word)
            speakers.append(r["speaker"])
    print(len(cuts), "cuts", dict(excluded))
    part_ids = [
        {s for s, p in zip(speakers, splits) if p == part}
        for part in ["train", "dev", "test"]
    ]
    assert sum(map(len, part_ids)) == len(set(speakers))
    for part in ["train", "dev", "test"]:
        print(
            part,
            splits.count(part),
            len(set(s for p, s in zip(splits, speakers) if p == part)),
            dict(Counter(w for p, w in zip(splits, labels) if p == part)),
        )
    if allow_partial:
        return
    np.savez(
        "cache/river.npz",
        x=torch.cat(
            [mels(np.stack(cuts[i : i + 128])) for i in range(0, len(cuts), 128)]
        ).numpy(),
        split=splits,
        labels=labels,
        speaker=speakers,
    )
    Path("out/offsets.json").write_text(json.dumps(rows, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    extract("--progress" in sys.argv)
