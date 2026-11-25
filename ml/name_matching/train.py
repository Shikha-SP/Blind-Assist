"""Trains the contact-name matcher and writes it into the app.

    cd ml
    pip install -r name_matching/requirements.txt
    python name_matching/train.py

1. Makes (heard, name) pairs: mishearings of a name (label 1) and mishearings
   of other, similar-sounding names (label 0). Names are split into training
   and test names first, so the test is on names the model never saw.
2. Trains a logistic regression and a small neural network (MLP) on the
   features in features.py, with a random forest and gradient boosting for
   comparison, and an untrained baseline (Jaro-Winkler on the sound key).
3. Simulates calling: a phonebook of 100 contacts, a misheard "call <name>",
   and checks whether Netra would call the right person, ask first, call the
   wrong person or find no one. Thresholds are tuned on validation phonebooks
   so that a wrong call stays under 1%.
4. Writes the chosen model's weights to NameModelWeights.kt, test vectors for
   the Kotlin tests, and results.md.
"""

import csv
import datetime
import os
import random
import sys

import numpy as np
from sklearn.ensemble import GradientBoostingClassifier, RandomForestClassifier
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import accuracy_score, log_loss, roc_auc_score
from sklearn.neural_network import MLPClassifier
from sklearn.preprocessing import StandardScaler

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import features as F  # noqa: E402
import matcher as M  # noqa: E402
import names as N  # noqa: E402
from mishear import mishear  # noqa: E402

REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
KOTLIN_OUT = os.path.join(
    REPO, "app/src/main/java/io/github/shikhasp/netra/feature/calls/NameModelWeights.kt"
)
VECTORS_OUT = os.path.join(REPO, "app/src/test/resources/name_model_vectors.json")
RESULTS_OUT = os.path.join(HERE, "results.md")

SEED = 7
POSITIVES_PER_NAME = 12
HARD_NEGATIVES = 2
RANDOM_NEGATIVES = 1
PHONEBOOK_SIZE = 100
MAX_WRONG_CALLS = 0.01
ABSENT_SHARE = 0.15  # calls for someone who isn't saved at all

# What each outcome is worth when tuning the thresholds. A wrong call is far
# worse than asking first; asking about the wrong people is only a nuisance.
UTILITY = {
    "right call": 1.0,
    "asked, right one offered": 0.6,
    "asked, wrong ones": -0.2,
    "wrong call": -5.0,
    "not found": 0.0,
    "correctly not found": 1.0,
}


# ── Data ─────────────────────────────────────────────────────────────────────


def split_names(rng):
    names = list(N.all_single_names)
    rng.shuffle(names)
    cut = int(len(names) * 0.8)
    return sorted(names[:cut]), sorted(names[cut:])


def nearest(name, pool, k):
    key = F.phonetic_key(name)
    others = [n for n in pool if n != name]
    others.sort(key=lambda n: -F.jaro_winkler(key, F.phonetic_key(n)))
    return others[:k]


def make_pairs(pool, rng):
    near = {n: nearest(n, pool, 8) for n in pool}
    pairs = []
    for name in pool:
        for _ in range(POSITIVES_PER_NAME):
            heard = mishear(name, rng)
            pairs.append((heard, name, 1))
            for other in rng.sample(near[name], HARD_NEGATIVES):
                pairs.append((heard, other, 0))
            for other in rng.sample(pool, RANDOM_NEGATIVES):
                if other != name:
                    pairs.append((heard, other, 0))
    return pairs


def to_xy(pairs):
    x = np.array([F.features(h, n) for h, n, _ in pairs])
    y = np.array([label for _, _, label in pairs])
    return x, y


# ── Models as plain layers (what the app runs) ───────────────────────────────


def export_layers(model, scaler):
    """[(weights[out][in], bias[out], activation)], applied after scaling."""
    if isinstance(model, LogisticRegression):
        return [(model.coef_.tolist(), model.intercept_.tolist(), "sigmoid")]
    layers = []
    for i, (w, b) in enumerate(zip(model.coefs_, model.intercepts_)):
        last = i == len(model.coefs_) - 1
        layers.append((w.T.tolist(), b.tolist(), "sigmoid" if last else "relu"))
    return layers


