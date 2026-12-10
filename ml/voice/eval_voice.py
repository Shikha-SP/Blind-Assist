"""How well is Netra heard in noise, with and without cleaning?

Takes one quiet recording of the commands in commands.txt (said in order,
with a pause of 2-3 seconds between them), some recordings of street noise
with no talking, and optionally a recording of the same commands said on a
real street. Mixes the quiet commands with the street noise at a few
loudness levels, cleans each version three ways (nothing, Netra's own
NoiseCleaner, RNNoise), has Whisper write down what it heard, and reports
the word error rate and how many commands came out exactly right.

Whisper stands in for the phone's Google recogniser, which can't be run on
a laptop. The numbers compare the cleaners with each other; they are not
the phone's own accuracy.

    python voice/eval_voice.py --data datasets/voice
"""

import argparse
import json
import os
import re
import time

import numpy as np

import noise_cleaner
import rnnoise_clean

RATE = 16000
SNRS = [10, 5, 0]
CLEANERS = ["none", "netra", "rnnoise"]
NUMBERS = {"0": "zero", "1": "one", "2": "two", "3": "three", "4": "four", "5": "five",
           "6": "six", "7": "seven", "8": "eight", "9": "nine", "10": "ten"}


def load(path):
    from faster_whisper import decode_audio

    audio = decode_audio(path, sampling_rate=RATE)
    return np.clip(audio * 32767, -32768, 32767).astype(np.int16)


def audio_files(folder):
    exts = (".wav", ".m4a", ".mp3", ".aac", ".ogg", ".flac", ".mp4", ".3gp", ".amr")
    return sorted(os.path.join(folder, f) for f in os.listdir(folder) if f.lower().endswith(exts))


def normalise(text):
    text = text.lower().replace("-", " ")
    text = re.sub(r"[^a-z0-9' ]", " ", text)
    words = [NUMBERS.get(w, w) for w in text.split()]
    return " ".join(w for w in words if w not in ("um", "uh"))


def levels_db(samples, block=320):
    n = len(samples) // block
    frames = samples[: n * block].astype(np.float64).reshape(n, block)
    return 10 * np.log10(np.mean(frames ** 2, axis=1) + 1e-9)


def split_commands(samples, expected):
    """Finds the spoken commands by their loudness. Returns (start, end) sample pairs."""
    db = levels_db(samples)
    floor = np.percentile(db, 10)
    loud = db > floor + 12
    spans, start, quiet = [], None, 0
    for i, on in enumerate(loud):
        if on:
            if start is None:
                start = i
            quiet = 0
        elif start is not None:
            quiet += 1
            if quiet >= 40:  # 0.8 s of quiet ends a command
                spans.append((start, i - quiet + 1))
                start, quiet = None, 0
    if start is not None:
        spans.append((start, len(loud)))
    spans = [s for s in spans if s[1] - s[0] >= 10]  # drop clicks under 0.2 s
    pad = 15  # 0.3 s either side
    spans = [(max(0, a - pad) * 320, min(len(loud), b + pad) * 320) for a, b in spans]
    if len(spans) != expected:
        print(f"! Found {len(spans)} commands in the quiet recording, expected {expected}.")
        print("  Per-command results are skipped; whole-recording results are still given.")
        return None
    return spans


def speech_power(samples, spans):
    if spans:
        parts = np.concatenate([samples[a:b] for a, b in spans]).astype(np.float64)
    else:
        parts = samples.astype(np.float64)
    return np.mean(parts ** 2)


def mix(speech, noise, snr_db, spans):
    reps = int(np.ceil(len(speech) / len(noise)))
    bed = np.tile(noise, reps)[: len(speech)].astype(np.float64)
    target = speech_power(speech, spans) / (10 ** (snr_db / 10))
    bed *= np.sqrt(target / (np.mean(bed ** 2) + 1e-9))
    out = speech.astype(np.float64) + bed
    peak = np.max(np.abs(out))
    if peak > 32767:
        out *= 32767 / peak
    return out.astype(np.int16)


def cleaned(samples, how):
    if how == "netra":
        return noise_cleaner.clean(samples)
    if how == "rnnoise":
        return rnnoise_clean.clean(samples)
    return samples


class Listener:
    def __init__(self, model):
        from faster_whisper import WhisperModel

        try:
            self.model = WhisperModel(model, device="cuda", compute_type="float16")
            print(f"Whisper {model} on the GPU")
        except Exception:
            self.model = WhisperModel(model, device="cpu", compute_type="int8")
            print(f"Whisper {model} on the CPU")

    def hear(self, samples):
        audio = samples.astype(np.float32) / 32768
        segments, _ = self.model.transcribe(audio, language="en", beam_size=5,
                                            condition_on_previous_text=False)
        return " ".join(s.text.strip() for s in segments)


