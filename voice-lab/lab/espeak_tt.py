"""Generate synthetic training speech with eSpeak NG 1.52.0, never test data.

Run python lab/espeak_tt.py from voice-lab. The initial run unpacks pinned Debian
amd64 packages locally with curl and dpkg-deb. Requires libasound2, libpulse0.
Use --offline with packages already present in cache/espeak-debs.
https://github.com/espeak-ng/espeak-ng (GPL-3.0-or-later, see Debian copyright).
No eSpeak NG programs, dictionaries or voices are redistributed in this repository.
"""

import argparse
import hashlib
import io
import json
import os
import subprocess
from pathlib import Path
from xml.sax.saxutils import escape

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

BASE = "https://deb.debian.org/debian/pool/main/"
PACKAGES = {
    "e/espeak-ng/espeak-ng-data_1.52.0+dfsg-5_amd64.deb": "7c239b30e419897313b5b8c98123cf3ec871cfedbf43bbb956b985a492e37f19",
    "e/espeak-ng/espeak-ng_1.52.0+dfsg-5_amd64.deb": "b64da7b5e21b3540a5cfe5a2fd5c650f6f366ffccb9b810eb337ea4677435d31",
    "e/espeak-ng/libespeak-ng1_1.52.0+dfsg-5_amd64.deb": "845886095f5be3ba7680c8e15de068f76d67600275cbd7b6f6c7d00e53c05b34",
    "p/pcaudiolib/libpcaudio0_1.3-1_amd64.deb": "db95c30434707a60774ed9ad0193ba680e061ae7d99f354a1a93f147317a4ea5",
    "s/sonic/libsonic0_0.2.0-13+b1_amd64.deb": "07a1d67546465f07638be05f0931d79e0d6bb1a7831e1f67ac6611d1ba297009",
}
# Four timbre/rate/pitch settings of one formant synthesizer, not independent speakers.
VARIANTS = (("m2", 148, 41), ("m3", 191, 54), ("f2", 165, 50), ("f3", 202, 58))
RU_NAMES = {"аня", "егор", "глеб", "аида"}


def install(folder, offline):
    folder.mkdir(exist_ok=True, parents=True)
    root = folder.resolve() / "sysroot"
    for pkg, expected in PACKAGES.items():
        path = folder / Path(pkg).name
        if not path.exists() and not offline:
            tmp = path.with_suffix(".part")
            subprocess.run(
                ["curl", "-fsSL", "--retry", "3", BASE + pkg, "-o", str(tmp)],
                check=True,
            )
            if hashlib.sha256(tmp.read_bytes()).hexdigest() != expected:
                raise ValueError(f"Wrong SHA-256 for {tmp}")
            tmp.replace(path)
        if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
            raise ValueError(f"Wrong SHA-256 for {path}")
        subprocess.run(["dpkg-deb", "-x", str(path), str(root)], check=True)
    libs = str(root / "usr/lib/x86_64-linux-gnu")
    return [str(root / "usr/bin/espeak-ng"), "--path=" + libs], dict(
        os.environ, LD_LIBRARY_PATH=libs
    )


def speech(phrase):
    # Native tt otherwise stresses the last syllable of Аня and renders Аида as Айда.
    head, space, rest = phrase.partition(" ")
    if head.lower() in RU_NAMES:
        return f'<speak><voice xml:lang="ru">{escape(head)}</voice>{space}{escape(rest)}</speak>'
    return escape(phrase)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--phrases", type=Path, default=Path("lab/phrases.txt"))
    parser.add_argument("--out", type=Path, default=Path("cache/tts/espeak"))
    parser.add_argument("--debs", type=Path, default=Path("cache/espeak-debs"))
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    engine, env = install(args.debs, args.offline)
    phrases = args.phrases.read_text(encoding="utf-8").splitlines()
    if any(not line.strip() for line in phrases):
        raise ValueError("Empty phrase")
    rows = []
    for variant, rate, pitch in VARIANTS:
        folder = args.out / variant
        folder.mkdir(parents=True, exist_ok=True)
        opts = engine + [
            "-D",
            "-v",
            "tt+" + variant,
            "-m",
            "-z",
            "-s",
            str(rate),
            "-p",
            str(pitch),
        ]
        for i, phrase in enumerate(phrases):
            source = speech(phrase)
            raw = subprocess.check_output(opts + ["--stdout", source], env=env)
            audio, sr = sf.read(io.BytesIO(raw), dtype="float32")
            assert sr == 22050 and audio.ndim == 1
            samples = resample_poly(audio, 320, 441)
            assert np.isfinite(samples).all() and np.max(np.abs(samples)) > 0.01
            samples *= 0.92 / np.max(np.abs(samples))
            target = folder / f"{i:03d}.wav"
            sf.write(target, samples, 16000, subtype="PCM_16")
            ipa = subprocess.check_output(
                opts + ["-q", "--ipa", source], env=env
            ).decode("utf-8")
            rows.append(
                {
                    "file": target.relative_to(args.out).as_posix(),
                    "text": phrase,
                    "ipa": " ".join(ipa.split()),
                    "speed": rate,
                    "pitch": pitch,
                    "samples": len(samples),
                    "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
                }
            )
        print(variant, len(phrases), "WAVs", flush=True)
    (args.out / "synthesis.json").write_text(
        json.dumps(rows, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
    )


if __name__ == "__main__":
    main()
