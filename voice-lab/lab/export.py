import json
import struct
import sys
from pathlib import Path

import torch


def export(prefix):
    weights = torch.load(prefix + ".pt", map_location="cpu", weights_only=True)
    labels = json.loads(Path(prefix + ".json").read_text())["labels"]
    with open(prefix + ".bin", "wb") as f:
        f.write(struct.pack("<ii", weights["out"]["weight"].shape[1], len(labels)))
        for name in ("gru", "out"):
            f.writelines(
                v.detach().cpu().numpy().astype("<f4").tobytes()
                for v in weights[name].values()
            )
    Path(prefix + ".labels").write_text("\n".join(labels) + "\n")


if __name__ == "__main__":
    for prefix in sys.argv[1:]:
        export(prefix)
