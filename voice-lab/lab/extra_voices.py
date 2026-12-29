"""Secondary synthetic check. Unseen speakers and checkpoint, same Silero family.
v5_cis_ext CC BY-NC 4.0, for research evaluation only, no training or model selection.
"""

import hashlib
import json
import random
import subprocess
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from scipy.signal import resample_poly
from silero_tt import URL, prompt
from synth_data import LINES, ROOT

HASH = "e8185323fc5a341c229f8a8c9928512f665bf2736021bc600512499d0506eed2"


def run():
    path = Path("teacher/ext/v5_cis_ext.pt")
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        subprocess.run(
            ["curl", "-fsSL", "--retry", "3", URL + path.name, "-o", str(path)],
            check=True,
        )
    assert hashlib.sha256(path.read_bytes()).hexdigest() == HASH
    torch.set_num_threads(1)
    model = torch.package.PackageImporter(str(path)).load_pickle("tts_models", "model")
    model.to(torch.device("cpu"))
    speakers = sorted(s for s in model.speakers if s.startswith("tat_"))
    assert len(speakers) == 19 and not set(speakers) & {"tat_marat", "tat_albina"}
    rows = []
    with torch.inference_mode():
        for speaker in speakers:
            folder = ROOT / "extra" / speaker
            folder.mkdir(parents=True, exist_ok=True)
            for j, line in enumerate(LINES):
                seed = 20873 + len(rows)
                random.seed(seed)
                np.random.seed(seed)
                torch.manual_seed(seed)
                a = model.apply_tts(
                    speaker=speaker, sample_rate=24000, **prompt(line, True, "plain")
                ).numpy()
                a = resample_poly(a, 2, 3)
                peak = abs(a).max()
                assert peak > 0.001 and np.isfinite(a).all() and 1600 < len(a) < 80000
                file = folder / f"{j:03d}.wav"
                sf.write(file, a * 0.92 / peak, 16000, subtype="PCM_16")
                rows.append(
                    dict(
                        file=str(file.relative_to(ROOT)),
                        seed=seed,
                        sha256=hashlib.sha256(file.read_bytes()).hexdigest(),
                    )
                )
            print(speaker, len(rows), flush=True)
    Path("out/synthetic/ext-manifest.json").write_text(
        json.dumps(rows, indent=1) + "\n"
    )


if __name__ == "__main__":
    run()