def run_layers(layers, mean, scale, x):
    v = [(xi - m) / s for xi, m, s in zip(x, mean, scale)]
    for weights, bias, activation in layers:
        out = []
        for row, b in zip(weights, bias):
            z = b
            for wi, vi in zip(row, v):
                z += wi * vi
            if activation == "relu":
                out.append(z if z > 0 else 0.0)
            else:
                out.append(1.0 / (1.0 + np.exp(-z)) if z >= 0 else np.exp(z) / (1.0 + np.exp(z)))
        v = out
    return float(v[0])


class Exported:
    """A trained model reduced to the numbers the app stores."""

    def __init__(self, label, model, scaler):
        self.label = label
        self.layers = export_layers(model, scaler)
        self.mean = scaler.mean_.tolist()
        self.scale = scaler.scale_.tolist()
        self.cache = {}

    def __call__(self, heard, name):
        key = (heard, name)
        if key not in self.cache:
            self.cache[key] = run_layers(self.layers, self.mean, self.scale, F.features(heard, name))
        return self.cache[key]


class Baseline:
    """No learning: Jaro-Winkler on the sound key, as Netra did before."""

    label = "Baseline (Jaro-Winkler, no training)"

    def __call__(self, heard, name):
        return F.jaro_winkler(F.phonetic_key(heard), F.phonetic_key(name))


# ── Phonebook simulation ─────────────────────────────────────────────────────


def contact_name(first, rng):
    if first in N.relations:
        return first.capitalize()
    roll = rng.random()
    if roll < 0.6:
        return f"{first.capitalize()} {rng.choice(N.nepali_surnames).capitalize()}"
    if roll < 0.85:
        return first.capitalize()
    return f"{first.capitalize()} {rng.choice(['Dai', 'Didi', 'Sir', 'Bhai', 'Ji'])}"


def utterance(contact, rng, hear):
    tokens = M.name_tokens(contact)
    roll = rng.random()
    if len(tokens) == 1 or roll < 0.6:
        said = tokens[:1]
    elif roll < 0.85:
        said = tokens[:2]
    else:
        said = tokens[:1] + [rng.choice(["dai", "didi", "ji"])]
    return [hear(w) for w in said]


CONTACT_FIRST_NAMES = sorted(set(N.nepali_first + N.english_first + N.relations))


def phonebook(rng, around=None, avoid=None):
    book = {around} if around else set()
    while len(book) < PHONEBOOK_SIZE:
        first = rng.choice(CONTACT_FIRST_NAMES)
        if first != avoid:
            book.add(contact_name(first, rng))
    return book


def simulate(targets, rng, hear, count):
    """[(heard_words, phonebook, target or None, said_words)]. Targets are first names
    and relation words: people are called by their first name, not their surname."""
    targets = [t for t in targets if t in CONTACT_FIRST_NAMES]
    cases = []
    for _ in range(count):
        first = rng.choice(targets)
        target = contact_name(first, rng)
        said = utterance(target, rng, lambda w: w)
        heard = [hear(w) for w in said]
        if rng.random() < ABSENT_SHARE:
            # Someone who isn't in the phonebook: Netra should say so.
            cases.append((heard, sorted(phonebook(rng, avoid=first)), None, said))
        else:
            cases.append((heard, sorted(phonebook(rng, around=target)), target, said))
    return cases


def real_cases(rng):
    cases = []
    with open(os.path.join(HERE, "real_mishearings.csv"), encoding="utf-8", newline="") as f:
        for row in csv.DictReader(f):
            target = contact_name(row["meant"], rng)
            book = phonebook(rng, around=target)
            cases.append(([row["heard"]], sorted(book), target, [row["meant"]]))
    return cases


def outcome_of(ranked, target, thresholds):
    decision, chosen = M.decide(ranked, *thresholds)
    if target is None:
        return {"call": "wrong call", "ask": "asked, wrong ones"}.get(decision, "correctly not found")
    same = any(M.name_tokens(c) == M.name_tokens(target) for c in chosen)
    if decision == "call":
        return "right call" if same else "wrong call"
    if decision == "ask":
        return "asked, right one offered" if same else "asked, wrong ones"
    return "not found"


