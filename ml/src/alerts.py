"""Warning generation and offline text-to-speech.

Two separate pieces:
- AlertEngine: decides which detections matter and throttles repeats.
- SpeechEngine: only knows how to read a message aloud (no detection logic).

v2 improvements:
- SpeechEngine.clear() drains the queue so stale alerts are not spoken.
- High-priority alerts (person/vehicle very close) auto-clear the queue first.
- Volume control (0.0–1.0).
- Voice listing and selection (SAPI5 on Windows).
- Rate range widened; sensible defaults.
"""

import pyttsx3
import queue
import threading
import time

from distance import format_distance

# Objects the user should hear about, with friendlier labels.
OBJECT_LABELS = {
    "person": "Person",
    "car": "Car",
    "motorcycle": "Motorcycle",
    "bicycle": "Bicycle",
    "bus": "Bus",
    "truck": "Truck",
    "pothole": "Pothole",
    "stairs": "Stairs",
    "obstacle": "Obstacle",
    "chair": "Chair",
    "sofa": "Sofa",
    "bench": "Bench",
    "dining table": "Dining table",
    "potted plant": "Potted plant",
    "pole": "Pole",
    "trash_bin": "Trash bin",
    "dog": "Dog",
    "cat": "Cat",
    "traffic light": "Traffic light",
    "stop sign": "Stop sign",
    "fire hydrant": "Fire hydrant",
    "backpack": "Backpack",
    "umbrella": "Umbrella",
    "suitcase": "Suitcase",
}

# Objects that are HIGH priority — if very close, clear the speech queue first
# so the warning is spoken immediately instead of after old queued messages.
HIGH_PRIORITY_LABELS = {"person", "car", "motorcycle", "bus", "truck", "bicycle"}
HIGH_PRIORITY_DISTANCE_THRESHOLD_M = 2.5  # metres

# Wait this many seconds before the same warning can be repeated.
COOLDOWN_SECONDS = 3.0

# How many relevant objects are announced at once.
TOP_N = 2


def build_message(detection, position, distance_m=None):
    """Build e.g. 'Person ahead, about 2 meters' or 'Car on the left'."""
    name = OBJECT_LABELS.get(detection["name"], detection["name"])
    location = "ahead" if position == "center" else f"on the {position}"
    distance_phrase = format_distance(distance_m)
    if distance_phrase:
        return f"{name} {location}, {distance_phrase}"
    return f"{name} {location}"


def is_relevant(detection):
    """True if the detected class matters for pedestrian safety."""
    return detection["name"] in OBJECT_LABELS


def is_high_priority(detection, distance_m=None):
    """True if this detection warrants clearing the speech queue immediately."""
    if detection["name"] not in HIGH_PRIORITY_LABELS:
        return False
    if distance_m is None:
        return False  # only urgent when we know it's close
    return distance_m <= HIGH_PRIORITY_DISTANCE_THRESHOLD_M


class AlertEngine:
    """Ranks relevant detections by risk and throttles repeated warnings.

    Risk = confidence weighted by how central the object is (objects dead
    ahead are the most likely to be bumped into) and, when known, how
    close it is (closer objects are more urgent).
    """

    _NEUTRAL_DISTANCE_METERS = 3.0
    _MIN_PROXIMITY_FACTOR = 0.5
    _MAX_PROXIMITY_FACTOR = 2.0

    def __init__(self, cooldown_seconds=COOLDOWN_SECONDS, top_n=TOP_N):
        self.cooldown_seconds = cooldown_seconds
        self.top_n = top_n
        self._last_output: dict = {}

    def _score(self, detection, frame_width, distance_m=None):
        """Combine confidence, centrality and proximity into a risk score."""
        confidence = detection["confidence"]
        score = confidence
        if frame_width:
            center_x = float(detection["center"][0])
            centrality = 1.0 - abs(center_x - frame_width / 2.0) / (frame_width / 2.0)
            score = confidence * (0.3 + 0.7 * centrality)
        if distance_m is not None and distance_m > 0:
            proximity_factor = self._NEUTRAL_DISTANCE_METERS / distance_m
            proximity_factor = max(
                self._MIN_PROXIMITY_FACTOR,
                min(self._MAX_PROXIMITY_FACTOR, proximity_factor),
            )
            score *= proximity_factor
        return score

    def update(self, detections, positions, frame_time, frame_width=None, distances=None):
        """Decide which detections trigger warnings.

        Returns:
            A list of (message, high_priority_bool) tuples.
        """
        if distances is None:
            distances = [None] * len(detections)

        relevant = [
            (det, pos, dist)
            for det, pos, dist in zip(detections, positions, distances)
            if is_relevant(det)
        ]
        if not relevant:
            return []

        relevant.sort(
            key=lambda triple: self._score(triple[0], frame_width, triple[2]),
            reverse=True,
        )

        alerts = []
        for detection, position, distance_m in relevant[: self.top_n]:
            message = build_message(detection, position, distance_m)
            if frame_time - self._last_output.get(message, -1) >= self.cooldown_seconds:
                self._last_output[message] = frame_time
                priority = is_high_priority(detection, distance_m)
                alerts.append((message, priority))
        return alerts


