"""Unit tests for src/distance.py. Run with pytest from the project root."""

import math
import os
import sys

# Make the sibling src/ folder importable no matter where pytest is invoked from.
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "src"))

from distance import (
    calibrate_focal_length_px,
    estimate_distance_meters,
    format_distance,
)


def test_calibrate_focal_length_is_positive_and_scales_with_width():
    focal_narrow = calibrate_focal_length_px(640, fov_degrees=60)
    focal_wide = calibrate_focal_length_px(1280, fov_degrees=60)
    assert focal_narrow > 0
    assert math.isclose(focal_wide, 2 * focal_narrow)


def test_calibrate_focal_length_rejects_invalid_input():
    for bad_width in (0, -10):
        try:
            calibrate_focal_length_px(bad_width)
        except ValueError:
            continue
        raise AssertionError(f"Expected ValueError for width {bad_width}")

    try:
        calibrate_focal_length_px(640, fov_degrees=0)
    except ValueError:
        pass
    else:
        raise AssertionError("Expected ValueError for fov_degrees 0")


def test_closer_object_has_larger_box_and_smaller_distance():
    focal_length_px = calibrate_focal_length_px(640, fov_degrees=60)
    far_box = (100, 100, 150, 180)  # 80px tall
    near_box = (100, 100, 150, 300)  # 200px tall

    far_distance = estimate_distance_meters("person", far_box, focal_length_px)
    near_distance = estimate_distance_meters("person", near_box, focal_length_px)

    assert far_distance is not None and near_distance is not None
    assert near_distance < far_distance


def test_unknown_class_has_no_distance():
    focal_length_px = calibrate_focal_length_px(640)
    assert estimate_distance_meters("pothole", (0, 0, 50, 50), focal_length_px) is None


def test_degenerate_box_has_no_distance():
    focal_length_px = calibrate_focal_length_px(640)
    # Zero-height box.
    assert estimate_distance_meters("person", (0, 50, 50, 50), focal_length_px) is None


def test_format_distance():
    assert format_distance(None) == ""
    assert format_distance(0.4) == "very close"
    assert format_distance(2.4) == "about 2 meters"
    assert format_distance(2.6) == "about 3 meters"
