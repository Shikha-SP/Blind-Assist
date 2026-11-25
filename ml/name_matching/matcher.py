"""Scores a heard name against a saved contact, and picks who to call.

The app runs the same logic (feature/calls/ContactMatcher.kt); this copy is
used to evaluate the model on simulated phonebooks and to write the test
vectors that keep the two in step.

`pair_score(heard, name)` is the trained model: the probability that `heard`
is a mishearing of the one-word name `name`.
"""

import re

# Words people put around a name: "Biru dai", "Ram sir".
HONORIFICS = {
    "dai", "didi", "bhai", "baini", "bahini", "daju", "dada", "ji", "jee", "sir", "madam",
    "maam", "miss", "mister", "mr", "mrs", "ms", "uncle", "aunty", "auntie", "bro", "sis",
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
        # Only "didi" or "dai": they are the name.
        return _with_relations(span, tokens, pair_score)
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


def rank(heard_words, contacts, pair_score):
    """[(score, contact)] best first. `contacts` is a list of names."""
    scored = [(contact_score(heard_words, c, pair_score), c) for c in contacts]
    scored.sort(key=lambda x: -x[0])
    return scored


def decide(ranked, call_threshold, ask_threshold, margin, max_choices=3):
    """("call", [c]) | ("ask", [c1, c2, ...]) | ("not_found", [])."""
    if not ranked or ranked[0][0] < ask_threshold:
        return "not_found", []
    best = ranked[0][0]
    second = ranked[1][0] if len(ranked) > 1 else 0.0
    if best >= call_threshold and best - second >= margin:
        return "call", [ranked[0][1]]
    return "ask", [c for s, c in ranked[:max_choices] if s >= ask_threshold]
