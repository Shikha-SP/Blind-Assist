# Custom model training — "blind assit walk street complete"

Everything here is **free** (no paid APIs):

| Resource                           | Used for                          | Cost      | Needs      |
| ---------------------------------- | --------------------------------- | --------- | ---------- |
| Roboflow Universe (dataset page)  | Download the dataset ZIP (YOLOv8) | Free      | Free account (sign in) |
| Google Colab Free (T4 GPU)        | Real training run                 | Free      | Google account (free) |
| Your laptop CPU (`train_local.py`) | Smoke-test the pipeline           | Free      | Nothing    |

Dataset: https://universe.roboflow.com/esera/blind-assit-walk-street-complete
License: CC BY 4.0 — classes `escaliers` (stairs), `poteau` (pole),
`poubelles` (trash bin).

## Step 1 — Download the dataset (free, no API key required)

1. Create a **free** Roboflow account and sign in at https://app.roboflow.com.
2. Open the dataset page above and click **Download Dataset**.
3. Choose format **YOLOv8** and download the ZIP.
4. Unzip it so the folder has `train/` and `valid/` with `images/` and
   `labels/` subfolders. Put it at:

   ```
   blind-assist/datasets/blind-assist-walk-street/
   ```

   (`training/data.yaml` already points there.)

> Prefer this over the API. The `roboflow` pip package needs an API key;
> the browser download only needs a free sign-in.

## Step 2 (optional) — Quick CPU smoke test on your laptop

Proves the whole pipeline works before spending Colab time:

```powershell
cd blind-assist
.venv\Scripts\python.exe training\train_local.py
```

This copies a **40-image slice** and trains 5 epochs on the CPU (a few
minutes). Result: `runs/walk_street_smoke_test/weights/best.pt`.

## Step 3 — Real training on Google Colab (free T4 GPU)

1. Open https://colab.research.google.com and upload
   `training/train_colab.ipynb`.
2. Runtime -> Change runtime type -> **T4 GPU**.
3. Upload the dataset ZIP to your Google Drive.
4. Run all cells in order. ~3,500 images, 50 epochs on a T4 finishes within
   the free session limit.
5. `best.pt` is copied to Drive and downloaded to your laptop.

## Step 4 — Use the model in the prototype

1. Copy `best.pt` into the **project root** of `blind-assist`.
2. Restart the app: `streamlit run src\app.py`.
3. In the sidebar, **Model -> Detection model -> best.pt**.
4. Start. It now detects `stairs`, `pole`, `trash_bin` and speaks them,
   e.g. *"Stairs ahead"* — the alerts module already knows those names.

The COCO pretrained `yolov8n.pt` stays available as the default.