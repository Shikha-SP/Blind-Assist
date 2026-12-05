"""Trains Netra's Nepali banknote recogniser and exports it for the phone.

    python currency/train_currency.py --roboflow DATA/roboflow --mine DATA/my_photos --out currency_model

Inputs (folders of images, one folder per note):
  --roboflow  the Roboflow "money detection" export in Folder Structure format:
              train/<note>/*.jpg, valid/<note>/*.jpg, test/<note>/*.jpg
  --mine      your own photos: my_photos/<note>/*.jpg, with folders named
              5, 10, 20, 50, 100, 500, 1000 and none

What it does:
  1. Every image is cropped to its centre square and scaled to 224 x 224, exactly
     as the app does with camera frames.
  2. Your photos are split in half (per note, fixed seed): one half trains, the
     other half is never seen in training and is the real-world test.
  3. MobileNetV3-Small, pretrained on ImageNet, gets a new final layer for the
     eight classes. The new layer is trained first, then the top of the network
     is fine-tuned. Rotation, zoom, brightness and contrast are varied randomly,
     since a note can be held any way up in any light.
  4. Accuracy per note, a confusion matrix, and how often the app would speak
     (and be right) at its confidence threshold, on Roboflow's test split and on
     your held-out photos.
  5. Exports currency.tflite (about 2 MB) and currency_labels.txt, and checks the
     TFLite file gives the same answers as the Keras model.
"""

import argparse
import datetime
import json
import os
import random
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from labels import LABELS, label_for, read_classes_csv  # noqa: E402

IMAGE_SIZE = 224
THRESHOLD = 0.85  # the app only speaks above this (NoteVoter.THRESHOLD)
SEED = 42
IMAGE_EXTENSIONS = (".jpg", ".jpeg", ".png", ".webp", ".bmp")


# ── Data ─────────────────────────────────────────────────────────────────────


def resolve_root(folder, wanted):
    """The folder that actually holds `wanted`: unzipping often adds a level
    ("my_photos/my_photos/5/..."), so single wrapping folders are stepped into."""
    if not folder or not os.path.isdir(folder):
        return folder
    for _ in range(3):
        entries = [e for e in os.listdir(folder) if not e.startswith((".", "__"))]
        dirs = [e for e in entries if os.path.isdir(os.path.join(folder, e))]
        if any(wanted(d) for d in dirs) or len(dirs) != 1:
            return folder
        folder = os.path.join(folder, dirs[0])
    return folder


def images_in(folder):
    """[(path, label)] for every image under folder/<note>/, or listed in folder/_classes.csv."""
    found = []
    listing = os.path.join(folder or "", "_classes.csv")
    if folder and os.path.isfile(listing):
        return [(os.path.join(folder, name), label) for name, label in read_classes_csv(listing)]
    folder = resolve_root(folder, lambda d: label_for(d) is not None)
    if not folder or not os.path.isdir(folder):
        return found
    for name in sorted(os.listdir(folder)):
        sub = os.path.join(folder, name)
        if not os.path.isdir(sub):
            continue
        label = label_for(name)
        if label is None:
            print(f"  skipping folder '{name}': not a note I know")
            continue
        for root, _, files in os.walk(sub):
            for f in sorted(files):
                if f.lower().endswith(IMAGE_EXTENSIONS):
                    found.append((os.path.join(root, f), label))
    return found


def split_mine(items, rng):
    """Three quarters of each note's photos for training, a quarter held out for testing.

    A note with only a handful of photos (a new design found online, say)
    keeps most of them for training and holds back a quarter, at least one.

    The split is by file name, not at random: photos cut from a video are
    numbered in order, and neighbouring frames are near copies of each other.
    Holding back the end of each video keeps the test honest.
    """
    by_label = {}
    for item in items:
        by_label.setdefault(item[1], []).append(item)
    train, test = [], []
    for label, group in sorted(by_label.items()):
        group = sorted(group)
        cut = len(group) * 3 // 4 if len(group) >= 20 else len(group) - max(1, len(group) // 4)
        train += group[:cut]
        test += group[cut:]
    return train, test


def counts(items):
    out = {label: 0 for label in LABELS}
    for _, label in items:
        out[label] += 1
    return out


