"""Offline companion. By default only include synthetic phrase playback."""

import base64
import io
import json
import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from phrase_matrix import CREWS, PHRASES, load


def audio(src):
    signal, rate = sf.read(Path("cache/tts") / src)
    buf = io.BytesIO()
    sf.write(buf, signal, rate, format="OGG", subtype="OPUS")
    return base64.b64encode(buf.getvalue()).decode("ascii")


def render(path):
    obj = {"names": PHRASES, "crews": [c.tolist() for c in CREWS]}
    clips = {}
    for engine in ("extra", "mms", "xsid", "real"):
        y, z, d = load(engine)
        obj[engine] = {
            "y": y.tolist(),
            "z": {m: np.round(x, 7).tolist() for m, x in z.items() if m != "fused"},
        }
        if engine in ("extra", "mms"):
            obj[engine]["variant"] = [Path(f).parent.name for f in d["files"]]
            clips[engine] = [audio(f) if t >= 0 else "" for f, t in zip(d["files"], y)]
    html = Path("lab/phrase_page.html").read_text()
    path.write_text(
        html.replace(
            "/*DATA*/", json.dumps(obj, ensure_ascii=False, separators=(",", ":"))
        ).replace("/*CLIPS*/", json.dumps(clips, separators=(",", ":")))
    )


if __name__ == "__main__":
    render(Path(sys.argv[1]))
