"""Use a public Tatar ASR model only to locate transcript boundaries. No generated audio."""

import json
import time
from pathlib import Path

import numpy as np
import torch
from transformers import Wav2Vec2ForCTC


def align():
    start = time.monotonic()
    meta = json.loads(Path("cache/subset.json").read_text())
    wav = np.load("cache/audio.npz")
    engine = Wav2Vec2ForCTC.from_pretrained(
        "teacher", local_files_only=True, weights_only=True
    ).eval()
    print("loaded", time.monotonic() - start, flush=True)
    ids = sorted(
        (i for i, r in enumerate(meta) if any(w != "_other" for w, _ in r["markers"])),
        key=lambda i: (meta[i]["n"] > 96000, meta[i]["n"]),
    )
    Path("cache/scores").mkdir(exist_ok=True)
    ids = [j for j in ids if not Path(f"cache/scores/{j}.npy").exists()]
    with (
        torch.inference_mode(),
        torch.autocast(device_type="cpu", dtype=torch.bfloat16),
    ):
        for i in range(0, len(ids), 8):
            batch = ids[i : i + 8]
            x = []
            n = []
            for j in batch:
                a = wav[f"arr_{j}"]
                x.append(torch.tensor((a - a.mean()) / np.sqrt(a.var() + 1e-7)))
                n.append(len(a))
            audio = torch.nn.utils.rnn.pad_sequence(x, batch_first=True)
            attention = torch.arange(audio.shape[1])[None, :] < torch.tensor(n)[:, None]
            log = (
                engine(audio, attention_mask=attention.long())
                .logits.float()
                .log_softmax(-1)
                .numpy()
            )
            for j, z, length in zip(batch, log, n):
                z = z[: 1 + (length - 400) // 320]
                assert np.isfinite(z).all()
                np.save(f"cache/scores/{j}.npy", z)
            if i % 48 == 0:
                print(
                    i + len(batch),
                    "of",
                    len(ids),
                    round(time.monotonic() - start, 1),
                    "sec",
                    flush=True,
                )


if __name__ == "__main__":
    align()
