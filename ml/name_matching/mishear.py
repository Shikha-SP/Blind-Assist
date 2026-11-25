"""Makes the kind of mistakes speech recognition makes with names.

English recognizers hear Nepali names through English spelling: aspirates
lose or gain an h (Bhim/Bim), b and v swap (Biru/Viru), vowels change length
or colour (Gita/Geeta, Ram/Rum), endings get dropped or added (Biru/Bir) and
consonants double (Biru/Billu). These rules generate training data; the
real-world test set (real_mishearings.csv) is written separately and never
used for training.
"""

import random

CONSONANT_SWAPS = [
    ("b", "v"), ("v", "w"), ("b", "bh"), ("p", "ph"), ("ph", "f"), ("t", "th"), ("d", "dh"),
    ("k", "kh"), ("g", "gh"), ("j", "jh"), ("j", "z"), ("ch", "chh"), ("ch", "c"), ("s", "sh"),
    ("r", "l"), ("n", "m"), ("t", "d"), ("k", "g"), ("x", "ksh"), ("ks", "x"), ("sh", "s"),
]

VOWEL_SWAPS = [
    ("i", "ee"), ("i", "ea"), ("u", "oo"), ("a", "aa"), ("a", "u"), ("e", "i"), ("o", "u"),
    ("a", "e"), ("y", "i"), ("i", "y"), ("aa", "a"), ("ee", "i"),
]

VOWELS = "aeiou"


def _swap(name, pairs, rng):
    options = []
    for a, b in pairs:
        for src, dst in ((a, b), (b, a)):
            start = name.find(src)
            while start != -1:
                options.append((start, src, dst))
                start = name.find(src, start + 1)
    if not options:
        return name
    i, src, dst = rng.choice(options)
    return name[:i] + dst + name[i + len(src):]


def _drop_h(name, rng):
    spots = [i for i in range(1, len(name)) if name[i] == "h" and name[i - 1] not in VOWELS]
    if not spots:
        return name
    i = rng.choice(spots)
    return name[:i] + name[i + 1:]


def _add_h(name, rng):
    spots = [i for i in range(1, len(name)) if name[i - 1] in "bdgjkpt" and name[i] != "h"]
    if not spots:
        return name
    i = rng.choice(spots)
    return name[:i] + "h" + name[i:]


def _double(name, rng):
    spots = [i for i, c in enumerate(name[1:], 1) if c not in VOWELS]
    if not spots:
        return name
    i = rng.choice(spots)
    return name[:i] + name[i] + name[i:]


def _ending(name, rng):
    if len(name) > 3 and name[-1] in VOWELS:
        return name[:-1]
    return name + rng.choice(["a", "u", "i", "e"])


def _vowel(name, rng):
    return _swap(name, VOWEL_SWAPS, rng)


def _consonant(name, rng):
    return _swap(name, CONSONANT_SWAPS, rng)


OPERATIONS = [
    (_consonant, 4), (_vowel, 4), (_drop_h, 2), (_add_h, 1), (_double, 1), (_ending, 2),
]


def mishear(name, rng):
    """One plausible mishearing of `name` (sometimes unchanged, as in real life)."""
    ops, weights = zip(*OPERATIONS)
    count = rng.choices([0, 1, 2, 3], weights=[1, 5, 3, 1])[0]
    heard = name
    for op in rng.choices(ops, weights=weights, k=count):
        heard = op(heard, rng)
    return heard


if __name__ == "__main__":
    rng = random.Random(1)
    for n in ["biru", "shyam", "gita", "bishal", "prabin", "aama", "shrestha"]:
        print(n, [mishear(n, rng) for _ in range(6)])
