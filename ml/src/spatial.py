"""Position classification: LEFT / CENTER / RIGHT based on the bounding box center."""

LEFT = "left"
CENTER = "center"
RIGHT = "right"

NUM_THIRDS = 3


def classify_position(center_x, image_width):
    """Classify an object's horizontal position on screen.

    Args:
        center_x: x-coordinate of the object's bounding box center (pixels).
        image_width: width of the camera frame (pixels).

    Returns:
        "left", "center" or "right".
    """
    if image_width <= 0:
        raise ValueError("image_width must be greater than zero.")

    left_boundary = image_width // NUM_THIRDS
    right_boundary = 2 * image_width // NUM_THIRDS

    if center_x < left_boundary:
        return LEFT
    if center_x >= right_boundary:
        return RIGHT
    return CENTER