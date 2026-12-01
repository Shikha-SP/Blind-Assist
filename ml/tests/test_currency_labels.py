"""Unit tests for currency/labels.py (no TensorFlow needed)."""

import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "currency"))

from labels import LABELS, label_for, read_classes_csv, spoken  # noqa: E402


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


def test_roboflow_classes_csv(tmp_path):
    listing = tmp_path / "_classes.csv"
    listing.write_text(
        "filename, fifty, five, fivehundred, hundred, ten, thousand, twenty\n"
        "a.jpg, 0, 0, 0, 1, 0, 0, 0\n"
        "b.jpg, 0, 0, 1, 0, 0, 0, 0\n"
        "both.jpg, 1, 0, 0, 1, 0, 0, 0\n"
        "neither.jpg, 0, 0, 0, 0, 0, 0, 0\n"
    )
    assert read_classes_csv(str(listing)) == [("a.jpg", "100"), ("b.jpg", "500")]
