"""Unit tests for name_matching/features.py and matcher.py (pure Python)."""

import json
import os
import sys

HERE = os.path.dirname(__file__)
sys.path.insert(0, os.path.join(HERE, "..", "name_matching"))

import features as F  # noqa: E402
import matcher as M  # noqa: E402

VECTORS = os.path.join(HERE, "..", "..", "app", "src", "test", "resources", "name_model_vectors.json")


def test_phonetic_key_merges_spellings_that_sound_the_same():
    assert F.phonetic_key("Bheeru") == F.phonetic_key("biru")
    assert F.phonetic_key("Shrestha") == F.phonetic_key("sresta")
    assert F.phonetic_key("Aama") == "ama"


def test_jaro_winkler_matches_known_values():
    assert F.jaro_winkler("biru", "biru") == 1.0
    assert abs(F.jaro_winkler("biru", "viru") - 0.8333333333333334) < 1e-12
    assert F.jaro_winkler("", "biru") == 0.0


def test_edit_similarity():
    assert F.edit_similarity("biru", "viru") == 0.75
    assert F.edit_similarity("", "") == 1.0


def test_feature_vector_has_one_value_per_name():
    assert len(F.features("viru", "biru")) == len(F.FEATURE_NAMES)


def test_features_still_match_what_the_app_was_tested_against():
    # The Kotlin tests compare the app's features with these vectors, so a
    # change here without retraining would break the app's model.
    with open(VECTORS, encoding="utf-8") as f:
        data = json.load(f)
    for row in data["features"]:
        got = F.features(row["heard"], row["name"])
        assert all(abs(a - b) < 1e-12 for a, b in zip(got, row["features"])), row


def exact(heard, name):
    return 1.0 if F.phonetic_key(heard) == F.phonetic_key(name) else 0.0


def test_contact_names_become_words():
    assert M.name_tokens("Biru Dai 2 🙂") == ["biru", "dai"]


def test_full_name_beats_first_name_only():
    ranked = M.rank(["biru", "thapa"], ["Biru Shrestha", "Biru Thapa"], exact)
    assert ranked[0][1] == "Biru Thapa"
    assert ranked[0][0] > ranked[1][0]


def test_honorific_doesnt_hide_the_name():
    assert M.contact_score(["biru", "dai"], "Biru", exact) > 0.95
    sita = M.contact_score(["sita", "didi"], "Sita Gurung", exact)
    gita = M.contact_score(["sita", "didi"], "Gita Didi", exact)
    assert sita > gita


def test_relation_words_find_each_other():
    assert M.contact_score(["mom"], "Aama", exact) > 0.9


def test_decide():
    assert M.decide([(0.99, "Biru", False), (0.2, "Ram", False)], 0.9, 0.35, 0.05) == ("call", ["Biru"])
    assert M.decide([(0.99, "Biru A", True), (0.99, "Biru B", True)], 0.9, 0.35, 0.05)[0] == "ask"
    assert M.decide([(0.2, "Ram", False)], 0.9, 0.35, 0.05) == ("not_found", [])


def test_an_exact_name_is_called_even_when_another_is_close():
    ranked = [(0.998, "Mamu", True), (0.986, "Arjun Mama", False)]
    assert M.decide(ranked, 0.9, 0.35, 0.05) == ("call", ["Mamu"])


def test_exact_means_the_name_not_the_relation_word():
    assert M.is_exact(["mamu"], "Mamu")
    assert M.is_exact(["biru", "dai"], "Biru Shrestha")
    assert not M.is_exact(["mama"], "Arjun Mama")
    assert M.is_exact(["didi"], "Didi")
    assert not M.is_exact(["didi"], "Gita Didi")


def test_a_relation_word_alone_is_only_a_hint_for_a_named_contact():
    assert M.contact_score(["mama"], "Arjun Mama", exact) < M.contact_score(["mama"], "Mama", exact)
