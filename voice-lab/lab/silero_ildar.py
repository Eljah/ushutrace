"""Synthesize Russian Ильдар (isolated) and Tatar Илдар (name + two commands).

Run from voice-lab using the same requirements and MIT Silero CIS weights
as lab/silero_tt.py. See lab/LICENSE_CIS and SYNTHETIC.md. Only tat_marat
can produce the commands. Each ru_* voice stays in one partition across
styles and both checkpoints. Russian stress is explicit in both models.
"""

import argparse
import hashlib
import json
import random
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from scipy.signal import resample_poly
from silero_tt import STRESS, WEIGHTS, engine

# Neither language of the validation speaker tat_albina is used. Exclude
# ru_marat and the similar ru_alfia2 ID to avoid paired speaker identities.
RUSSIAN = {
    "train": [
        "aigul",
        "alexandr",
        "alfia",
        "bogdan",
        "eduard",
        "gamat",
        "karina",
        "kejilgan",
        "kermen",
        "miyau",
        "nurgul",
        "onaoy",
        "ramilia",
        "safarhuja",
        "saida",
        "vika",
        "zhadyra",
        "zinaida",
    ],
    "dev": ["igor", "oksana", "sibday", "zara"],
    "test": ["dmitriy", "ekaterina", "roman", "zhazira"],
}
TT = ("Илдар", "Илдар алга", "Илдар табан")
RU = "Ильдар"


def prosody(rate, text):
    return {"ssml_text": f'<speak><prosody rate="{rate}%">{text}</prosody></speak>'}


def cases(stress):
    for split, speakers in RUSSIAN.items():
        for speaker in speakers:
            who = "ru_" + speaker
            yield split, who, RU, "plain", {"text": "ильд+ар."}
            yield split, who, RU, "call", prosody(91 if stress else 112, "ильд+ар!")

    for phrase in TT:
        words = phrase.lower().split()
        if stress:
            words = [STRESS[w] for w in words]
        # The original Tatar corpus already uses a normal-speed statement
        # and a comma-separated call at 90% (stress) or 115% (nostress).
        for rate in (75, 96, 111, 128):
            text = (" ".join(words) if rate != 96 else ", ".join(words)) + "!"
            yield "train", "tat_marat", phrase, f"r{rate}", prosody(rate, text)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("cache/ildar_ru"))
    parser.add_argument("--models", type=Path, default=Path("cache/tts/models"))
    parser.add_argument(
        "--previous", type=Path, default=Path("cache/tts/silero/metadata.json")
    )
    args = parser.parse_args()
    prior = (
        json.loads(args.previous.read_text(encoding="utf-8"))
        if args.previous.exists()
        else []
    )
    hashes = {row["sha256"] for row in prior}
    speakers = {}
    rows = []
    torch.set_num_threads(1)
    for name in sorted(WEIGHTS):
        m = engine(name, args.models)
        stress = name == "v5_cis_base"
        for split, speaker, text, style, prompt in cases(stress):
            assert speaker in m.speakers
            assert speakers.setdefault(speaker, split) == split
            lang = speaker.split("_", 1)[0]
            if lang == "ru":
                assert text == RU
                assert "ильдар" in next(iter(prompt.values())).replace("+", "")
                index = 0
            else:
                assert lang == "tat" and speaker == "tat_marat" and split == "train"
                lang = "tt"
                index = TT.index(text)
            seed = 29122026 + len(rows)
            torch.manual_seed(seed)
            random.seed(seed)
            np.random.seed(seed)
            with torch.inference_mode():
                raw = m.apply_tts(sample_rate=24000, speaker=speaker, **prompt).numpy()
            samples = resample_poly(raw, 2, 3)
            peak = float(np.max(np.abs(samples)))
            if (
                not np.isfinite(samples).all()
                or peak < 0.01
                or not 2400 < len(samples) < 48000
            ):
                raise ValueError((speaker, text, peak, len(samples)))
            pcm = np.round(samples * (0.88 / peak) * 32767).astype("<i2")
            key = "base" if stress else "nostress"
            path = args.out / split / f"{speaker}_{key}_{style}_{index}.wav"
            path.parent.mkdir(exist_ok=True, parents=True)
            sf.write(path, pcm, 16000, subtype="PCM_16")
            digest = hashlib.sha256(path.read_bytes()).hexdigest()
            if digest in hashes:
                raise ValueError(f"Duplicated sample {path}")
            hashes.add(digest)
            rows.append(
                {
                    "file": path.relative_to(args.out).as_posix(),
                    "lang": lang,
                    "text": text,
                    "speaker": speaker,
                    "split": split,
                    "source": name,
                    "style": style,
                    "prompt": prompt,
                    "seed": seed,
                    "samples": len(samples),
                    "sha256": digest,
                }
            )
        print(name, len(rows), flush=True)
    assert len(rows) == 128 and len(speakers) == 27
    (args.out / "manifest.json").write_text(
        json.dumps(rows, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )


if __name__ == "__main__":
    main()