class SpeechEngine:
    """Reads warning messages aloud using offline text-to-speech.

    Speaking runs on a background thread so a long utterance never
    freezes the frame loop.

    A fresh pyttsx3 engine is created for *every* message instead of being
    reused.  On Windows, pyttsx3's SAPI5 backend has a well-known bug where
    calling say()/runAndWait() a second time silently does nothing — so a
    persistent engine speaks the first alert and then goes silent.  Recreating
    per utterance avoids that broken state; the init cost (a few ms) is
    negligible next to the per-message cooldown.
    """

    DEFAULT_RATE = 175
    DEFAULT_VOLUME = 1.0
    MAX_REINIT_ATTEMPTS = 3

    def __init__(self, rate=DEFAULT_RATE, volume=DEFAULT_VOLUME, voice_index=0):
        self._rate = rate
        self._volume = max(0.0, min(1.0, volume))
        self._voice_index = voice_index
        self._failed = False
        self._reinit_attempts = 0
        self._queue: queue.Queue = queue.Queue()
        self._lock = threading.Lock()
        self._voices: list = []  # populated lazily on first use
        self._worker = threading.Thread(target=self._worker_loop, daemon=True)
        self._worker.start()

    # ------------------------------------------------------------------
    # Public configuration API
    # ------------------------------------------------------------------

    def set_rate(self, rate: int):
        """Change speaking speed (words per minute) for future messages."""
        with self._lock:
            self._rate = max(60, min(400, int(rate)))

    def set_volume(self, volume: float):
        """Change volume (0.0 = silent, 1.0 = full) for future messages."""
        with self._lock:
            self._volume = max(0.0, min(1.0, float(volume)))

    def set_voice(self, index: int):
        """Select a SAPI5 voice by index (see list_voices())."""
        with self._lock:
            self._voice_index = index

    def list_voices(self) -> list:
        """Return a list of (index, name) tuples for available TTS voices.

        Populates the cache on first call.  Returns [] if pyttsx3 is broken.
        """
        if self._voices:
            return self._voices
        try:
            engine = pyttsx3.init()
            voices = engine.getProperty("voices") or []
            self._voices = [(i, v.name) for i, v in enumerate(voices)]
            engine.stop()
        except Exception:
            self._voices = []
        return self._voices

    # ------------------------------------------------------------------
    # Queue management
    # ------------------------------------------------------------------

    def clear(self):
        """Drain all pending messages from the queue (they will not be spoken).

        Use before a high-priority alert so the urgent warning is heard
        immediately rather than after a backlog of stale messages.
        """
        cleared = 0
        while True:
            try:
                self._queue.get_nowait()
                cleared += 1
            except queue.Empty:
                break
        return cleared

    def speak(self, message: str, high_priority: bool = False):
        """Queue message to be spoken.  Returns immediately.

        Args:
            message:       The text to speak.
            high_priority: If True, drain stale messages first so this one
                           is spoken as soon as the current utterance ends.
        """
        if high_priority:
            self.clear()
        self._queue.put(message)

    # ------------------------------------------------------------------
    # Background worker
    # ------------------------------------------------------------------

    def _worker_loop(self):
        while True:
            message = self._queue.get()
            if self._failed:
                continue
            with self._lock:
                rate = self._rate
                volume = self._volume
                voice_index = self._voice_index

            try:
                engine = pyttsx3.init()
                try:
                    engine.setProperty("rate", rate)
                    engine.setProperty("volume", volume)
                    voices = engine.getProperty("voices") or []
                    if voices and 0 <= voice_index < len(voices):
                        engine.setProperty("voice", voices[voice_index].id)
                    engine.say(message)
                    engine.runAndWait()
                finally:
                    engine.stop()
            except Exception as exc:
                self._reinit_attempts += 1
                print(f"[TTS] Error ({exc}); attempt {self._reinit_attempts}/{self.MAX_REINIT_ATTEMPTS}")
                if self._reinit_attempts >= self.MAX_REINIT_ATTEMPTS:
                    self._failed = True
                    print("[TTS] Unavailable after repeated failures; continuing silently.")