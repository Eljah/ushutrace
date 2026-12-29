"""Anecdotal transfer probes, not held-out. Do not add these to test metrics."""

import hashlib
import io
import json
import sys
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import soundfile as sf
import torch
from check import load_model
from cut import force
from features import mels
from inventory import words


def probe(realign=False):
    path = Path("data/crowdsourced_web/train.parquet")
    offsets = Path("lab/tt_probe.json")
    if realign:
        from transformers import Wav2Vec2ForCTC

        net = Wav2Vec2ForCTC.from_pretrained(
            "teacher", local_files_only=True, weights_only=True
        ).eval()
        vocab = json.loads(Path("teacher/vocab.json").read_text())
        rows = [dict(row=43247, word="егор"), dict(row=59358, word="аня")]
    else:
        rows = json.loads(offsets.read_text())
    base = np.load("cache/river.npz")
    cuts = []
    start = 0
    for batch in pq.ParquetFile(path).iter_batches(
        batch_size=256, columns=["text", "speaker_id", "audio"]
    ):
        for r in rows:
            if not start <= r["row"] < start + len(batch):
                continue
            d = batch.slice(r["row"] - start, 1).to_pylist()[0]
            a, rate = sf.read(io.BytesIO(d["audio"]), dtype="float32")
            assert rate == 16000
            seq = words(d["text"])
            idx = seq.index(r["word"])
            digest = hashlib.sha256(d["audio"]).hexdigest()
            part = np.unique(base["split"][base["speaker"] == d["speaker_id"]]).item()
            assert part in ("train", "dev")
            if realign:
                with torch.inference_mode():
                    x = torch.tensor((a - a.mean()) / np.sqrt(a.var() + 1e-7))
                    scores = net(x[None, :]).logits[0].float().log_softmax(-1).numpy()
                aligned = force(seq, scores, vocab)
                off = sum(len(s) + 1 for s in seq[:idx])
                frames = np.flatnonzero(
                    (aligned >= off * 2 + 1) & (aligned < 2 * (off + len(r["word"])))
                )
                r.update(
                    center=int((frames[0] + frames[-1]) * 160 + 200),
                    sha=digest,
                    speaker_partition=part,
                )
            assert digest == r["sha"] and r["speaker_partition"] == part
            c = r["center"]
            v = np.pad(a, (8000, 8000))[c : c + 16000]
            cuts.append(np.clip(np.round(v * 32768), -32768, 32767).astype("f") / 32768)
        start += len(batch)
        if len(cuts) == len(rows):
            break
    assert len(cuts) == len(rows)
    if realign:
        offsets.write_text(json.dumps(rows, indent=1, ensure_ascii=False) + "\n")
    x = mels(np.stack(cuts))
    x[:, :12] = 0
    x[:, 37:] = 0
    for name in ("names", "retain"):
        m, meta = load_model(Path("out") / (name + "-128"))
        with torch.inference_mode():
            p, i = m(x).softmax(1).max(1)
        for r, conf, pred in zip(rows, p.tolist(), i.tolist()):
            r[name] = dict(predicted=meta["labels"][pred], confidence=round(conf, 4))
    print(rows)
    Path("out/tt_probe.json").write_text(
        json.dumps(rows, indent=1, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    probe("--align" in sys.argv)
