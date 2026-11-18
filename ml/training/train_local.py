"""Improved local training run for the Blind Assist custom model.

Usage (from the project root):
    cd blind-assist
    .venv\\Scripts\\python.exe training\\train_local.py [--full] [--onnx]

Flags:
  --full   Train on the entire dataset (not just the small smoke-test slice).
           Without this flag, a 100-image slice is used so the run finishes
           in a reasonable time on a CPU-only laptop.
  --onnx   After training, export the best weights to ONNX format for faster
           CPU inference in the Streamlit app.

What changed from v1:
- 20 epochs (was 5), imgsz=640 for full run (was 320).
- Cosine LR schedule enabled for better convergence.
- Data augmentation (mosaic, flipud, degrees) left at YOLO defaults — they
  help a lot on small datasets.
- Proper val split used automatically by YOLO.
- Exports best.pt and optionally best.onnx to the project models/ folder.
- Auto-detects GPU; falls back to CPU with a warning.
"""

import argparse
import shutil
import sys
from pathlib import Path

import torch
from ultralytics import YOLO

ROOT = Path(__file__).resolve().parent.parent
DATA_YAML = ROOT / "training" / "data.yaml"
MODELS_DIR = ROOT / "models"
MODELS_DIR.mkdir(exist_ok=True)

# Slice sizes for the CPU smoke-test run.
LIMIT_TRAIN = 100
LIMIT_VAL = 20

# Full-run config
FULL_EPOCHS = 20
FULL_IMGSZ = 640

# Smoke-test config (CPU only)
SMOKE_EPOCHS = 10
SMOKE_IMGSZ = 416

EXP_NAME = "blind_assist_custom"


def detect_device() -> str:
    if torch.cuda.is_available():
        print(f"[train] GPU detected: {torch.cuda.get_device_name(0)}")
        return "cuda"
    print("[train] No GPU found — training on CPU (will be slow, consider Colab).")
    return "cpu"


def shrink_dataset(limit_train=LIMIT_TRAIN, limit_val=LIMIT_VAL) -> Path:
    """Build a small copy of the dataset for a CPU smoke test."""
    src = ROOT / "datasets" / "blind-assist-walk-street"
    dst = ROOT / "runs" / "mini_dataset"
    if dst.exists():
        return dst

    for split, limit in [("train", limit_train), ("valid", limit_val)]:
        imgs_src = src / split / "images"
        imgs_dst = dst / split / "images"
        lbls_src = src / split / "labels"
        lbls_dst = dst / split / "labels"
        imgs_dst.mkdir(parents=True, exist_ok=True)
        lbls_dst.mkdir(parents=True, exist_ok=True)

        image_files = sorted(imgs_src.glob("*"))[:limit]
        if not image_files:
            print(f"[train] WARNING: No images found in {imgs_src}")
        for img in image_files:
            shutil.copy(img, imgs_dst / img.name)
            label = lbls_src / (img.stem + ".txt")
            if label.exists():
                shutil.copy(label, lbls_dst / label.name)
    return dst


def write_mini_yaml(mini_dir: Path) -> Path:
    yaml_path = ROOT / "runs" / "mini_data.yaml"
    yaml_path.write_text(
        f"path: {mini_dir.resolve()}\n"
        "train: train/images\n"
        "val: valid/images\n"
        "nc: 3\n"
        "names:\n"
        "  0: stairs\n"
        "  1: pole\n"
        "  2: trash_bin\n"
    )
    return yaml_path


def main():
    parser = argparse.ArgumentParser(description="Train the Blind Assist custom YOLO model.")
    parser.add_argument("--full", action="store_true",
                        help="Train on the full dataset (requires GPU for reasonable speed).")
    parser.add_argument("--onnx", action="store_true",
                        help="Export best.pt to ONNX after training.")
    args = parser.parse_args()

    dataset_root = ROOT / "datasets" / "blind-assist-walk-street"
    if not dataset_root.exists():
        print(
            "[train] Dataset not found.\n"
            "  1. Download from Roboflow (see training/README.md).\n"
            f"  2. Unzip so that '{dataset_root}' exists with train/ and valid/ subfolders."
        )
        sys.exit(1)

    device = detect_device()

    if args.full:
        data_yaml = DATA_YAML
        epochs = FULL_EPOCHS
        imgsz = FULL_IMGSZ
        print(f"[train] Full dataset run — {epochs} epochs, imgsz={imgsz}")
    else:
        print(f"[train] Smoke-test run ({LIMIT_TRAIN} images, {SMOKE_EPOCHS} epochs).")
        mini = shrink_dataset()
        data_yaml = write_mini_yaml(mini)
        epochs = SMOKE_EPOCHS
        imgsz = SMOKE_IMGSZ

    model = YOLO("yolov8n.pt")  # transfer-learning from COCO weights

    results = model.train(
        data=str(data_yaml),
        epochs=epochs,
        imgsz=imgsz,
        device=device,
        project=str(ROOT / "runs"),
        name=EXP_NAME,
        exist_ok=True,
        # Optimisation settings
        cos_lr=True,           # cosine LR schedule — better convergence
        patience=5,            # early stopping if val mAP doesn't improve
        batch=-1,              # auto batch size (fills ~60% of RAM/VRAM)
        workers=0,             # 0 = main process (safer on Windows)
        # Augmentation (YOLO defaults are good; override here if needed)
        mosaic=1.0,
        flipud=0.1,
        degrees=5.0,
        translate=0.1,
        scale=0.3,
        verbose=True,
    )

    # ---- Copy best weights to models/ ----
    run_dir = Path(results.save_dir)
    best_pt = run_dir / "weights" / "best.pt"
    if best_pt.exists():
        dest_pt = MODELS_DIR / "best.pt"
        shutil.copy(best_pt, dest_pt)
        print(f"[train] Best weights saved to {dest_pt}")
    else:
        print("[train] WARNING: best.pt not found — check for training errors above.")

    # ---- ONNX export ----
    if args.onnx:
        print("[train] Exporting to ONNX…")
        try:
            onnx_model = YOLO(str(best_pt))
            export_path = onnx_model.export(format="onnx", imgsz=imgsz, simplify=True)
            dest_onnx = MODELS_DIR / "best.onnx"
            shutil.copy(export_path, dest_onnx)
            print(f"[train] ONNX model saved to {dest_onnx}")
            print("[train] To use ONNX in the app, copy models/best.onnx to the project root.")
        except Exception as exc:
            print(f"[train] ONNX export failed: {exc}")

    print("\n[train] Done!")
    print(f"  Copy models/best.pt (or best.onnx) to the project root to use it in the Streamlit app.")
    print(f"  Full training metrics in: {run_dir}")


if __name__ == "__main__":
    main()