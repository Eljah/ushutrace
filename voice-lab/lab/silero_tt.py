"""Recreate the training-only synthetic Tatar utterances with Silero Team's
MIT-licensed v5_cis_base models. No speaker samples are used or required.
See https://github.com/snakers4/silero-models/tree/e382298387332f2bf461fe6eadfde99104611b0c
and LICENSE_CIS. Use lab/requirements.txt and curl. Each phrase is synthesized
whole, including the two-word commands. Speaking rate is set by the TTS.
"""

import argparse
import hashlib
import json
import random
import subprocess
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from scipy.signal import resample_poly

URL = "https://models.silero.ai/models/tts/ru/"
WEIGHTS = {
    "v5_cis_base_nostress": "0405777e332906f0644e08a680f7cfdc2137ea864090079c1fdd30a43c1b8761",
    "v5_cis_base": "ba41b18f6a707ad93605a162998865e7c087153d2e010a26dd02229dab0e672a",
}
SPEAKERS = ("tat_albina", "tat_marat")
# Explicit stress is a synthesis choice, not a dictionary of verified pronunciation.
STRESS = {
    word.replace("+", ""): word
    for word in [
        "ләйс+ән",
        "бул+ат",
        "+аня",
        "ег+ор",
        "илд+ар",
        "зил+ә",
        "гл+еб",
        "а+ида",
        "гөлн+аз",
        "сулл+ар",
        "уңн+ар",
        "барыг+ыз",
        "берг+ә",
        "алг+а",
        "таб+ан",
    ]
}


def engine(name, folder):
    path = folder / (name + ".pt")
    if not path.is_file():
        folder.mkdir(parents=True, exist_ok=True)
        subprocess.run(
            ["curl", "--retry", "3", "-fsSL", URL + path.name, "-o", str(path)],
            check=True,
        )
    if hashlib.sha256(path.read_bytes()).hexdigest() != WEIGHTS[name]:
        raise ValueError(f"Unrecognized model {path}")
    m = torch.package.PackageImporter(str(path)).load_pickle("tts_models", "model")
    m.to(torch.device("cpu"))
    return m


def prompt(phrase, stressed, style):
    words = phrase.lower().split()
    if stressed:
        words = [STRESS[w] for w in words]
    if style == "plain":
        return {"text": " ".join(words) + "."}
    rate = 90 if stressed else 115
    command = ", ".join(words) + "!"
    return {"ssml_text": f'<speak><prosody rate="{rate}%">{command}</prosody></speak>'}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--phrases", type=Path, default=Path("lab/phrases.txt"))
    p.add_argument("--out", type=Path, default=Path("cache/tts/silero"))
    p.add_argument("--models", type=Path, default=Path("cache/tts/models"))
    args = p.parse_args()
    phrases = args.phrases.read_text(encoding="utf-8").splitlines()
    assert len(phrases) == 41 and len(set(phrases)) == 41
    assert {w for line in phrases for w in line.lower().split()} == set(STRESS)
    torch.set_num_threads(1)
    rows = []
    for name in WEIGHTS:
        m = engine(name, args.models)
        stress = name == "v5_cis_base"
        for speaker in SPEAKERS:
            for style in ("plain", "call"):
                variant = f"{name}_{speaker}_{style}"
                dest = args.out / variant
                dest.mkdir(parents=True, exist_ok=True)
                for idx, phrase in enumerate(phrases):
                    seed = 2712026 + len(rows)
                    torch.manual_seed(seed)
                    random.seed(seed)
                    np.random.seed(seed)
                    text = prompt(phrase, stress, style)
                    with torch.inference_mode():
                        wave = m.apply_tts(
                            sample_rate=24000, speaker=speaker, **text
                        ).numpy()
                    audio = resample_poly(wave, 2, 3)
                    peak = float(np.abs(audio).max())
                    if (
                        not np.isfinite(audio).all()
                        or peak < 0.01
                        or not 2400 < len(audio) < 64000
                    ):
                        raise ValueError((variant, phrase, len(audio), peak))
                    pcm = np.round(audio * (0.88 / peak) * 32767).astype("<i2")
                    path = dest / f"{idx:03d}.wav"
                    sf.write(path, pcm, 16000, subtype="PCM_16")
                    rows.append(
                        {
                            "i": idx,
                            "phrase": phrase,
                            "source": name,
                            "voice": speaker,
                            "style": style,
                            "seed": seed,
                            "prompt": text,
                            "file": path.relative_to(args.out).as_posix(),
                            "samples": len(pcm),
                            "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                        }
                    )
                print(variant, len(rows), flush=True)
    assert len({r["sha256"] for r in rows}) == len(rows)
    (args.out / "metadata.json").write_text(
        json.dumps(rows, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )


if __name__ == "__main__":
    main()
