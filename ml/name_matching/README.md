# Contact-name matcher

When you say "call Biru", the speech recognizer often writes something else:
"call Viru", "call Billu", "call Beer". This folder trains the small model
Netra uses to work out which saved contact you meant.

It runs entirely on the phone, with no API: the model is trained here with
scikit-learn, and `train.py` writes its weights into the app
(`app/src/main/java/io/github/shikhasp/netra/feature/calls/NameModelWeights.kt`),
where a few lines of Kotlin run the same maths.

## How it works

1. **Features** (`features.py`). For a heard word and a saved name, twelve
   numbers describe how alike they sound: Jaro-Winkler and edit similarity
   on the spelling and on a phonetic key (aspirates dropped, sh/s and w/v
   merged), consonant-only similarity, letter-pair overlap, whether the first
   sounds are the same or easily confused (b/v/p/f), and so on.
2. **Training data** (`mishear.py`, `names.py`). About 270 Nepali first
   names, surnames, English names and relation words ("Aama", "Didi"). Each
   is misheard the way English recognizers mishear Nepali names (b↔v, an h
   dropped or added, Gita→Geeta, Ram→Rum, endings dropped, letters doubled)
   to make positive pairs. The same mishearings paired with other,
   similar-sounding names make the negatives. Names are split 80/20 before
   anything is generated, so the test names are never seen in training.
3. **Models**. Logistic regression, a small neural network (MLP, one hidden
   layer of 16), a random forest and gradient boosting, plus an untrained
   baseline (Jaro-Winkler on the phonetic key, what Netra used before).
4. **Calling simulation**. 100-contact phonebooks, a misheard "call <name>",
   and what Netra would do: call the right person, ask "did you mean…?",
   call the wrong person or find no one. 15% of the calls are for someone
   who isn't saved. The thresholds are tuned on separate validation
   phonebooks, with a wrong call counted as five times worse than a right one
   is good, and capped at 1%.
5. **Real-world check** (`real_mishearings.csv`). Mishearings of the kind
   the recognizer makes (including English words, like Kamal→"camel"),
   written by hand. They are never used for training. Add real ones from the
   phone's log (`adb logcat -s Netra`, lines starting `call:`) and run
   training again.

In the app, `ContactMatcher.kt` scores every contact against what was heard,
using every run of the heard words, ignoring "dai"/"didi"/"sir" when the
contact wasn't saved with them, and trying relation synonyms ("mom" for a
contact saved as "Aama").

The results, including which features the logistic regression relies on,
are in [results.md](results.md).

## Running it

From the `ml/` folder:

```bash
pip install -r name_matching/requirements.txt
python name_matching/train.py
```

It takes about a minute and rewrites `NameModelWeights.kt`,
`app/src/test/resources/name_model_vectors.json` (the Kotlin tests check the
app gives the same numbers as Python) and `results.md`. The tests for the
pure Python parts run in CI: `pytest tests -q`.