OUTCOMES = ["right call", "asked, right one offered", "asked, wrong ones", "wrong call", "not found",
            "correctly not found"]


def evaluate(cases, scorer, thresholds):
    counts = {o: 0 for o in OUTCOMES}
    for heard, book, target, _ in cases:
        counts[outcome_of(M.rank(heard, book, scorer)[:4], target, thresholds)] += 1
    return {o: counts[o] / len(cases) for o in OUTCOMES}


def tune(cases, scorer):
    """Thresholds that get the most people right while keeping wrong calls rare."""
    ranked = [(M.rank(h, b, scorer)[:4], t) for h, b, t, _ in cases]
    best, best_value = None, float("-inf")
    for call in np.arange(0.5, 1.0001, 0.02):
        for margin in (0.0, 0.05, 0.1, 0.15, 0.2, 0.3):
            for ask in np.arange(0.1, min(call, 0.9) + 0.0001, 0.05):
                thresholds = (round(float(call), 2), round(float(ask), 2), margin)
                counts = {o: 0 for o in OUTCOMES}
                for r, target in ranked:
                    counts[outcome_of(r, target, thresholds)] += 1
                if counts["wrong call"] / len(ranked) > MAX_WRONG_CALLS:
                    continue
                value = sum(UTILITY[o] * c for o, c in counts.items()) / len(ranked)
                if value > best_value:
                    best, best_value = thresholds, value
    return best


def ambiguous_share(cases):
    """Calls that are ambiguous even when heard perfectly: two "Biru"s saved."""
    count = 0
    for _, book, target, said in cases:
        if target is None:
            continue
        same = [c for c in book if all(w in M.name_tokens(c) for w in said if w not in M.HONORIFICS)]
        count += len(same) > 1
    return count / len(cases)


# ── Output ───────────────────────────────────────────────────────────────────


def kotlin_array(values):
    return "doubleArrayOf(" + ", ".join(repr(float(v)) for v in values) + ")"


def write_kotlin(chosen, thresholds, trained_on):
    call, ask, margin = thresholds
    lines = [
        "package io.github.shikhasp.netra.feature.calls",
        "",
        "// Generated by ml/name_matching/train.py on " + trained_on + ". Do not edit by hand:",
        "// change the training and run it again.",
        "",
        "/** " + chosen.label + " trained to tell whether a heard word is a mishearing of a name. */",
        "internal object NameModelWeights {",
        '    const val DESCRIPTION = "' + chosen.label + '"',
        "",
        "    /** Feature means and scales from training, to standardise inputs. */",
        "    val MEAN = " + kotlin_array(chosen.mean),
        "    val SCALE = " + kotlin_array(chosen.scale),
        "",
        "    /** Dense layers, input to output. The last one is a sigmoid, the rest ReLU. */",
        "    val LAYERS: List<DenseLayer> = listOf(",
    ]
    # No trailing commas: the project's ktlint style leaves them off calls.
    for n, (weights, bias, activation) in enumerate(chosen.layers):
        lines.append("        DenseLayer(")
        lines.append("            weights = arrayOf(")
        rows = ["                " + kotlin_array(row) for row in weights]
        lines.append(",\n".join(rows))
        lines.append("            ),")
        lines.append("            bias = " + kotlin_array(bias) + ",")
        lines.append("            relu = " + ("true" if activation == "relu" else "false"))
        lines.append("        )" + ("," if n < len(chosen.layers) - 1 else ""))
    lines += [
        "    )",
        "",
        "    /** Call straight away at or above this score, if no one else is close. */",
        "    const val CALL_THRESHOLD = " + repr(round(call, 4)),
        "",
        "    /** How far ahead of the next contact the best one must be to call without asking. */",
        "    const val CALL_MARGIN = " + repr(round(margin, 4)),
        "",
        '    /** Below this, no one matches: "I couldn\'t find them in your contacts." */',
        "    const val ASK_THRESHOLD = " + repr(round(ask, 4)),
        "}",
        "",
    ]
    os.makedirs(os.path.dirname(KOTLIN_OUT), exist_ok=True)
    with open(KOTLIN_OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))


