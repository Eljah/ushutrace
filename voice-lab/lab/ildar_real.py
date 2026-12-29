"""Prepare real Ильдар (ru) and Илдар (tt) tokens from published recordings.

Run from voice-lab after the README replay steps and bash lab/replay_names.sh.
The checked-in offsets suffice, no CTC model is loaded here. Never commit audio.

Golos (see lab/golos.py for attribution) contains 35 matching Russian transcripts.
One 30 ms alignment and two unreliable clips were excluded. The MFA intervals in
centiseconds were adjusted by listening. Sorted by source hash, the first six
recordings are held out, then five for validation and the final 21 for training.
Golos lacks speaker IDs. Its splits guarantee disjoint recordings only.

TatSC (revisions and checksums in lab/download.sh) yielded 210 exact matches.
Of 209 distinct single-occurrence clips shorter than 12 s, 153 passed forced CTC
alignment and review. The trained Wav2Vec2 timing model from lab/align.py and
Viterbi routine from lab/cut.py provided initial 20 ms frames. The five letter
peaks had to span 9–31 frame intervals with at least four posteriors above 0.45
and both edge posteriors at least 0.1. We padded peaks by 1000 and 750 samples,
reviewed the audio, adjusted individual boundaries and discarded three clips.
The prior flag marks material already used by the previous split. Both sources
use [start, end) at 16 kHz. pcm is SHA-256 over signed little-endian PCM16.
"""

import hashlib
import io
import json
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import soundfile as sf
from align_ru import audio
from features import split_commands
from select_audio import split, words

import golos


def read_tatar(entries):
    groups = defaultdict(dict)
    for row in entries:
        groups[row["path"]][row["row"]] = row
    for file, rows in sorted(groups.items()):
        start = 0
        fields = ["text", "speaker_id", "audio"]
        chunks = pq.ParquetFile(file).iter_batches(
            batch_size=128, columns=fields, use_threads=False
        )
        for chunk in chunks:
            for index in range(start, start + len(chunk)):
                if index not in rows:
                    continue
                row = rows[index]
                item = chunk.slice(index - start, 1).to_pylist()[0]
                assert words(item["text"]).count("илдар") == 1
                assert hashlib.sha256(item["audio"]).hexdigest() == row["sha"]
                v, rate = sf.read(io.BytesIO(item["audio"]), dtype="float32")
                assert rate == 16000 and v.ndim == 1
                yield row, item["speaker_id"], v
            start += len(chunk)


def prepare():
    root = Path("cache/ildar_real")
    root.mkdir(exist_ok=True, parents=True)
    offsets = json.loads(Path(__file__).with_suffix(".json").read_text(encoding="utf8"))
    manifest = []
    previous = np.load("cache/names.npz")
    speakers = split_commands()
    seen = set()
    for who, part in zip(previous["speaker"], previous["split"], strict=True):
        assert speakers.setdefault(who, part) == part

    def save(row, lang, key, samples):
        assert speakers.setdefault(key, row["split"]) == row["split"]
        start, end = row["start"], row["end"]
        assert 0 <= start < end <= len(samples) and 2400 <= end - start <= 14400
        word = np.clip(np.rint(samples[start:end] * 32768), -32768, 32767).astype("<i2")
        digest = hashlib.sha256(word.tobytes()).hexdigest()
        assert digest == row["pcm"] and digest not in seen
        seen.add(digest)
        file = lang + "-" + row["sha"][:16] + ".wav"
        sf.write(root / file, word, 16000, subtype="PCM_16")
        manifest.append(
            {
                "file": file,
                "lang": lang,
                "text": "Ильдар" if lang == "ru" else "Илдар",
                "speaker": str(key),
                "split": row["split"],
                "source": "Golos" if lang == "ru" else "TatSC",
                "sha256": digest,
                "prior": row.get("prior", False),
            }
        )

    for row, who, samples in read_tatar(offsets["tt"]):
        assert split(who, speakers) == row["split"]
        save(row, "tt", who, samples)

    # No speaker IDs in Golos. These keys group utterances only.
    golos.DIRECTORY = root
    for row in offsets["ru"]:
        assert row["word"] == "ильдар"
        key = "golos-" + row["sha"]
        assert key not in speakers
        samples = audio(golos.extract(row), row["sha"])
        save(row, "ru", key, samples)
    assert len(manifest) == len(offsets["tt"]) + len(offsets["ru"])
    (root / "manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=1), encoding="utf8"
    )
    print(Counter((r["lang"], r["split"], r["prior"]) for r in manifest))


if __name__ == "__main__":
    prepare()