# ── TensorFlow parts ─────────────────────────────────────────────────────────


def load_image(tf, path):
    """Centre square, 224 x 224, RGB 0-255: the same as CurrencyClassifier.kt."""
    data = tf.io.read_file(path)
    image = tf.io.decode_image(data, channels=3, expand_animations=False)
    shape = tf.shape(image)
    side = tf.minimum(shape[0], shape[1])
    top = (shape[0] - side) // 2
    left = (shape[1] - side) // 2
    image = tf.image.crop_to_bounding_box(image, top, left, side, side)
    image = tf.image.resize(image, (IMAGE_SIZE, IMAGE_SIZE), antialias=True)
    return tf.cast(image, tf.float32)


def dataset(tf, items, batch, shuffle, augment=None):
    paths = [p for p, _ in items]
    labels = [LABELS.index(label) for _, label in items]
    ds = tf.data.Dataset.from_tensor_slices((paths, labels))
    if shuffle:
        ds = ds.shuffle(len(paths), seed=SEED, reshuffle_each_iteration=True)
    ds = ds.map(lambda p, y: (load_image(tf, p), y), num_parallel_calls=tf.data.AUTOTUNE)
    if augment is not None:
        ds = ds.map(lambda x, y: (dull_colours(tf, x), y), num_parallel_calls=tf.data.AUTOTUNE)
    ds = ds.batch(batch)
    if augment is not None:
        # In the data pipeline, not the model, so none of it ends up in the
        # exported file (TFLite has no random-rotation op).
        ds = ds.map(lambda x, y: (augment(x, training=True), y), num_parallel_calls=tf.data.AUTOTUNE)
    return ds.prefetch(tf.data.AUTOTUNE)


def dull_colours(tf, image):
    """Randomly less (or slightly more) colourful, one image at a time.

    Roboflow's photos had their colours boosted, and a phone camera's frames
    are much duller, so a Rs 5 looked like a Rs 20 to the first model. The
    hue is left alone: colour is how a 5 and a 20 are told apart.
    """
    image = tf.image.random_saturation(image / 255.0, 0.45, 1.15)
    return tf.clip_by_value(image, 0.0, 1.0) * 255.0


def build_augment(tf):
    """A note can be held any way up, near or far, in any light."""
    keras = tf.keras
    return keras.Sequential(
        [
            keras.layers.RandomRotation(0.5, fill_mode="reflect"),  # any way up
            # Zooming in up to 60% shows only part of the note, as when it
            # is held close: someone who can't see it can't frame it either.
            keras.layers.RandomZoom((-0.6, 0.25)),
            keras.layers.RandomTranslation(0.1, 0.1, fill_mode="reflect"),
            keras.layers.RandomBrightness(0.3, value_range=(0, 255)),
            keras.layers.RandomContrast(0.3),
        ],
        name="augment",
    )


def build_model(tf, pretrained):
    keras = tf.keras
    inputs = keras.Input((IMAGE_SIZE, IMAGE_SIZE, 3))
    base = keras.applications.MobileNetV3Small(
        input_shape=(IMAGE_SIZE, IMAGE_SIZE, 3),
        include_top=False,
        weights="imagenet" if pretrained else None,
        include_preprocessing=True,  # takes 0-255 pixels, like the app sends
        pooling="avg",
    )
    base.trainable = False
    x = base(inputs, training=False)
    x = keras.layers.Dropout(0.3)(x)
    outputs = keras.layers.Dense(len(LABELS), activation="softmax")(x)
    return keras.Model(inputs, outputs), base


def class_weights(items):
    c = counts(items)
    total = sum(c.values())
    return {LABELS.index(label): total / (len(LABELS) * n) for label, n in c.items() if n > 0}


def predict(model_fn, tf, items, batch=32):
    probs = []
    for x, _ in dataset(tf, items, batch, shuffle=False):
        probs.append(model_fn(x))
    return np.concatenate(probs) if probs else np.zeros((0, len(LABELS)))


