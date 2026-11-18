"""Object detection using a pretrained lightweight YOLO model.

v2 improvements:
- conf and iou thresholds are constructor params exposed to the UI.
- Device auto-detection: uses CUDA if available, else CPU.
- Supports loading an ONNX model (*.onnx) for faster CPU inference.
- imgsz is tunable; default lowered to 320 on CPU for smoother live feed.
"""

import torch
from pathlib import Path
from ultralytics import YOLO

MODEL_NAME = "yolov8n.pt"

# Default inference resolution.  320 is noticeably faster on a CPU-only
# laptop than 640 while still catching pedestrian-scale objects well.
# Users can bump this up in the UI if accuracy matters more than speed.
DEFAULT_IMGSZ = 320

# Auto-detect device once at import time.
_DEFAULT_DEVICE = "cuda" if torch.cuda.is_available() else "cpu"


def get_device() -> str:
    """Return 'cuda' if a GPU is available, else 'cpu'."""
    return _DEFAULT_DEVICE


class Detector:
    """Wraps a pretrained YOLO model for object detection on camera frames.

    Args:
        model_name:           Path to .pt or .onnx weights file.
        confidence_threshold: Only return detections above this confidence.
        iou_threshold:        Non-maximum suppression IoU threshold.
        imgsz:                Inference resolution (square side, pixels).
        device:               'cuda' or 'cpu'.  Defaults to auto-detected.
    """

    def __init__(
        self,
        model_name: str = MODEL_NAME,
        confidence_threshold: float = 0.35,
        iou_threshold: float = 0.45,
        imgsz: int = DEFAULT_IMGSZ,
        device: str = _DEFAULT_DEVICE,
    ):
        self.model = YOLO(model_name)
        self.confidence_threshold = confidence_threshold
        self.iou_threshold = iou_threshold
        self.imgsz = imgsz
        self.device = device

    def update_thresholds(self, conf: float, iou: float):
        """Update confidence and IOU thresholds without reloading the model."""
        self.confidence_threshold = max(0.01, min(0.99, conf))
        self.iou_threshold = max(0.01, min(0.99, iou))

    def detect(self, frame):
        """Run detection on a single frame (BGR image from OpenCV).

        Returns:
            A list of dicts, one per detected object:
            {
                "name": <class name, e.g. "person">,
                "confidence": <float 0..1>,
                "box": (x1, y1, x2, y2),
                "center": (cx, cy),
            }
        """
        results = self.model(
            frame,
            verbose=False,
            imgsz=self.imgsz,
            conf=self.confidence_threshold,
            iou=self.iou_threshold,
            device=self.device,
        )
        detections = []

        for result in results:
            for box in result.boxes:
                confidence = float(box.conf[0])
                if confidence < self.confidence_threshold:
                    continue

                x1, y1, x2, y2 = [float(v) for v in box.xyxy[0]]
                detections.append(
                    {
                        "name": result.names[int(box.cls[0])],
                        "confidence": confidence,
                        "box": (x1, y1, x2, y2),
                        "center": ((x1 + x2) / 2.0, (y1 + y2) / 2.0),
                    }
                )

        return detections