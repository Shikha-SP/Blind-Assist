"""How well does "only answer my voice" tell people apart?

Each person reads the 20 commands in commands.txt into one recording, in a
quiet room, with a pause between commands. For each person in turn, their
three longest commands stand in for the setup sentences, and every other
command, from them and from everyone else, is checked against that voice
print with the same model and the same rules as the app
(app/src/main/assets/speaker.onnx, OwnerCheck.kt). The same is repeated with
street noise mixed in.

    python voice/speaker_check.py --data datasets/voice

Folders, inside --data:
    people/<name>/   one recording per person (at least two people)
    noise/           street noise, as for eval_voice.py (optional)
"""

import argparse
import os

import numpy as np

import eval_voice as ev

THRESHOLD = 0.5  # OwnerCheck.THRESHOLD
MIN_SPEECH_S = 0.7  # OwnerCheck.MIN_SPEECH_S
MODEL = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "speaker.onnx")


def speech_frames(samples):
    db = ev.levels_db(samples)
    if len(db) == 0:
        return np.zeros(0, bool)
    floor = np.sort(db)[len(db) // 10]
    if db.max() - floor < 12:
        return np.zeros(len(db), bool)
    return db > floor + 12


def speech_part(samples):
    sp = speech_frames(samples)
    idx = np.flatnonzero(sp)
    if len(idx) == 0:
        return samples
    a = max(0, idx[0] - 10) * 320
    b = min(len(sp), idx[-1] + 11) * 320
    return samples[a:b]


def speech_seconds(samples):
    return speech_frames(samples).sum() * 320 / ev.RATE


class Model:
    def __init__(self, path):
        import sherpa_onnx

        config = sherpa_onnx.SpeakerEmbeddingExtractorConfig(model=path, num_threads=2)
        self.ex = sherpa_onnx.SpeakerEmbeddingExtractor(config)

    def embed(self, samples):
        stream = self.ex.create_stream()
        stream.accept_waveform(ev.RATE, speech_part(samples).astype(np.float32) / 32768)
        stream.input_finished()
        e = np.array(self.ex.compute(stream))
        return e / (np.linalg.norm(e) + 1e-9)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--data", default="datasets/voice")
    parser.add_argument("--commands", default=os.path.join(os.path.dirname(__file__), "commands.txt"))
    parser.add_argument("--model", default=MODEL)
    args = parser.parse_args()

    commands = [c.strip() for c in open(args.commands, encoding="utf-8") if c.strip()]
    people_dir = os.path.join(args.data, "people")
    people = {}
    for name in sorted(os.listdir(people_dir)):
        files = ev.audio_files(os.path.join(people_dir, name))
        if not files:
            continue
        audio = ev.load(files[0])
        spans = ev.split_commands(audio, len(commands))
        if spans is None:
            print(f"  (skipping {name}: couldn't find the {len(commands)} commands)")
            continue
        people[name] = (audio, spans)
    if len(people) < 2:
        raise SystemExit("Need recordings from at least two people in people/<name>/.")

    noise_dir = os.path.join(args.data, "noise")
    noise_files = ev.audio_files(noise_dir) if os.path.isdir(noise_dir) else []
    noise = np.concatenate([ev.load(f) for f in noise_files]) if noise_files else None
    conditions = [("quiet", None)] + ([(f"{snr} dB", snr) for snr in (10, 5)] if noise is not None else [])

    model = Model(args.model)
    lines = ["# Only answer my voice: results\n",
             f"{len(people)} people, {len(commands)} commands each. Setup: each person's 3 longest commands. "
             f"Threshold {THRESHOLD}, commands under {MIN_SPEECH_S} s of speech let through unchecked.\n",
             "| Noise | Owner let through | Owner turned away | Others turned away | Others let through | Too short to check |",
             "| --- | --- | --- | --- | --- | --- |"]
    scores_out = {}
    for label, snr in conditions:
        clips = {}
        for name, (audio, spans) in people.items():
            heard = audio if snr is None else ev.mix(audio, noise, snr, spans)
            clips[name] = [heard[a:b] for a, b in spans]
        # Setup is always in the quiet, as the app asks for.
        prints = {}
        setup_idx = {}
        for name, (audio, spans) in people.items():
            quiet = [audio[a:b] for a, b in spans]
            longest = sorted(range(len(quiet)), key=lambda i: -speech_seconds(quiet[i]))[:3]
            setup_idx[name] = set(longest)
            e = np.mean([model.embed(quiet[i]) for i in longest], axis=0)
            prints[name] = e / np.linalg.norm(e)
        own_ok = own_bad = other_ok = other_bad = short = 0
        own_scores, other_scores = [], []
        for owner, print_ in prints.items():
            for name, cl in clips.items():
                for i, clip in enumerate(cl):
                    if name == owner and i in setup_idx[name]:
                        continue
                    if speech_seconds(clip) < MIN_SPEECH_S:
                        short += 1
                        continue
                    score = float(model.embed(clip) @ print_)
                    if name == owner:
                        own_scores.append(score)
                        own_ok += score >= THRESHOLD
                        own_bad += score < THRESHOLD
                    else:
                        other_scores.append(score)
                        other_ok += score < THRESHOLD
                        other_bad += score >= THRESHOLD
        pct = lambda a, b: f"{a}/{a + b} ({100 * a / max(1, a + b):.0f}%)"
        lines.append(f"| {label} | {pct(own_ok, own_bad)} | {pct(own_bad, own_ok)} | "
                     f"{pct(other_ok, other_bad)} | {pct(other_bad, other_ok)} | {short} |")
        scores_out[label] = (own_scores, other_scores)
        print(lines[-1])

    lines.append("\nScores (cosine similarity to the owner's voice print):\n")
    for label, (own, other) in scores_out.items():
        if own and other:
            best = min(np.linspace(0, 1, 101), key=lambda t: abs(np.mean(np.array(own) < t) - np.mean(np.array(other) >= t)))
            eer = (np.mean(np.array(own) < best) + np.mean(np.array(other) >= best)) / 2
            lines.append(f"- {label}: owner median {np.median(own):.2f} (lowest {min(own):.2f}), "
                         f"others median {np.median(other):.2f} (highest {max(other):.2f}); "
                         f"equal error rate {100 * eer:.1f}% at threshold {best:.2f}")
    out = os.path.join(args.data, "out")
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "speaker_results.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print("\n".join(lines[-len(scores_out):]))
    print(f"\nWrote {os.path.join(out, 'speaker_results.md')}")


if __name__ == "__main__":
    main()
