"""Unit tests for src/spatial.py. Run with pytest from the project root."""

import os
import sys

# Make the sibling src/ folder importable no matter where pytest is invoked from.
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "src"))

from spatial import CENTER, LEFT, RIGHT, classify_position

FRAME_WIDTH = 300


def test_left_classification():
    assert classify_position(50, FRAME_WIDTH) == LEFT
    assert classify_position(0, FRAME_WIDTH) == LEFT


def test_center_classification():
    assert classify_position(150, FRAME_WIDTH) == CENTER


def test_right_classification():
    assert classify_position(250, FRAME_WIDTH) == RIGHT
    assert classify_position(299, FRAME_WIDTH) == RIGHT


def test_boundaries():
    # 300 // 3 == 100, so left is 0-99, center is 100-199, right is 200-299.
    assert classify_position(0, FRAME_WIDTH) == LEFT
    assert classify_position(99, FRAME_WIDTH) == LEFT
    assert classify_position(100, FRAME_WIDTH) == CENTER
    assert classify_position(199, FRAME_WIDTH) == CENTER
    assert classify_position(200, FRAME_WIDTH) == RIGHT


def test_rejects_invalid_width():
    try:
        classify_position(10, 0)
    except ValueError:
        return
    raise AssertionError("Expected ValueError for image_width 0")