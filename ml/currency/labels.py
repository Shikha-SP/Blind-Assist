"""The notes Netra recognises, and how folder names map onto them.

Kept free of TensorFlow so it can be tested anywhere (ml/tests).
"""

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
