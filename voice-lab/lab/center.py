"""Control: keep the central 500 ms of EVERY sample (including negatives)
in the same position. Mask sides equally after feature extraction."""

import numpy as np

d = dict(np.load("cache/river.npz"))
d["x"][:, :12] = 0
d["x"][:, 37:] = 0
np.savez("cache/center.npz", **d)
