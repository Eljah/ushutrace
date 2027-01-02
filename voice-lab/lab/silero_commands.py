"""Supplement the two Piper voices and eSpeak with Silero CIS (see LICENSE_CIS).
Training uses only Base models and excludes tat_albina. Ext is for evaluation only.
"""
import argparse
import random
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from scipy.signal import resample_poly

import silero_tt as tt


def synthesize(folder, voices, renderer, stress, styles):
    calls = Path("lab/commands20.txt").read_text(encoding="utf-8").splitlines()
    assert len(calls) == len(set(calls)) == 42
    for actor, speaker in enumerate(voices):
        for style in styles:
            dest = folder / (speaker + "_" + style)
            dest.mkdir(parents=True, exist_ok=True)
            for index, phrase in enumerate(calls):
                seed = 20331 + index + 50 * actor + (1000 if stress else 0) + (2000 if style == "call" else 0)
                random.seed(seed)
                np.random.seed(seed)
                torch.manual_seed(seed)
                with torch.inference_mode():
                    samples = renderer.apply_tts(speaker=speaker, sample_rate=24000,
                                                  **tt.prompt(phrase, stress, style)).numpy()
                a = resample_poly(samples, 2, 3)
                peak = abs(a).max()
                assert peak > 0.001 and np.isfinite(a).all() and 1600 < len(a) < 80000
                sf.write(dest / f"{index:03d}.wav", a * (.92 / peak), 16000, subtype="PCM_16")
            print(dest, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--eval-ext", action="store_true")
    group.add_argument("--augment", action="store_true")
    args = parser.parse_args()
    torch.set_num_threads(1)
    tt.STRESS.update({"руль": "р+уль", "тарак": "тар+ак", "артка": "артк+а"})
    if args.augment:
        # Additional timbres reading the same Tatar prompts. These are synthetic
        # accent augmentations, not reference pronunciations by Tatar speakers.
        name = "v5_cis_base"
        synthesize(args.root / "train" / name, ["bak_aigul", "bak_alfia", "bak_miyau", "bak_ramilia"],
                   tt.engine(name, args.root), True, ["plain"])
    elif args.eval_ext:
        # Same pinned model as extra_voices.py, isolated from both training and dev.
        tt.WEIGHTS["v5_cis_ext"] = "e8185323fc5a341c229f8a8c9928512f665bf2736021bc600512499d0506eed2"
        model = tt.engine("v5_cis_ext", args.root)
        speakers = sorted(s for s in model.speakers if s.startswith("tat_"))
        assert len(speakers) == 19 and not set(speakers).intersection(tt.SPEAKERS)
        synthesize(args.root / "eval", speakers, model, True, ["plain"])
    else:
        for name in tt.WEIGHTS:
            model = tt.engine(name, args.root)
            for split, voice in [("train", "tat_marat"), ("dev", "tat_albina")]:
                synthesize(args.root / split / name, [voice], model,
                           name == "v5_cis_base", ["plain", "call"])
