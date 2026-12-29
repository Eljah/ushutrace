"""Scan entire Russian utterances with the same 250ms cadence as the xSID check.
Reference times only score predictions. They never set the sliding-window grid."""

import json
from pathlib import Path

import numpy as np
import torch
from align_ru import NAMES, audio
from check import load_model
from features import mels
from names import sova_path


def run():
    rows = json.loads(Path("lab/sova.json").read_text())
    seen = set()
    clips = []
    frames = []
    for d in rows:
        if d["sha"] in seen:
            continue
        seen.add(d["sha"])
        file = sova_path(d) if d["source"] == "sova" else Path("cache/ru") / d["file"]
        a = audio(file, d["sha"])
        offsets = np.arange(0, len(a), 4000)
        windows = np.lib.stride_tricks.sliding_window_view(
            np.pad(a, (8000, 8000)), 16000
        )[offsets]
        start = len(frames)
        frames.extend(windows)
        target = [(word, c) for word, c in d["windows"] if word in NAMES]
        assert len(target) == 1
        clips.append((*target[0], offsets, slice(start, len(frames))))
    x = torch.cat(
        [mels(np.stack(frames[i : i + 128])) for i in range(0, len(frames), 128)]
    )
    x[:, :12] = 0
    x[:, 37:] = 0
    reports = {}
    for source in ("names", "retain"):
        net, meta = load_model(Path("out") / (source + "-128"))
        with torch.inference_mode():
            scores = torch.cat([net(b) for b in x.split(96)]).softmax(1)
        p, y = scores.max(1)
        pred = np.array(meta["labels"])[y.numpy()]
        result = {}
        for t in [0, 0.5, 0.75, 0.9]:
            hits = {w: [0, 0] for w in sorted(NAMES)}
            wrong = 0
            outside = 0
            for word, center, times, idx in clips:
                selected = np.where(p[idx].numpy() >= t, pred[idx], "")
                near = np.abs(times - center) <= 4000
                hits[word][0] += int(np.any(near & (selected == word)))
                hits[word][1] += 1
                names = np.isin(selected, list(NAMES))
                wrong += int(np.any(names & near & (selected != word)))
                outside += int(np.any(names & (np.abs(times - center) > 9600)))
            result[t] = dict(
                names=hits,
                detected=sum(c for c, n in hits.values()),
                clips=len(clips),
                wrong_near=wrong,
                name_far=outside,
            )
            print(source, t, result[t])
        reports[source] = result
    Path("out/stream-names.json").write_text(
        json.dumps(reports, ensure_ascii=False, indent=2) + "\n"
    )


if __name__ == "__main__":
    run()
