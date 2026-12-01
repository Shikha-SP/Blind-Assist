"""The notes Netra recognises, and how folder names map onto them.

Kept free of TensorFlow so it can be tested anywhere (ml/tests).
"""

import csv
import re

# Output order of the model; the app reads the same list from currency_labels.txt.
LABELS = ["5", "10", "20", "50", "100", "500", "1000", "none"]

# Words datasets use for the notes: Roboflow's Nepali set says "fivehundred".
_WORDS = {
    "five": "5",
    "ten": "10",
    "twenty": "20",
    "fifty": "50",
    "hundred": "100",
    "onehundred": "100",
    "fivehundred": "500",
    "thousand": "1000",
    "onethousand": "1000",
    "none": "none",
    "nothing": "none",
    "nonote": "none",
    "background": "none",
}


def label_for(folder_name):
    """'fivehundred', 'Rs 500', '500', 'rs500_new' -> '500'; None if it isn't a note we know."""
    raw = folder_name.strip().lower()
    squashed = re.sub(r"[^a-z0-9]", "", raw)
    if squashed in _WORDS:
        return _WORDS[squashed]
    digits = re.findall(r"\d+", raw)
    for d in digits:
        if d in LABELS:
            return d
    for word, label in sorted(_WORDS.items(), key=lambda kv: -len(kv[0])):
        if squashed.startswith(word):
            return label
    return None


def spoken(label):
    """What the app says: '1000' -> 'One thousand rupees'."""
    names = {
        "5": "Five rupees",
        "10": "Ten rupees",
        "20": "Twenty rupees",
        "50": "Fifty rupees",
        "100": "One hundred rupees",
        "500": "Five hundred rupees",
        "1000": "One thousand rupees",
    }
    return names.get(label)


def read_classes_csv(path):
    """[(file name, label)] from a Roboflow classification CSV (_classes.csv).

    Roboflow's "Multi-Label Classification" export puts every image in one
    folder and lists the notes as columns: "filename, fifty, five, ...", with
    a 1 under the note each image shows. Rows that aren't exactly one note we
    know are skipped.
    """
    found = []
    with open(path, newline="", encoding="utf-8") as f:
        rows = csv.reader(f)
        header = [h.strip() for h in next(rows, [])]
        columns = [label_for(h) for h in header[1:]]
        for row in rows:
            if not row:
                continue
            marked = [columns[i] for i, v in enumerate(row[1:]) if v.strip() == "1" and i < len(columns)]
            if len(marked) == 1 and marked[0] is not None:
                found.append((row[0].strip(), marked[0]))
    return found
