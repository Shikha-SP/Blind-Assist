# Voice in noise, and whose voice it is

Two measurements:

- `eval_voice.py`: how well Netra's spoken commands are understood in
  street noise, with no cleaning, with the app's own `NoiseCleaner`
  (`noise_cleaner.py` is a Python copy of it) and with RNNoise, a small
  neural noise remover.
- `speaker_check.py`: how well "only answer my voice" tells the owner from
  other people, with the same speaker model as the app
  (`app/src/main/assets/speaker.onnx`, CAM++ from 3D-Speaker) and the same
  rules (`OwnerCheck.kt`).

## Recordings

Put these in `ml/datasets/voice/` (not committed):

- `quiet/` — one recording, in a quiet room, of the 20 commands in
  `commands.txt`, in order, with a pause of 2–3 seconds between them.
- `noise/` — one or more recordings of street noise with nobody talking to
  the phone (traffic, horns, people), a couple of minutes in all.
- `street/` (optional) — the same 20 commands, in order, said on a busy
  street, holding the phone as you would when using Netra.
- `people/<name>/` — for `speaker_check.py`: one recording per person of
  the 20 commands, read like the quiet one. At least two people; the more
  the better.

Any format the phone's voice recorder makes (m4a, mp3, wav) works.

## Run

In WSL:

    cd /mnt/c/Users/ACER/AndroidStudioProjects/BlindAssist/ml
    conda activate netra
    pip install -r voice/requirements.txt
    python voice/eval_voice.py --data datasets/voice
    python voice/speaker_check.py --data datasets/voice

They write `datasets/voice/out/results.md` and `speaker_results.md`, plus
every cleaned version as a wav to listen to.

Whisper stands in for the phone's Google recogniser, so the numbers compare
the cleaners with each other rather than giving the phone's own accuracy.
