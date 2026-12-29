"""Retrieve only the six open source clips, using immutable archive offsets."""

import concurrent.futures
import hashlib
import json
import subprocess
import sys
from pathlib import Path


def fetch(row):
    target = folder / row["file"]
    position, size = row["offset"], row["size"]
    if not target.exists():
        cmd = ["curl", "-fsSL", "--retry", "2", "--max-filesize", str(size)]
        if position:
            cmd += ["--range", f"{position}-{position + size - 1}"]
        b = subprocess.check_output(cmd + [row["url"]])
    else:
        b = target.read_bytes()
    if hashlib.sha256(b).hexdigest() != row["sha256"]:
        raise ValueError(f"Wrong fragment for {target}")
    if not target.exists():
        target.write_bytes(b)
    print(target, len(b), "OK", flush=True)


if __name__ == "__main__":
    folder = Path(sys.argv[1] if len(sys.argv) > 1 else "cache/ru")
    folder.mkdir(exist_ok=True, parents=True)
    manifest = Path(__file__).with_name("ru_names.json")
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        list(pool.map(fetch, json.loads(manifest.read_text(encoding="utf8"))))
