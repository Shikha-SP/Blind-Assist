"""Scores a heard name against a saved contact, and picks who to call.

The app runs the same logic (feature/calls/ContactMatcher.kt); this copy is
used to evaluate the model on simulated phonebooks and to write the test
vectors that keep the two in step.

`pair_score(heard, name)` is the trained model: the probability that `heard`
is a mishearing of the one-word name `name`.
"""

import re

from features import phonetic_key

# Words people put around a name: "Biru dai", "Ram sir", "Arjun mama". On
# their own they say who someone is to you, not which one.
HONORIFICS = {
    "dai", "didi", "bhai", "baini", "bahini", "daju", "dada", "ji", "jee", "sir", "madam",
    "maam", "miss", "mister", "mr", "mrs", "ms", "uncle", "aunty", "auntie", "bro", "sis",
    "mama", "maiju", "kaka", "kaki", "phupu", "fupu", "sanima", "bhinaju", "bhauju",
}

# The same person, saved under another word. ("Mama" is left out: in Nepali
# it is an uncle, not a mother.)
RELATIONS = [
    {"mom", "mum", "mummy", "mommy", "mother", "aama", "ama", "amma", "mamu"},
    {"dad", "daddy", "papa", "father", "buwa", "buba", "baba", "bua"},
    {"brother", "dai", "daju", "dada", "bhai"},
    {"sister", "didi", "baini", "bahini"},
    {"grandma", "granny", "grandmother", "hajuraama", "hajurama"},
    {"grandpa", "grandfather", "hajurbuwa", "hajurba"},
    {"wife", "srimati"},
    {"husband", "srimaan"},
]

HONORIFIC_PENALTY = 0.98  # "Biru" said for "Biru Dai": nearly as good as all of it
HONORIFIC_ONLY_PENALTY = 0.95  # "mama" said for "Arjun Mama": which mama?
RELATION_PENALTY = 0.92  # "mom" said for a contact saved as "Aama": clearly behind an exact name
SPAN_PENALTY = 0.1  # per heard word left out of the match


def name_tokens(name):
    """A saved contact name as words: "Biru Dai 2 🙂" -> ["biru", "dai"]."""
    return [t for t in re.split(r"[^a-z]+", name.lower()) if len(t) > 1]


def _score_words(words, tokens, pair_score):
    if not words or not tokens:
        return 0.0
    whole = pair_score("".join(words), "".join(tokens))
    aligned = sum(max(pair_score(w, t) for t in tokens) for w in words) / len(words)
    return max(whole, aligned)


def _relation_variants(words):
    """["call", "mom"] style word lists with each relation word swapped for its synonyms."""
    variants = []
    for i, w in enumerate(words):
        for group in RELATIONS:
            if w in group:
                for other in sorted(group - {w}):
                    variants.append(words[:i] + [other] + words[i + 1:])
    return variants


def contact_score(heard_words, contact_name, pair_score):
    """How likely the user meant this contact, from 0 to 1."""
    tokens = name_tokens(contact_name)
    words = [w for w in heard_words if w]
    if not words or not tokens:
        return 0.0
    best = 0.0
    n = len(words)
    # Every run of the heard words, so "Biru at home" still finds Biru.
    for start in range(n):
        for end in range(start + 1, n + 1):
            span = words[start:end]
            penalty = 1.0 - SPAN_PENALTY * (n - len(span))
            best = max(best, penalty * _span_score(span, tokens, pair_score))
    return best


def _span_score(span, tokens, pair_score):
    plain = [w for w in span if w not in HONORIFICS]
    if not plain:
        # Only "didi" or "mama": the name of a contact saved as just that, but
        # only a hint for "Arjun Mama", who may be one of several.
        score = _with_relations(span, tokens, pair_score)
        if any(t not in HONORIFICS for t in tokens):
            score *= HONORIFIC_ONLY_PENALTY
        return score
    score = _with_relations(plain, tokens, pair_score)
    # "Sita didi": the name decides; "didi" only counts against a contact
    # saved without it, and only a little.
    extras = [w for w in span if w in HONORIFICS]
    if any(w not in tokens for w in extras):
        score *= HONORIFIC_PENALTY
    return score


def _with_relations(words, tokens, pair_score):
    best = _score_words(words, tokens, pair_score)
    for variant in _relation_variants(words):
        best = max(best, RELATION_PENALTY * _score_words(variant, tokens, pair_score))
    return best


def is_exact(heard_words, contact_name):
    """True when what was heard sounds exactly like this contact's name."""
    tokens = name_tokens(contact_name)
    words = [w for w in heard_words if w]
    if not words or not tokens:
        return False
    keys = {phonetic_key(t) for t in tokens}
    plain = [w for w in words if w not in HONORIFICS]
    if not plain:
        # "Didi" is exactly the contact saved as "Didi", not "Gita Didi".
        return all(t in HONORIFICS for t in tokens) and all(phonetic_key(w) in keys for w in words)
    names = [t for t in tokens if t not in HONORIFICS]
    return all(phonetic_key(w) in keys for w in plain) or phonetic_key("".join(plain)) == phonetic_key("".join(names))


def rank(heard_words, contacts, pair_score):
    """[(score, contact, exact)] best first. `contacts` is a list of names."""
    scored = [(contact_score(heard_words, c, pair_score), c, is_exact(heard_words, c)) for c in contacts]
    scored.sort(key=lambda x: -x[0])
    return scored


def decide(ranked, call_threshold, ask_threshold, margin, max_choices=3):
    """("call", [c]) | ("ask", [c1, c2, ...]) | ("not_found", [])."""
    if not ranked or ranked[0][0] < ask_threshold:
        return "not_found", []
    best = ranked[0][0]
    second = ranked[1][0] if len(ranked) > 1 else 0.0
    # Heard exactly as one contact is saved, and no other: "Mamu" is Mamu,
    # however close "Arjun Mama" sounds.
    only_exact = ranked[0][2] and not any(r[2] for r in ranked[1:] if r[0] >= ask_threshold)
    if best >= call_threshold and (best - second >= margin or only_exact):
        return "call", [ranked[0][1]]
    return "ask", [r[1] for r in ranked[:max_choices] if r[0] >= ask_threshold]
