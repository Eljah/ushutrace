"""Combine the original Tatar split with real Russian name windows.
Golos has no speaker IDs. Its grouping keys identify utterances, never speakers.
The complete Russian evaluation set comes from separate corpora.
"""

import hashlib
import json
from collections import Counter
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from align_ru import NAMES, audio
from features import mels


def sova_path(row):
    return Path("cache/sova") / (row["sha"] + ".wav")


def build():
    base = np.load("cache/center.npz")
    rows = []
    seen = set()

    def add(x, center, word, split, key, corpus):
        # Center equally even at the edge of an utterance. Never borrow audio.
        z = np.zeros(16000, dtype=np.float32)
        i = max(0, center - 8000)
        j = min(len(x), center + 8000)
        assert 0 <= center < len(x)
        z[i - center + 8000 : j - center + 8000] = x[i:j]
        pcm = np.clip(np.round(z * 32768), -32768, 32767).astype("<i2")
        digest = hashlib.sha256(pcm.tobytes()).hexdigest()
        assert digest not in seen
        seen.add(digest)
        if split == "test":
            sf.write(
                f"cache/cuts/{len(base['x']) + len(rows)}.wav",
                pcm,
                16000,
                subtype="PCM_16",
            )
        rows.append((pcm.astype("f") / 32768, word, split, key, corpus))

    for d in json.loads(Path("lab/golos.json").read_text()):
        if not 0.15 <= round(d["end"] - d["start"], 3) <= 0.90:
            continue
        file = Path("cache/golos/{shard}-{group}-{row}.opus".format(**d))
        x = audio(file, d["sha"])
        part = "dev" if int(d["sha"][:8], 16) % 7 == 0 else "train"
        key = "golos-" + d["sha"]
        assert d["word"] in NAMES
        add(x, round(8000 * (d["start"] + d["end"])), d["word"], part, key, "golos")
        if "negative_center" in d:
            add(x, d["negative_center"], "_other", part, key, "golos")
    assert len({r[3] for r in rows}) == 267
    training_hashes = {r[3].split("-")[1] for r in rows}
    test_clips = set()
    for d in json.loads(Path("lab/sova.json").read_text()):
        assert d["sha"] not in training_hashes
        if d["sha"] in test_clips:
            continue
        test_clips.add(d["sha"])
        file = sova_path(d) if d["source"] == "sova" else Path("cache/ru") / d["file"]
        x = audio(file, d["sha"])
        for word, center in d["windows"]:
            add(x, center, word, "test", d["source"] + "-" + d["sha"], d["source"])
    assert len(test_clips) == 49
    feats = torch.cat(
        [
            mels(np.stack([v[0] for v in rows[i : i + 128]]))
            for i in range(0, len(rows), 128)
        ]
    ).numpy()
    feats[:, :12] = 0
    feats[:, 37:] = 0
    columns = {
        k: np.concatenate([base[k], [v[i + 1] for v in rows]])
        for i, k in enumerate(("labels", "split", "speaker"))
    }
    np.savez(
        "cache/names.npz",
        x=np.concatenate([base["x"], feats]),
        corpus=["tt"] * len(base["x"]) + [r[-1] for r in rows],
        **columns,
    )
    print(Counter((corpus, part, w) for _, w, part, _, corpus in rows))


if __name__ == "__main__":
    build()
