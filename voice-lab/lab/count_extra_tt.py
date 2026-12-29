"""Count exact word forms in extra Tatar transcription tables; no audio training.
Run with pyarrow, requests. Source audio and transcript rows are never published.
"""

import csv
import io
import json
import re
import tempfile
from collections import Counter

import pyarrow.parquet as pq
import requests

ROOT = "https://huggingface.co/datasets/"
CV = "kamachkin/CVtatar/resolve/20f7e79ed29985a781a8a982e4a39597789b9fca/"
TT = "kamachkin/TatarTTS/resolve/f3fbf6e0a2cc4d177a7fa39319d334247e6f2e44/"
HA = "yasalma/tat_hackathon_asr/resolve/aaa15be31650670a61df055539a6b9797d9d465f/"
WORDS = "уңнар суллар уңлар аня егор глеб гөлназ табан".split()


def read_table(url, key, tsv=False):
    r = requests.get(ROOT + url, timeout=90)
    r.raise_for_status()
    opts = {"delimiter": "\t", "quoting": csv.QUOTE_NONE} if tsv else {}
    rows = csv.DictReader(io.StringIO(r.content.decode("utf-8-sig")), **opts)
    for row in rows:
        yield row[key]


def hackathon():
    # These exact revisions store the text near the end of each Parquet file.
    for i in range(11):
        url = HA + f"read/train-{i:05}-of-{1 if not i else 10:05}.parquet"
        with requests.get(
            ROOT + url, headers={"Range": "bytes=-700000"}, stream=True, timeout=90
        ) as r:
            r.raise_for_status()
            if r.status_code != 206:
                raise RuntimeError("HTTP byte ranges required")
            total = int(r.headers["Content-Range"].split("/")[-1])
            tail = r.content
        with tempfile.TemporaryFile() as f:
            f.write(b"PAR1")
            f.seek(total - len(tail))
            f.write(tail)
            f.seek(0)
            values = pq.read_table(f, columns=["text"], use_threads=False)[
                "text"
            ].to_pylist()
        yield from values


def summarize(rows, n):
    counts = Counter()
    size = 0
    for s in rows:
        size += 1
        counts.update(re.findall(r"\b[а-яёңҗһөәү]+\b", s.casefold()))
    assert size == n, (size, n)
    return dict(rows=size, words={w: counts[w] for w in WORDS})


def main():
    cv = read_table(CV + "validated.tsv", "sentence", True)
    tt = (
        s
        for gender in ["female", "male"]
        for part in ["train", "test"]
        for s in read_table(TT + f"{gender}/metadata_{part}.csv", "transcription")
    )
    summary = {
        CV: summarize(cv, 30290),
        TT: summarize(tt, 39184),
        HA: summarize(hackathon(), 68593),
    }
    print(json.dumps(summary, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
