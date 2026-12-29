"""Negative control only: external Tatar xSID, never used to optimize thresholds."""

import io
import json
import re
import sys
import zipfile
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from features import mels
from inventory import words
from train import Net


def external():
    z = zipfile.ZipFile("external/xsid.zip")
    root = next(
        p for p in z.namelist() if p.endswith("/data/tatar/text/test_adapted.conll")
    )
    texts = dict(
        re.findall(
            r"# id: (test_\d+).*?\n# text TAT: ([^\n]+)",
            z.read(root).decode(),
            re.DOTALL,
        )
    )
    clips = sorted(
        p for p in z.namelist() if "/data/tatar/audio/test/" in p and p.endswith(".wav")
    )
    assert len(clips) == 499
    addr = set(
        [
            "бергә",
            "барыгыз",
            "булат",
            "илдар",
            "зилә",
            "ләйсән",
            "аида",
            "суллар",
            "уңнар",
            "аня",
            "глеб",
            "егор",
            "гөлназ",
        ]
    )
    action = {"алга", "табан"}
    mel = []
    spans = []
    seconds = 0.0
    contains = 0
    for p in clips:
        w = words(texts[Path(p).stem.strip()])
        assert not any(x in addr and y in action for x, y in zip(w, w[1:]))
        contains += int(bool(set(w) & (addr | action)))
        x, sr = sf.read(io.BytesIO(z.read(p)), dtype="float32")
        if sr == 48000:
            from scipy.signal import resample_poly

            x = resample_poly(x, 1, 3)
            sr = 16000
        assert sr == 16000 and x.ndim == 1
        seconds += len(x) / 16000.0
        if len(x) < 16000:
            x = np.pad(x, (0, 16000 - len(x)))
        # 250 ms stride over the real audio. No window ever crosses clip boundaries.
        frames = np.lib.stride_tricks.sliding_window_view(x, 16000)[::4000]
        mel.extend(frames)
        spans.append(len(frames))
    feats = torch.cat(
        [mels(np.stack(mel[i : i + 128])) for i in range(0, len(mel), 128)]
    )
    print(len(clips), seconds, contains, len(mel), flush=True)
    np.savez(
        "cache/xsid.npz",
        x=feats.numpy(),
        spans=spans,
        seconds=seconds,
        contains=contains,
    )


def audit(prefix):
    data = np.load("cache/xsid.npz")
    weights = torch.load(prefix + ".pt", weights_only=True)
    lab = Path(prefix + ".labels").read_text().splitlines()
    width = weights["out"]["weight"].shape[1]
    m = Net(width, len(lab))
    m.gru.load_state_dict(weights["gru"])
    m.out.load_state_dict(weights["out"])
    m.eval()

    def score(x):
        with torch.inference_mode():
            return torch.cat([m(b) for b in torch.from_numpy(x).split(128)]).softmax(1)

    candidates = {"бергә", "барыгыз", "булат", "илдар", "зилә", "ләйсән", "аида"}
    extended = Path(prefix).stem.split("-")[0] in {"names", "retain"}
    if extended:
        candidates.update({"аня", "егор", "глеб"})
    verbs = {"алга", "табан"}

    def pairs(scores, threshold):
        p, j = scores.max(1)
        ids = [
            lab[int(k)] if v >= threshold else ""
            for v, k in zip(p.tolist(), j.tolist())
        ]
        count = 0
        hits = 0
        pos = 0
        for n in data["spans"]:
            first = None
            fired = False
            for i, name in enumerate(ids[pos : pos + n]):
                if name in candidates:
                    first = i
                elif name in verbs and first is not None and 1 <= i - first <= 6:
                    fired = True
                    first = None
                    count += 1
            hits += int(fired)
            pos += n
        return dict(
            command_hits=count,
            clips_with_hit=hits,
            accepted_windows=sum(u in candidates or u in verbs for u in ids),
        )

    feats = data["x"]
    centered = extended or "center-" in prefix or "guard-" in prefix
    if centered:
        feats[:, :12] = 0
        feats[:, 37:] = 0
    pred = score(feats)
    source = "names" if extended else ("center" if centered else "river")
    river = np.load(f"cache/{source}.npz")
    test = river["split"] == "test"
    p, j = score(river["x"][test]).max(1)
    y = river["labels"][test]
    label = np.array(lab)[j.numpy()]
    relevant = np.isin(y, list(candidates | verbs))
    report = dict(
        clips=len(data["spans"]),
        seconds=float(data["seconds"]),
        windows=len(pred),
        with_word=int(data["contains"]),
        target_words=int(relevant.sum()),
        thresholds={},
    )
    for t in [0.0, 0.5, 0.75, 0.9, 0.95]:
        ok = (p.numpy() >= t) & np.isin(label, list(candidates | verbs))
        report["thresholds"][t] = dict(
            pairs(pred, t),
            correct_target=int((relevant & ok & (label == y)).sum()),
            wrong_target=int((relevant & ok & (label != y)).sum()),
        )
    print(report, flush=True)
    Path(prefix + "-external.json").write_text(json.dumps(report, indent=2))


if __name__ == "__main__":
    if not Path("cache/xsid.npz").is_file():
        external()
    for prefix in sys.argv[1:]:
        audit(prefix)
