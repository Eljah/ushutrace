"""Import the listening ZIP into cache/tts after verifying every expected PCM file."""
import hashlib
import json
import sys
import zipfile
from pathlib import Path


def restore(archive):
    out = Path("out/synthetic")
    labels = Path("lab/phrases.txt").read_text().splitlines()
    expected = json.loads((out / "train-manifest.json").read_text())
    test = json.loads((out / "mms-manifest.json").read_text())["clips"]
    test += json.loads((out / "ext-manifest.json").read_text())
    expected.update({x["file"]: x for x in test})
    if len(expected) != 1886:
        raise ValueError("Incomplete manifests")
    with zipfile.ZipFile(archive) as z:
        data = {}
        for name, info in expected.items():
            path = Path(name)
            title = labels[int(path.stem)]
            key = str(path.with_name(f"{path.stem} {title}.wav").as_posix())
            if z.getinfo(key).file_size > 320000:
                raise ValueError(key)
            wav = z.read(key)
            if hashlib.sha256(wav).hexdigest() != info["sha256"]:
                raise ValueError(key)
            dest = Path("cache/tts") / path
            if dest.exists() and dest.read_bytes() != wav:
                raise FileExistsError(dest)
            data[dest] = wav
        for dest, wav in data.items():
            if not dest.exists():
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(wav)
        print(len(data), "verified WAVs")


if __name__ == "__main__":
    restore(sys.argv[1])
