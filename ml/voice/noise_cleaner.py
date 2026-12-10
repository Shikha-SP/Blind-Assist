"""A line-for-line Python copy of the app's NoiseCleaner.kt, so it can be
measured on recordings. Keep the two in step."""

import math

import numpy as np

INITIAL_FLOOR = 300.0
MIN_FLOOR = 30.0
FLOOR_RISE = 1.01
ATTACK = 0.02
RELEASE = 0.0003


class NoiseCleaner:
    def __init__(self, sample_rate, cutoff_hz=120.0, gate_ratio=2.0, floor_gain=0.25):
        w0 = 2 * math.pi * cutoff_hz / sample_rate
        alpha = math.sin(w0) / (2 * 0.7071)
        cos_w = math.cos(w0)
        a0 = 1 + alpha
        self.b0 = (1 + cos_w) / 2 / a0
        self.b1 = -(1 + cos_w) / a0
        self.b2 = (1 + cos_w) / 2 / a0
        self.a1 = -2 * cos_w / a0
        self.a2 = (1 - alpha) / a0
        self.x1 = self.x2 = self.y1 = self.y2 = 0.0
        self.noise_floor = INITIAL_FLOOR
        self.gain = 1.0
        self.gate_ratio = gate_ratio
        self.floor_gain = floor_gain

    def process(self, block):
        """Cleans one block (about 20 ms) of int16 samples, returns a new array."""
        out = np.empty(len(block), dtype=np.float64)
        b0, b1, b2, a1, a2 = self.b0, self.b1, self.b2, self.a1, self.a2
        x1, x2, y1, y2 = self.x1, self.x2, self.y1, self.y2
        total = 0.0
        for i, x in enumerate(block.astype(np.float64)):
            y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2, x1, y2, y1 = x1, x, y1, y
            y = min(max(y, -32768.0), 32767.0)
            out[i] = int(y)
            total += y * y
        self.x1, self.x2, self.y1, self.y2 = x1, x2, y1, y2
        level = math.sqrt(total / len(block))
        if level < self.noise_floor:
            self.noise_floor = self.noise_floor * 0.8 + level * 0.2
        else:
            self.noise_floor *= FLOOR_RISE
        self.noise_floor = max(self.noise_floor, MIN_FLOOR)
        target = 1.0 if level > self.noise_floor * self.gate_ratio else self.floor_gain
        gain = self.gain
        for i in range(len(out)):
            gain += (target - gain) * (ATTACK if target > gain else RELEASE)
            out[i] = min(max(out[i] * gain, -32768.0), 32767.0)
        self.gain = gain
        return out.astype(np.int16)


def clean(samples, sample_rate=16000, block_ms=20):
    """Runs a whole recording through the cleaner in app-sized blocks."""
    cleaner = NoiseCleaner(sample_rate)
    n = sample_rate * block_ms // 1000
    parts = [cleaner.process(samples[i:i + n]) for i in range(0, len(samples), n)]
    return np.concatenate(parts) if parts else samples