def write_vectors(chosen, rng):
    import json

    pairs = [("viru", "biru"), ("battery", "biru"), ("geeta", "gita"), ("sham", "shyam"),
             ("camel", "kamal"), ("", "biru"), ("a", "b"), ("shresta", "shrestha")]
    pairs += [(mishear(n, rng), n) for n in rng.sample(N.all_single_names, 30)]
    book = ["Biru Shrestha", "Biru Thapa", "Aama", "Gita Didi", "Ram Sir", "Shyam", "Sita Gurung",
            "Mamu", "Arjun Mama", "Didi"]
    phrases = [["viru"], ["biru", "thapa"], ["mom"], ["geeta"], ["ram"], ["sham"],
               ["sita", "didi"], ["battery"], ["biru", "at", "home"], ["mamu"], ["mama"], ["didi"]]
    data = {
        "features": [
            {"heard": h, "name": n, "features": F.features(h, n), "probability": chosen(h, n)}
            for h, n in pairs
        ],
        "contacts": [
            {"heard": p, "contact": c, "score": M.contact_score(p, c, chosen), "exact": M.is_exact(p, c)}
            for p in phrases for c in book
        ],
    }
    os.makedirs(os.path.dirname(VECTORS_OUT), exist_ok=True)
    with open(VECTORS_OUT, "w", encoding="utf-8", newline="\n") as f:
        json.dump(data, f, indent=1)
        f.write("\n")


def pct(x):
    return f"{100 * x:.1f}%"


def main():
    rng = random.Random(SEED)
    train_names, test_names = split_names(rng)
    print(f"{len(train_names)} training names, {len(test_names)} test names")

    train_pairs = make_pairs(train_names, rng)
    test_pairs = make_pairs(test_names, rng)
    x_train, y_train = to_xy(train_pairs)
    x_test, y_test = to_xy(test_pairs)
    print(f"{len(train_pairs)} training pairs, {len(test_pairs)} test pairs")

    scaler = StandardScaler().fit(x_train)
    xs_train, xs_test = scaler.transform(x_train), scaler.transform(x_test)
    candidates = {
        "Logistic regression": LogisticRegression(max_iter=2000, C=1.0),
        "Neural network (MLP, 16 hidden units)": MLPClassifier(
            hidden_layer_sizes=(16,), alpha=1e-3, max_iter=3000, random_state=SEED
        ),
        "Random forest": RandomForestClassifier(n_estimators=200, min_samples_leaf=3, random_state=SEED),
        "Gradient boosting": GradientBoostingClassifier(random_state=SEED),
    }
    pair_rows = []
    fitted = {}
    for label, model in candidates.items():
        model.fit(xs_train, y_train)
        p = model.predict_proba(xs_test)[:, 1]
        pair_rows.append((label, roc_auc_score(y_test, p), accuracy_score(y_test, p >= 0.5), log_loss(y_test, p)))
        fitted[label] = model
        print(f"{label}: AUC {pair_rows[-1][1]:.4f}")
    base = Baseline()
    bp = np.array([base(h, n) for h, n, _ in test_pairs])
    pair_rows.append((base.label, roc_auc_score(y_test, bp), accuracy_score(y_test, bp >= 0.85), float("nan")))

    # Only the two that the app can run with a few lines of maths are exported.
    exportable = [Exported(label, fitted[label], scaler) for label in list(candidates)[:2]]
    scorers = exportable + [base]

    validation = simulate(train_names, random.Random(SEED + 1), lambda w: mishear(w, rng), 600)
    test_sim = simulate(test_names, random.Random(SEED + 2), lambda w: mishear(w, rng), 1000)
    real = real_cases(random.Random(SEED + 3))

    results = []
    for scorer in scorers:
        thresholds = tune(validation, scorer)
        sim = evaluate(test_sim, scorer, thresholds)
        rl = evaluate(real, scorer, thresholds)
        results.append((scorer, thresholds, sim, rl))
        print(scorer.label, thresholds, "sim right call", pct(sim["right call"]), "wrong", pct(sim["wrong call"]),
              "| real right call", pct(rl["right call"]), "wrong", pct(rl["wrong call"]))

    def value(r):
        _, _, sim, _ = r
        return sim["right call"] + 0.6 * sim["asked, right one offered"]

    trained = [r for r in results if r[0] is not base]
    best = max(trained, key=value)
    # Prefer the simpler model unless the network is clearly better.
    logistic = trained[0]
    if value(best) - value(logistic) < 0.01:
        best = logistic
    chosen, thresholds = best[0], best[1]
    trained_on = datetime.date.today().isoformat()
    write_kotlin(chosen, thresholds, trained_on)
    write_vectors(chosen, random.Random(SEED + 4))
    write_results(pair_rows, results, chosen, thresholds, len(train_names), len(test_names),
                  len(train_pairs), len(test_pairs), len(test_sim), len(real), trained_on,
                  ambiguous_share(test_sim), fitted["Logistic regression"])
    print("Chose", chosen.label, thresholds)
    print("Wrote", os.path.relpath(KOTLIN_OUT, REPO), "and", os.path.relpath(VECTORS_OUT, REPO))


