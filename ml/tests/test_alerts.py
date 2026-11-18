"""Unit tests for src/alerts.py. Run with pytest from the project root."""

import os
import sys

# Make the sibling src/ folder importable no matter where pytest is invoked from.
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "src"))

from alerts import AlertEngine, build_message

FRAME_WIDTH = 300


def _detection(name="person", confidence=0.9, center_x=150.0):
    return {"name": name, "confidence": confidence, "center": (center_x, 100.0)}


def test_build_message_without_distance():
    assert build_message(_detection(), "center") == "Person ahead"
    assert build_message(_detection(), "left") == "Person on the left"


def test_build_message_with_distance():
    assert build_message(_detection(), "center", 2.4) == "Person ahead, about 2 meters"
    assert build_message(_detection(), "center", 0.5) == "Person ahead, very close"


def test_irrelevant_object_never_alerts():
    engine = AlertEngine()
    alerts = engine.update([_detection(name="kite")], ["center"], frame_time=0.0)
    assert alerts == []


def test_closer_object_is_prioritized_over_more_confident_far_object():
    engine = AlertEngine(top_n=1)
    detections = [
        _detection(name="person", confidence=0.95, center_x=150.0),
        _detection(name="car", confidence=0.5, center_x=150.0),
    ]
    positions = ["center", "center"]
    distances = [8.0, 1.0]  # the less confident car is much closer

    alerts = engine.update(detections, positions, frame_time=100.0, frame_width=FRAME_WIDTH, distances=distances)

    assert len(alerts) == 1
    message, high_priority = alerts[0]
    assert message.startswith("Car")
    assert high_priority  # 1 m away, so it should interrupt older speech


def test_cooldown_suppresses_repeat_within_window():
    engine = AlertEngine(cooldown_seconds=3.0, top_n=1)
    detections = [_detection(center_x=150.0)]
    positions = ["center"]
    distances = [2.0]

    first = engine.update(detections, positions, frame_time=100.0, frame_width=FRAME_WIDTH, distances=distances)
    second = engine.update(detections, positions, frame_time=101.0, frame_width=FRAME_WIDTH, distances=distances)
    third = engine.update(detections, positions, frame_time=104.0, frame_width=FRAME_WIDTH, distances=distances)

    assert len(first) == 1
    assert second == []
    assert len(third) == 1


def test_update_without_distances_still_works():
    engine = AlertEngine()
    alerts = engine.update(
        [_detection(center_x=150.0)], ["center"], frame_time=100.0, frame_width=FRAME_WIDTH
    )
    # Without a distance the alert can't be judged urgent.
    assert alerts == [("Person ahead", False)]