def report(name, items, probs):
    """Accuracy, per-note recall, confusion matrix and what the app would say."""
    if not items:
        return {"name": name, "count": 0}
    truth = np.array([LABELS.index(label) for _, label in items])
    guess = probs.argmax(axis=1)
    conf = probs.max(axis=1)
    matrix = np.zeros((len(LABELS), len(LABELS)), dtype=int)
    for t, g in zip(truth, guess):
        matrix[t, g] += 1
    none = LABELS.index("none")
    spoken = (conf >= THRESHOLD) & (guess != none)
    is_note = truth != none
    return {
        "name": name,
        "count": int(len(items)),
        "accuracy": float((truth == guess).mean()),
        "per_note": {
            LABELS[i]: float(matrix[i, i] / matrix[i].sum()) for i in range(len(LABELS)) if matrix[i].sum() > 0
        },
        "matrix": matrix.tolist(),
        # Of the notes shown, how many the app would name, and how many of those were right.
        "spoken_share": float(spoken[is_note].mean()) if is_note.any() else None,
        "spoken_right": float((guess[spoken & is_note] == truth[spoken & is_note]).mean())
        if (spoken & is_note).any()
        else None,
        # Of the non-notes, how many the app would wrongly call a note.
        "false_alarms": float(spoken[~is_note].mean()) if (~is_note).any() else None,
    }


