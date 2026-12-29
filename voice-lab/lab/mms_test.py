"""Independent test only. VITS checkpoint facebook/mms-tts-tat, CC BY-NC 4.0.
Uses its original vocabulary with Tatar encoding aliases. No training reads these files.
"""

import hashlib
import json
import subprocess
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from synth_data import LINES, ROOT
from transformers import VitsModel

REV = "a7c206ee678ccf7181026c5bb000c4ddc6c754c6"
MODEL = "28a182d13c575be0c1b3612c682350e53e6a30388ac3e3332a71ac7c091b6e20"
SPEEDS = [0.85, 1.0, 1.15]
# facebookresearch/fairseq issue 5331 and Kiraminev/mms-tts-tat-onnx.
# In this vocabulary Cyrillic њ represents Tatar ң and Greek μ represents ө.
MAP = str.maketrans("өңҗһ", "μњђћ")


def run():
    frozen = Path("out/synthetic/mixed-128.bin")
    assert frozen.is_file(), "Train and freeze before generating the independent test"
    info = dict(
        recognizer_sha256=hashlib.sha256(frozen.read_bytes()).hexdigest(),
        generator=REV,
        clips=[],
    )
    folder = Path("teacher/mms")
    folder.mkdir(parents=True, exist_ok=True)
    for file in ["config.json", "vocab.json", "model.safetensors"]:
        if not (folder / file).exists():
            subprocess.run(
                [
                    "curl",
                    "-fsSL",
                    "--retry",
                    "3",
                    f"https://huggingface.co/facebook/mms-tts-tat/resolve/{REV}/{file}",
                    "-o",
                    str(folder / file),
                ],
                check=True,
            )
    assert (
        hashlib.sha256((folder / "model.safetensors").read_bytes()).hexdigest() == MODEL
    )
    vocab = json.loads((folder / "vocab.json").read_text())
    assert vocab["|"] == 0 and vocab["њ"] == 21 and vocab["μ"] == 25
    model = VitsModel.from_pretrained(
        folder, local_files_only=True, use_safetensors=True
    ).eval()
    assert model.config.sampling_rate == 16000
    torch.set_num_threads(1)
    with torch.inference_mode():
        for k, rate in enumerate(SPEEDS):
            model.speaking_rate = rate
            for j in range(3):
                dest = ROOT / "mms" / f"rate{round(rate * 100)}_take{j}"
                dest.mkdir(parents=True, exist_ok=True)
                for i, phrase in enumerate(LINES):
                    # Fail on unknown symbols rather than silently dropping letters.
                    ids = [0]
                    for symbol in phrase.translate(MAP):
                        ids.extend([vocab[symbol], 0])
                    seed = 27009 + k * 1000 + j * 100 + i
                    torch.manual_seed(seed)
                    a = model(torch.tensor([ids])).waveform[0].numpy()
                    assert (
                        np.isfinite(a).all() and len(a) > 1600 and abs(a).max() > 0.0001
                    )
                    path = dest / f"{i:03d}.wav"
                    sf.write(path, a * (0.92 / abs(a).max()), 16000, subtype="PCM_16")
                    info["clips"].append(
                        dict(
                            file=str(path.relative_to(ROOT)),
                            seed=seed,
                            rate=rate,
                            samples=len(a),
                            sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                        )
                    )
                print(dest, flush=True)
    Path("out/synthetic/mms-manifest.json").write_text(
        json.dumps(info, indent=1) + "\n"
    )


if __name__ == "__main__":
    run()