def score(listener, samples, commands, spans):
    import jiwer

    whole = normalise(listener.hear(samples))
    result = {"whole_wer": jiwer.wer(normalise(" ".join(commands)), whole) if whole else 1.0,
              "whole_heard": whole}
    if spans:
        right, errors, heard = 0, [], []
        for (a, b), command in zip(spans, commands):
            text = normalise(listener.hear(samples[a:b]))
            truth = normalise(command)
            heard.append(text)
            errors.append(jiwer.wer(truth, text) if text else 1.0)
            right += text == truth
        result.update(right=right, wer=float(np.mean(errors)), heard=heard)
    return result


def save_wav(path, samples):
    import soundfile

    soundfile.write(path, samples, RATE)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--data", default="datasets/voice",
                        help="folder with quiet/, noise/ and optionally street/")
    parser.add_argument("--commands", default=os.path.join(os.path.dirname(__file__), "commands.txt"))
    parser.add_argument("--model", default="small.en", help="Whisper model size")
    args = parser.parse_args()

    commands = [c.strip() for c in open(args.commands, encoding="utf-8") if c.strip()]
    quiet_files = audio_files(os.path.join(args.data, "quiet"))
    noise_files = audio_files(os.path.join(args.data, "noise"))
    street_dir = os.path.join(args.data, "street")
    street_files = audio_files(street_dir) if os.path.isdir(street_dir) else []
    if len(quiet_files) != 1 or not noise_files:
        raise SystemExit("Need exactly one recording in quiet/ and at least one in noise/.")

    out_dir = os.path.join(args.data, "out")
    os.makedirs(out_dir, exist_ok=True)
    speech = load(quiet_files[0])
    noise = np.concatenate([load(f) for f in noise_files])
    spans = split_commands(speech, len(commands))
    listener = Listener(args.model)

    rows = []
    conditions = [("quiet", speech)] + [(f"{snr} dB", mix(speech, noise, snr, spans)) for snr in SNRS]
    for name, samples in conditions:
        for how in CLEANERS:
            if name == "quiet" and how != "none":
                continue
            t = time.time()
            audio = cleaned(samples, how)
            clean_s = time.time() - t
            save_wav(os.path.join(out_dir, f"{name.replace(' ', '')}_{how}.wav"), audio)
            r = score(listener, audio, commands, spans)
            r.update(condition=name, cleaner=how, clean_seconds=clean_s,
                     audio_seconds=len(audio) / RATE)
            rows.append(r)
            print(f"{name:>6} {how:>8}: " + (f"{r['right']}/{len(commands)} right, " if spans else "")
                  + f"WER {r['whole_wer']:.1%}")
    for path in street_files:
        street = load(path)
        for how in CLEANERS:
            audio = cleaned(street, how)
            save_wav(os.path.join(out_dir, f"street_{how}.wav"), audio)
            r = score(listener, audio, commands, None)
            r.update(condition="real street", cleaner=how)
            rows.append(r)
            print(f"street {how:>8}: WER {r['whole_wer']:.1%}")

    with open(os.path.join(out_dir, "results.json"), "w") as f:
        json.dump(rows, f, indent=1)
    write_report(rows, commands, spans, os.path.join(out_dir, "results.md"), args.model)
    print(f"\nWrote {os.path.join(out_dir, 'results.md')}")


def write_report(rows, commands, spans, path, model):
    lines = [f"# Voice in noise: results\n",
             f"Recogniser: Whisper {model}. {len(commands)} commands. "
             "WER = word error rate (lower is better).\n"]
    head = "| Noise | Cleaner | " + ("Commands right | Command WER | " if spans else "") + "Whole-recording WER |"
    lines += [head, "|" + " --- |" * (head.count("|") - 1)]
    for r in rows:
        cells = [r["condition"], r["cleaner"]]
        if spans:
            cells += [f"{r['right']}/{len(commands)}" if "right" in r else "—",
                      f"{r['wer']:.1%}" if "wer" in r else "—"]
        cells.append(f"{r['whole_wer']:.1%}")
        lines.append("| " + " | ".join(cells) + " |")
    speed = [r for r in rows if r.get("clean_seconds") and r["cleaner"] != "none"]
    if speed:
        lines.append("\nCleaning speed on this computer (seconds of work per second of audio):\n")
        for how in ("netra", "rnnoise"):
            s = [r["clean_seconds"] / r["audio_seconds"] for r in speed if r["cleaner"] == how]
            if s:
                lines.append(f"- {how}: {np.mean(s):.3f}")
    if spans:
        lines.append("\n## What was heard, per command\n")
        for r in rows:
            if "heard" in r:
                lines.append(f"### {r['condition']}, {r['cleaner']}\n")
                for truth, text in zip(commands, r["heard"]):
                    mark = "✓" if normalise(truth) == text else "✗"
                    lines.append(f"- {mark} {truth} → {text}")
                lines.append("")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