def write_results(path, reports, counts_table, args, tflite_parity):
    def pct(x):
        return "—" if x is None else f"{100 * x:.1f}%"

    lines = [
        "# Currency recogniser results",
        "",
        f"Trained {datetime.date.today().isoformat()} by `train_currency.py`: MobileNetV3-Small "
        f"({'ImageNet weights' if not args.smoke else 'random weights, smoke test'}), "
        f"{IMAGE_SIZE} x {IMAGE_SIZE}, threshold {THRESHOLD}.",
        "",
        "## Data",
        "",
        "| Note | " + " | ".join(counts_table) + " |",
        "| --- |" + " --- |" * len(counts_table),
    ]
    for label in LABELS:
        lines.append(f"| {label} | " + " | ".join(str(counts_table[k][label]) for k in counts_table) + " |")
    for r in reports:
        if not r["count"]:
            continue
        lines += [
            "",
            f"## {r['name']} ({r['count']} images)",
            "",
            f"Accuracy {pct(r['accuracy'])}. The app would name {pct(r['spoken_share'])} of the notes, "
            f"and be right {pct(r['spoken_right'])} of those times. "
            f"Non-notes wrongly named: {pct(r['false_alarms'])}.",
            "",
            "| Note | Recognised |",
            "| --- | --- |",
        ]
        lines += [f"| {k} | {pct(v)} |" for k, v in r["per_note"].items()]
        lines += ["", "Confusion matrix (rows: true note, columns: predicted):", "",
                  "| | " + " | ".join(LABELS) + " |", "| --- |" + " --- |" * len(LABELS)]
        for i, row in enumerate(r["matrix"]):
            lines.append(f"| {LABELS[i]} | " + " | ".join(str(v) for v in row) + " |")
    lines += ["", f"TFLite and Keras agree on {pct(tflite_parity)} of your held-out photos.", ""]
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--roboflow", help="Roboflow export (Folder Structure)")
    parser.add_argument("--mine", help="your own photos, one folder per note")
    parser.add_argument("--out", default="currency_model")
    parser.add_argument("--epochs", type=int, default=12, help="per phase")
    parser.add_argument("--batch", type=int, default=32)
    parser.add_argument("--repeat-mine", type=int, default=3, help="show your photos this many times per epoch")
    parser.add_argument("--smoke", action="store_true", help="random weights, one epoch: checks the pipeline only")
    args = parser.parse_args()

    import tensorflow as tf

    tf.keras.utils.set_random_seed(SEED)
    rng = random.Random(SEED)
    os.makedirs(args.out, exist_ok=True)

    rf = resolve_root(args.roboflow, lambda d: d in ("train", "valid", "test"))
    rf_train = images_in(os.path.join(rf, "train")) if rf else []
    rf_valid = images_in(os.path.join(rf, "valid")) if rf else []
    rf_test = images_in(os.path.join(rf, "test")) if rf else []
    mine_train, mine_test = split_mine(images_in(args.mine), rng)
    # A fifth of your training half checks progress during training too.
    rng.shuffle(mine_train)
    cut = len(mine_train) // 5
    mine_valid, mine_train = mine_train[:cut], mine_train[cut:]

    train = rf_train + mine_train * args.repeat_mine
    valid = rf_valid + mine_valid
    if not train:
        sys.exit("No training images found. Check --roboflow and --mine.")
    if not valid:
        rng.shuffle(train)
        cut = max(1, len(train) // 10)
        valid, train = train[:cut], train[cut:]
    table = {
        "Roboflow train": counts(rf_train),
        "Roboflow valid": counts(rf_valid),
        "Roboflow test": counts(rf_test),
        "Your photos, training": counts(mine_train + mine_valid),
        "Your photos, held out": counts(mine_test),
    }
    print(json.dumps(table, indent=1))
    if counts(mine_train)["none"] + counts(rf_train)["none"] == 0:
        print("WARNING: no 'none' photos: the app may name a note when there isn't one.")

    model, base = build_model(tf, pretrained=not args.smoke)
    epochs = 1 if args.smoke else args.epochs
    weights = class_weights(train)
    train_ds = dataset(tf, train, args.batch, shuffle=True, augment=build_augment(tf))
    valid_ds = dataset(tf, valid, args.batch, shuffle=False)
    stop = tf.keras.callbacks.EarlyStopping(monitor="val_accuracy", patience=4, restore_best_weights=True)

    # 1. Only the new last layer learns.
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-3), loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    model.fit(train_ds, validation_data=valid_ds, epochs=epochs, class_weight=weights, callbacks=[stop])

    # 2. The top of the pretrained network adapts to banknotes too. Batch norm
    # layers stay frozen, as usual when fine-tuning on a small dataset.
    base.trainable = True
    for layer in base.layers[: -40]:
        layer.trainable = False
    for layer in base.layers:
        if isinstance(layer, tf.keras.layers.BatchNormalization):
            layer.trainable = False
    model.compile(optimizer=tf.keras.optimizers.Adam(1e-4), loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    model.fit(train_ds, validation_data=valid_ds, epochs=epochs, class_weight=weights, callbacks=[stop])

    keras_fn = lambda x: model(x, training=False).numpy()  # noqa: E731
    reports = [
        report("Roboflow test split", rf_test, predict(keras_fn, tf, rf_test)),
        report("Your held-out photos (the real test)", mine_test, predict(keras_fn, tf, mine_test)),
    ]

    # Export for the phone. Via a SavedModel, which works with Keras 3.
    saved = os.path.join(args.out, "saved_model")
    model.export(saved)
    converter = tf.lite.TFLiteConverter.from_saved_model(saved)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]  # 8-bit weights: about a quarter of the size
    tflite_path = os.path.join(args.out, "currency.tflite")
    with open(tflite_path, "wb") as f:
        f.write(converter.convert())
    with open(os.path.join(args.out, "currency_labels.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(LABELS) + "\n")

    # The phone runs the TFLite file, so check it answers like the Keras model.
    try:
        from ai_edge_litert.interpreter import Interpreter  # LiteRT, the same runtime as the phone
    except ImportError:
        Interpreter = tf.lite.Interpreter
    interpreter = Interpreter(model_path=tflite_path)
    interpreter.allocate_tensors()
    inp = interpreter.get_input_details()[0]
    out = interpreter.get_output_details()[0]

    def tflite_fn(x):
        rows = []
        for image in x.numpy():
            interpreter.set_tensor(inp["index"], image[None].astype(np.float32))
            interpreter.invoke()
            rows.append(interpreter.get_tensor(out["index"])[0])
        return np.array(rows)

    check = mine_test or rf_test or valid
    check = check[:200]
    parity = float((predict(keras_fn, tf, check).argmax(1) == predict(tflite_fn, tf, check).argmax(1)).mean()) if check else None

    write_results(os.path.join(args.out, "results.md"), reports, table, args, parity)
    print(open(os.path.join(args.out, "results.md"), encoding="utf-8").read())
    print(f"Copy {tflite_path} and currency_labels.txt into app/src/main/assets/")


if __name__ == "__main__":
    main()
