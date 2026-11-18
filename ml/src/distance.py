"""Rough monocular distance estimation from bounding-box size.

Pure pinhole-camera-model math, with no knowledge of detection, position
or alert logic — same pattern as spatial.py. For an object of known
real-world height, a taller bounding box means it is closer:

    distance_m = (real_height_m * focal_length_px) / box_height_px

This is a rough estimate, not a laser rangefinder: it assumes the object
is upright and fully visible, and that the focal length has been
calibrated for the camera in use. Errors of 20-30% are expected — enough
to tell "very close" from "far away", not to give an exact figure.
"""

import math
from typing import Optional, Tuple

# Average real-world height (metres) for classes where "height" is a
# meaningful, roughly constant number. Classes without a fixed height
# (e.g. "pothole", "obstacle") are left out on purpose: no box height
# maps to a sensible distance for them.
KNOWN_HEIGHTS_METERS = {
    "person": 1.7,
    "bicycle": 1.1,
    "motorcycle": 1.3,
    "car": 1.5,
    "bus": 3.2,
    "truck": 3.0,
    "chair": 0.9,
    "sofa": 0.85,
    "bench": 0.9,
    "dining table": 0.75,
    "potted plant": 0.5,
    "stairs": 1.0,
}

# Typical horizontal field of view for a laptop/phone camera, used to pick
# a reasonable default focal length when the camera has not been
# calibrated by hand.
DEFAULT_FOV_DEGREES = 60.0

# Below this distance, the exact number stops being useful ("very close"
# instead of "0.6 meters").
VERY_CLOSE_METERS = 1.0


def calibrate_focal_length_px(frame_width_px: int, fov_degrees: float = DEFAULT_FOV_DEGREES) -> float:
    """A reasonable default focal length (pixels) from frame width and FOV.

        focal_length_px = (frame_width_px / 2) / tan(fov_degrees / 2)
    """
    if frame_width_px <= 0:
        raise ValueError("frame_width_px must be greater than zero.")
    if fov_degrees <= 0 or fov_degrees >= 180:
        raise ValueError("fov_degrees must be between 0 and 180.")

    half_fov_rad = math.radians(fov_degrees / 2.0)
    return (frame_width_px / 2.0) / math.tan(half_fov_rad)


def estimate_distance_meters(
    class_name: str, box: Tuple[float, float, float, float], focal_length_px: float
) -> Optional[float]:
    """Estimate distance to a detected object, in metres.

    Args:
        class_name: detected class, e.g. "person".
        box: bounding box (x1, y1, x2, y2) in pixels.
        focal_length_px: camera focal length in pixels, e.g. from
            calibrate_focal_length_px().

    Returns:
        Estimated distance in metres, or None if the class has no known
        real-world height, or the box/focal length is degenerate.
    """
    real_height_m = KNOWN_HEIGHTS_METERS.get(class_name)
    if real_height_m is None or focal_length_px <= 0:
        return None

    _, y1, _, y2 = box
    box_height_px = y2 - y1
    if box_height_px <= 0:
        return None

    return (real_height_m * focal_length_px) / box_height_px


def format_distance(distance_m: Optional[float]) -> str:
    """Human/speech-friendly distance phrase, or "" if unknown."""
    if distance_m is None:
        return ""
    if distance_m < VERY_CLOSE_METERS:
        return "very close"
    return f"about {round(distance_m)} meters"
