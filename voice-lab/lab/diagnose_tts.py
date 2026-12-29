"""Secondary, unconstrained ASR readback. Never a label source or training input."""

import json
from pathlib import Path

import numpy as np
import torch
from synth_data import ENGINES, files
from transformers import Wav2Vec2ForCTC


def audit():
    model = Wav2Vec2ForCTC.from_pretrained(
        "teacher", local_files_only=True, weights_only=True
    ).eval()
    vocab = {
        v: k for k, v in json.loads(Path("teacher/vocab.json").read_text()).items()
    }
    selected = {
        "уңнар",
        "уңнар алга",
        "уңнар табан",
        "суллар",
        "алга",
        "гөлназ алга",
        "аня табан",
    }
    rows = [
        (path, w, a)
        for engine, n in dict(ENGINES, mms=9).items()
        for path, w, a, _ in files(engine, n)
        if w in selected
    ]
    rows.sort(key=lambda r: len(r[-1]))
    report = []
    with torch.inference_mode(), torch.autocast("cpu", dtype=torch.bfloat16):
        for j in range(0, len(rows), 8):
            batch = rows[j : j + 8]
            x = [
                torch.tensor((a - a.mean()) / np.sqrt(a.var() + 1e-7))
                for _, _, a in batch
            ]
            a = torch.nn.utils.rnn.pad_sequence(x, batch_first=True)
            mask = (
                torch.arange(a.shape[1])[None, :]
                < torch.tensor([len(t) for t in x])[:, None]
            )
            pred = model(a, attention_mask=mask.long()).logits.float().argmax(-1)
            for (f, w, u), p in zip(batch, pred):
                tokens = torch.unique_consecutive(
                    p[: 1 + (len(u) - 400) // 320]
                ).tolist()
                text = (
                    "".join(vocab[k] for k in tokens if k != 48)
                    .replace("|", " ")
                    .strip()
                )
                report.append(dict(file=str(f), expected=w, readback=text))
                print(f, w, text, flush=True)
    Path("out/synthetic/readback.json").write_text(
        json.dumps(report, indent=1, ensure_ascii=False) + "\n"
    )


if __name__ == "__main__":
    audit()
