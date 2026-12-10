"""RNNoise (Xiph's small recurrent network for noise suppression) on a
16 kHz recording. RNNoise works at 48 kHz in 10 ms frames, so the audio is
resampled up, cleaned and resampled back, as the app would have to."""

import numpy as np
from scipy.signal import resample_poly


def clean(samples):
    from pyrnnoise import rnnoise

    up = resample_poly(samples.astype(np.float32), 3, 1)
    state = rnnoise.create()
    out = np.empty_like(up)
    n = rnnoise.FRAME_SIZE
    try:
        for i in range(0, len(up), n):
            frame = np.clip(up[i:i + n], -32768, 32767).astype(np.int16)
            cleaned, _ = rnnoise.process_mono_frame(state, frame)
            out[i:i + len(cleaned)] = cleaned
    finally:
        rnnoise.destroy(state)
    down = resample_poly(out, 1, 3)
    return np.clip(down, -32768, 32767).astype(np.int16)
