# Banknote recogniser

Netra's Money tool says which Nepali note is in front of the camera. This
folder trains the model it uses: a small image classifier (MobileNetV3-Small)
fine-tuned on Nepali banknotes, exported to a 1–2 MB `currency.tflite` that
runs offline on the phone.

Classes: `5`, `10`, `20`, `50`, `100`, `500`, `1000` and `none` (no note,
so the app doesn't name one when there isn't one).

## 1. The public dataset

Roboflow's [Nepali "money detection"](https://universe.roboflow.com/nepali-currency/money-detection-n8ebh)
set: about 9,700 images of the seven notes, CC BY 4.0.

1. Sign in to Roboflow (free) and open the link.
2. **Download Dataset** → download the ZIP. Either **Folder Structure** or
   the classification CSV export works: in the CSV one, each of `train`, `valid`
   and `test` holds the pictures plus a `_classes.csv` saying which note each is.
3. Rename it `roboflow.zip`.

## 2. Your own photos (the important part)

Nepal Rastra Bank put new Rs 1,000, Rs 100 and Rs 50 designs into circulation
in 2025–26 (the new Rs 1,000 is a different colour), and no public dataset has
them. Your photos also become the honest test: half of them are never used in
training.

Make a folder `my_photos` with eight folders inside:

```
my_photos/
  5/  10/  20/  50/  100/  500/  1000/  none/
```

For each note, about **60 photos** with your phone camera, mixing:

* front and back, and the old and new designs you can get;
* held in a hand, on a table, on your lap;
* daylight, indoor light, dim light;
* flat, folded in half, a bit crumpled, partly covered by a thumb;
* close (filling the screen) and at arm's length;
* any way up.

For `none`, about **100 photos** of things that aren't notes: empty hands,
tables, a wallet, receipts, a phone screen, clothes, the floor. Without them
the model always picks a note.

Zip the `my_photos` folder as `my_photos.zip`.

## 3. Train on Google Colab

1. Put `roboflow.zip` and `my_photos.zip` in a folder called `Netra` in your
   Google Drive.
2. Open [train_colab.ipynb in Colab](https://colab.research.google.com/github/Shikha-SP/Blind-Assist/blob/ui-redesign/ml/currency/train_colab.ipynb).
3. **Runtime → Change runtime type → T4 GPU**, then **Runtime → Run all**.

About 20 minutes later you get `currency.tflite`, `currency_labels.txt` and
`results.md` (in Drive under `Netra/currency_model`, and downloaded).

To train on a laptop instead (slower, CPU):

```bash
cd ml
pip install -r currency/requirements.txt
python currency/train_currency.py --roboflow path/to/roboflow --mine path/to/my_photos --out currency_model
```

## 4. Put it in the app

Copy `currency.tflite` and `currency_labels.txt` into `app/src/main/assets/`,
and `results.md` into this folder, then build. Until the model is there, the
Money screen says it isn't installed yet.

## How it works

* Every image is cut to its centre square and scaled to 224 × 224, the same as
  the app does with camera frames (`CurrencyClassifier.kt`).
* Training: first only the new last layer, then the top 40 layers of the
  pretrained network too. Rotation (any angle), zoom, shift, brightness and
  contrast are randomised every epoch. Your photos are shown three times per
  epoch, since there are fewer of them and they're closer to real use.
* `results.md`: accuracy per note and a confusion matrix, on Roboflow's test
  split and on your held-out photos, plus what the app would actually do at its
  85% confidence threshold: how many notes it names, how often it's right, and
  how often it names a note when there isn't one.
* The exported TFLite file is checked against the Keras model on your photos.
