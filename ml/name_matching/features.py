"""Features for "is this heard word a mishearing of that name?".

Every function here has a twin in the app
(app/src/main/java/io/github/shikhasp/netra/feature/calls/NameFeatures.kt),
and the two must give exactly the same numbers: the model is trained on these
features in Python and run on the Kotlin ones on the phone. train.py writes
test vectors that the Kotlin unit tests check against.

Pure Python on purpose, so it runs anywhere and the CI tests need nothing
installed.
"""

# Spelling differences that don't change the sound, plus the ones English
# speech recognition introduces for Nepali names: aspirates lose their h,
# sh/s and w/v merge. Same list, same order, as Gazetteer.PHONETIC_RULES.
PHONETIC_RULES = [
    ("chh", "c"), ("ch", "c"), ("sh", "s"), ("bh", "b"), ("dh", "d"), ("th", "t"),
    ("kh", "k"), ("gh", "g"), ("ph", "f"), ("jh", "j"), ("z", "j"), ("x", "ks"),
    ("q", "k"), ("w", "v"), ("ee", "i"), ("oo", "u"), ("y", "i"),
]

# Letters a recognizer swaps for each other at the start of a name.
SOUND_CLASSES = ["bpvf", "kgqc", "dt", "sj", "mn", "lr", "aeiou"]

FEATURE_NAMES = [
    "jaro_winkler_letters",
    "jaro_winkler_sound",
    "edit_similarity_letters",
    "edit_similarity_sound",
    "edit_similarity_consonants",
    "bigram_overlap_sound",
    "same_first_sound",
    "similar_first_sound",
    "same_last_sound",
    "length_ratio",
    "same_sound",
    "prefix_of_other",
]


def letters(raw):
    return "".join(c for c in raw.lower() if "a" <= c <= "z")


def phonetic_key(raw):
    s = letters(raw)
    for old, new in PHONETIC_RULES:
        s = s.replace(old, new)
    out = []
    for c in s:
        if not out or out[-1] != c:
            out.append(c)
    return "".join(out)


def consonants(key):
    return "".join(c for c in key if c not in "aeiou")


def jaro_winkler(a, b):
    """Same algorithm, step for step, as Gazetteer.jaroWinkler."""
    if a == b:
        return 1.0
    window = max(0, max(len(a), len(b)) // 2 - 1)
    a_matched = [False] * len(a)
    b_matched = [False] * len(b)
    matches = 0
    for i in range(len(a)):
        for j in range(max(0, i - window), min(len(b) - 1, i + window) + 1):
            if not b_matched[j] and a[i] == b[j]:
                a_matched[i] = b_matched[j] = True
                matches += 1
                break
    if matches == 0:
        return 0.0
    transpositions = 0
    k = 0
    for i in range(len(a)):
        if not a_matched[i]:
            continue
        while not b_matched[k]:
            k += 1
        if a[i] != b[k]:
            transpositions += 1
        k += 1
    m = float(matches)
    jaro = (m / len(a) + m / len(b) + (m - transpositions / 2.0) / m) / 3.0
    prefix = 0
    while prefix < min(4, len(a), len(b)) and a[prefix] == b[prefix]:
        prefix += 1
    return jaro + prefix * 0.1 * (1 - jaro)


def levenshtein(a, b):
    previous = list(range(len(b) + 1))
    for i in range(1, len(a) + 1):
        current = [i] + [0] * len(b)
        for j in range(1, len(b) + 1):
            cost = 0 if a[i - 1] == b[j - 1] else 1
            current[j] = min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
        previous = current
    return previous[len(b)]


def edit_similarity(a, b):
    longest = max(len(a), len(b))
    if longest == 0:
        return 1.0
    return 1.0 - levenshtein(a, b) / float(longest)


def bigram_overlap(a, b):
    """Dice coefficient of the letter pairs, with the word ends marked."""
    def pairs(s):
        padded = "^" + s + "$"
        return {padded[i:i + 2] for i in range(len(padded) - 1)}

    pa, pb = pairs(a), pairs(b)
    return 2.0 * len(pa & pb) / float(len(pa) + len(pb))


def sound_class(c):
    for i, group in enumerate(SOUND_CLASSES):
        if c in group:
            return i
    return -1 - ord(c)


def flag(condition):
    return 1.0 if condition else 0.0


def features(heard, name):
    """The feature vector for one (heard, name) pair, in FEATURE_NAMES order."""
    hl, nl = letters(heard), letters(name)
    hk, nk = phonetic_key(heard), phonetic_key(name)
    shorter, longer = sorted([hk, nk], key=len)
    return [
        jaro_winkler(hl, nl),
        jaro_winkler(hk, nk),
        edit_similarity(hl, nl),
        edit_similarity(hk, nk),
        edit_similarity(consonants(hk), consonants(nk)),
        bigram_overlap(hk, nk),
        flag(hk != "" and nk != "" and hk[0] == nk[0]),
        flag(hk != "" and nk != "" and sound_class(hk[0]) == sound_class(nk[0])),
        flag(hk != "" and nk != "" and hk[-1] == nk[-1]),
        len(shorter) / float(len(longer)) if longer else 0.0,
        flag(hk == nk),
        flag(len(shorter) >= 3 and longer.startswith(shorter)),
    ]
