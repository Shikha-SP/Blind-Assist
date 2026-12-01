"""Unit tests for currency/labels.py (no TensorFlow needed)."""

import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "currency"))

from labels import LABELS, label_for, spoken  # noqa: E402


def test_roboflow_folder_names():
    assert label_for("fivehundred") == "500"
    assert label_for("thousand") == "1000"
    assert label_for("five") == "5"
    assert label_for("hundred") == "100"


def test_own_folder_names():
    assert label_for("1000") == "1000"
    assert label_for("Rs 50") == "50"
    assert label_for("100_new_2025") == "100"
    assert label_for("none") == "none"


def test_unknown_folders_are_skipped():
    assert label_for("coins") is None
    assert label_for("2000") is None


def test_every_note_has_a_spoken_name():
    assert all(spoken(label) for label in LABELS if label != "none")
    assert spoken("none") is None