def write_results(pair_rows, results, chosen, thresholds, n_train, n_test, p_train, p_test, n_sim, n_real, day,
                  ambiguous, logistic):
    lines = [
        "# Name matcher results",
        "",
        f"Generated by `train.py` on {day}. {n_train} training names and {n_test} test names "
        f"(split by name, so test names are never seen in training); {p_train} training pairs, "
        f"{p_test} test pairs.",
        "",
        "## Pair classifier (is this heard word a mishearing of this name?)",
        "",
        "| Model | ROC AUC | Accuracy | Log loss |",
        "| --- | --- | --- | --- |",
    ]
    for label, auc, acc, ll in pair_rows:
        lines.append(f"| {label} | {auc:.3f} | {acc:.3f} | {'—' if ll != ll else f'{ll:.3f}'} |")
    lines += [
        "",
        "Random forest and gradient boosting are for comparison only: running them",
        "on the phone would need a tree runtime, and they don't do better.",
        "",
        "### What the logistic regression learned",
        "",
        "Weights on standardised features: positive means \"more likely the same name\".",
        "",
        "| Feature | Weight |",
        "| --- | --- |",
    ]
    weights = sorted(zip(F.FEATURE_NAMES, logistic.coef_[0]), key=lambda x: -abs(x[1]))
    lines += [f"| {name} | {w:+.2f} |" for name, w in weights]
    lines += [
        "",
        f"## Calling simulation ({PHONEBOOK_SIZE}-contact phonebooks)",
        "",
        "Thresholds tuned on separate validation phonebooks so that wrong calls stay",
        f"under {pct(MAX_WRONG_CALLS)}. {pct(ABSENT_SHARE)} of the simulated calls are for someone who",
        "isn't saved, where the right answer is \"not found\". "
        f"{pct(ambiguous)} are ambiguous even if heard perfectly (two contacts called",
        "Biru, say), where asking is the right answer.",
        "",
    ]
    for title, idx, n in (("Synthetic mishearings of unseen names", 2, n_sim),
                          ("Hand-written real-world mishearings (real_mishearings.csv)", 3, n_real)):
        lines += [f"### {title} ({n} calls)", "", "| Model | " + " | ".join(OUTCOMES) + " |",
                  "| --- |" + " --- |" * len(OUTCOMES)]
        for r in results:
            lines.append(f"| {r[0].label} | " + " | ".join(pct(r[idx][o]) for o in OUTCOMES) + " |")
        lines.append("")
    call, ask, margin = thresholds
    lines += [
        "## Chosen for the app",
        "",
        f"**{chosen.label}**, calling at a score of {call:.2f} or more when no other contact is within "
        f"{margin:.2f}, asking \"did you mean…?\" from {ask:.2f}, and otherwise saying the name "
        "wasn't found.",
        "",
    ]
    with open(RESULTS_OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))


if __name__ == "__main__":
    main()
