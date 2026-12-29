"""Replay the Golos name selection from HTTP ranges. No raw audio is bundled.
Original audio: Karpov, Denisenko, Minkin (2021), Golos, SberDevices
https://github.com/sberdevices/golos/blob/master/license/ru.pdf
Word times from Jeti Labs' govnejri/golos_mfa_punctuation (Montreal Forced Aligner).
Dependencies: cramjam==2.15.1, thriftpy2==0.7.3, curl.
"""

import concurrent.futures
import hashlib
import io
import json
import struct
import subprocess
from pathlib import Path

import cramjam
import thriftpy2
from thriftpy2.protocol.compact import TCompactProtocol
from thriftpy2.transport import TMemoryBuffer

REVISION = "99ca1c419378f7381ab632c86cdd0964f7217608"
ROOT = "https://huggingface.co/datasets/govnejri/golos_mfa_punctuation/resolve/"
DIRECTORY = Path("cache/golos")
HEADER = thriftpy2.load_fp(
    io.StringIO("struct Header {1: i32 type, 2: i32 uncompressed, 3: i32 compressed}"),
    module_name="golos_thrift",
).Header


def extract(entry):
    shard = entry["shard"]
    file = DIRECTORY / f"{shard}-{entry['group']}-{entry['row']}.opus"
    if file.exists() and hashlib.sha256(file.read_bytes()).hexdigest() == entry["sha"]:
        return file
    url = f"{ROOT}{REVISION}/data/train-{shard:05d}-of-00034.parquet"
    size = entry["hi"] - entry["lo"]
    data = subprocess.check_output(
        [
            "curl",
            "--retry",
            "3",
            "--max-time",
            "100",
            "--max-filesize",
            str(size),
            "-fsSL",
            "--range",
            f"{entry['lo']}-{entry['hi'] - 1}",
            url,
        ]
    )
    if len(data) != size:
        raise OSError(f"Expected range of {size} bytes for {file}")
    buf = TMemoryBuffer(data)
    header = HEADER()
    header.read(TCompactProtocol(buf))
    if header.type not in [0, 2]:
        raise ValueError("Unexpected Parquet page type")
    values = bytes(cramjam.snappy.decompress_raw(buf.getvalue()))
    if len(values) != header.uncompressed:
        raise ValueError("Invalid page")
    if header.type == 0:
        values = values[4 + struct.unpack_from("<I", values)[0] :]
    pos = 0
    for _ in range(entry["item"] + 1):
        length = struct.unpack_from("<I", values, pos)[0]
        pos += 4 + length
    audio = values[pos - length : pos]
    if hashlib.sha256(audio).hexdigest() != entry["sha"]:
        raise ValueError(f"Invalid audio at {file}")
    file.write_bytes(audio)
    return file


if __name__ == "__main__":
    DIRECTORY.mkdir(parents=True, exist_ok=True)
    entries = json.loads(Path(__file__).with_suffix(".json").read_text())
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        files = list(pool.map(extract, entries))
    print(len(set(files)), "Golos clips checked")
