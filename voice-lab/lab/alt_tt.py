"""Generate training-only, two-speaker Tatar speech via ISSAI's Piper ONNXs.

TatarTTS (Orel, Kuzdeuov, Gilmullin, Khakimov, Varol, 2024), ISSAI and
Institute of Applied Semiotics of Tatarstan Academy of Sciences.
https://github.com/IS2AI/TatarTTS  DOI 10.1109/ICAIIC60209.2024.10463261
Model archive from https://huggingface.co/datasets/issai/TatarTTS (MIT per card).
Uses the phoneme utilities bundled with piper-tts==1.3.0, not a reference
recording. Piper VITS synthesizes every phrase in one pass, without splicing.
"""

import argparse
import hashlib
import json
import subprocess
import tempfile
import zipfile
from pathlib import Path

import numpy as np
import onnxruntime as ort
import soundfile as sf
from piper.phoneme_ids import phonemes_to_ids
from piper.phonemize_espeak import EspeakPhonemizer
from scipy.signal import resample_poly

REVISION = "2e6696745dd8c7e61f4393e8a5dbe714c6bf69a0"
URL = f"https://huggingface.co/datasets/issai/TatarTTS/resolve/{REVISION}/finetuned_piper_models.zip"
SIZE = 2043366086
SLICES = {"male": (915720335, 1021567912), "female": (1937522933, SIZE)}
DIGEST = {
    "male": "ca38f6d35e03af9a8ac6143f2ac32c75d2fd6a5ec73520aed5c535e081d4b4b3",
    "female": "c46edf98bfd79d0f6e1317e0c4763aa11bca87e9865693131a625e8d9e76d83e",
    "config": "a5ce8c87a2695bb7877d1d10ae25bed837b31f1fac1f54b4314525f92d376200",
}
# (duration, acoustic noise, duration noise). Length is scaled during synthesis.
PROSODY = {
    "normal": (1.0, 0.55, 0.55),
    "fast": (0.84, 0.52, 0.45),
    "slow": (1.13, 0.63, 0.60),
}


def sha(path):
    with path.open("rb") as fp:
        return hashlib.file_digest(fp, "sha256").hexdigest()


def prepare(root, voice):
    # Use byte ranges to skip the two large .ckpt members of the archive.
    dest = root / voice
    dest.mkdir(parents=True, exist_ok=True)
    model = dest / (voice + ".onnx")
    config = dest / "config.json"
    required = [(model, DIGEST[voice]), (config, DIGEST["config"])]
    if not all(path.exists() and sha(path) == digest for path, digest in required):
        lo, hi = SLICES[voice]
        with tempfile.TemporaryFile(dir=dest) as sparse:
            for start, end in [(lo, hi)] + (
                [] if hi == SIZE else [(SIZE - 40000, SIZE)]
            ):
                data = subprocess.check_output(
                    [
                        "curl",
                        "-fsSL",
                        "--retry",
                        "3",
                        "--range",
                        f"{start}-{end - 1}",
                        "--max-filesize",
                        str(end - start),
                        URL,
                    ]
                )
                if len(data) != end - start:
                    raise ValueError("Server did not return the requested ZIP range")
                sparse.seek(start)
                sparse.write(data)
            with zipfile.ZipFile(sparse) as archive:
                for path, digest in required:
                    data = archive.read("models/" + voice + "/" + path.name)
                    if hashlib.sha256(data).hexdigest() != digest:
                        raise ValueError(f"Unexpected model hash: {path}")
                    path.write_bytes(data)
    return model, json.loads(config.read_text())


def generate(root, dest, texts, voice):
    model, config = prepare(root, voice)
    assert config["espeak"]["voice"] == "tt" and config["audio"]["sample_rate"] == 22050
    orb = ort.SessionOptions()
    orb.intra_op_num_threads = orb.inter_op_num_threads = 1
    ort.set_seed(8990 if voice == "male" else 8991)
    engine = ort.InferenceSession(
        str(model), sess_options=orb, providers=["CPUExecutionProvider"]
    )
    espeak = EspeakPhonemizer()
    phonemes = []
    for text in texts:
        parts = espeak.phonemize("tt", text)
        assert (
            len(parts) == 1
            and parts[0]
            and set(parts[0]) <= set(config["phoneme_id_map"])
        ), text
        phonemes.append(parts[0])
    for tag, (length, noise, noise_w) in PROSODY.items():
        folder = dest / (voice + "_" + tag)
        folder.mkdir(parents=True, exist_ok=True)
        manifest = []
        for i, (text, ph) in enumerate(zip(texts, phonemes)):
            ids = phonemes_to_ids(ph, config["phoneme_id_map"])
            feed = {
                "input": np.array([ids], np.int64),
                "input_lengths": np.array([len(ids)], np.int64),
                "scales": np.array([noise, length, noise_w], np.float32),
            }
            a = engine.run(None, feed)[0].reshape(-1)
            a = resample_poly(a, 320, 441)
            peak = float(np.abs(a).max())
            assert (
                peak > 0.003
                and np.isfinite(a).all()
                and 0.12 * 16000 < len(a) < 4 * 16000
            ), (text, peak, len(a))
            file = folder / f"{i:03d}.wav"
            sf.write(file, a * (0.92 / peak), 16000, subtype="PCM_16")
            manifest.append(
                dict(
                    index=i,
                    text=text,
                    ipa="".join(ph),
                    samples=len(a),
                    sha256=sha(file),
                )
            )
        (folder / "manifest.json").write_text(
            json.dumps(manifest, ensure_ascii=False, indent=1) + "\n", encoding="utf8"
        )
        print(folder, len(manifest), "WAV", flush=True)


def main():
    arg = argparse.ArgumentParser()
    arg.add_argument("--phrases", type=Path, default=Path("lab/phrases.txt"))
    arg.add_argument("--out", type=Path, default=Path("cache/tts/alt"))
    arg.add_argument("--models", type=Path, default=Path("cache/tts/issai-models"))
    arg.add_argument("--voice", choices=list(SLICES))
    opt = arg.parse_args()
    texts = opt.phrases.read_text(encoding="utf8").splitlines()
    assert texts and all(t.strip() for t in texts)
    for voice in [opt.voice] if opt.voice else SLICES:
        generate(opt.models, opt.out, texts, voice)


if __name__ == "__main__":
    main()
