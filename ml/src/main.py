"""Main loop: webcam -> detector -> position -> alerts -> live preview.

Run from the project root with python src/main.py
"""

import time

import cv2

from alerts import AlertEngine, SpeechEngine
from detector import Detector
from distance import calibrate_focal_length_px, estimate_distance_meters, format_distance
from spatial import classify_position


def draw_detection(frame, detection, distance_m=None):
    """Draw the bounding box and label for one detection on the frame."""
    x1, y1, x2, y2 = [int(v) for v in detection["box"]]
    label = f'{detection["name"]} {detection["confidence"]:.2f}'
    distance_phrase = format_distance(distance_m)
    if distance_phrase:
        label += f" ({distance_phrase})"

    cv2.rectangle(frame, (x1, y1), (x2, y2), (0, 255, 0), 2)
    cv2.putText(
        frame,
        label,
        (x1, max(y1 - 5, 15)),
        cv2.FONT_HERSHEY_SIMPLEX,
        0.5,
        (0, 255, 0),
        1,
        cv2.LINE_AA,
    )


def main():
    detector = Detector()
    alert_engine = AlertEngine()
    speech_engine = SpeechEngine()

    cap = cv2.VideoCapture(0)
    if not cap.isOpened():
        print("Could not open the webcam.")
        return

    print("Press Q in the video window to quit.")

    while True:
        ok, frame = cap.read()
        if not ok:
            print("Failed to read a frame.")
            break

        frame_time = time.time()
        focal_length_px = calibrate_focal_length_px(frame.shape[1])

        # 1. Detect objects on this frame.
        detections = detector.detect(frame)

        # 2. Classify each object's position on screen, and estimate distance.
        positions = [
            classify_position(detection["center"][0], frame.shape[1])
            for detection in detections
        ]
        distances = [
            estimate_distance_meters(detection["name"], detection["box"], focal_length_px)
            for detection in detections
        ]

        # 3. Decide which detections deserve an alert, then print and speak it.
        alerts = alert_engine.update(
            detections, positions, frame_time, frame.shape[1], distances
        )
        for message in alerts:
            print(message)
            speech_engine.speak(message)

        # 4. Show the feed with bounding boxes.
        for detection, distance_m in zip(detections, distances):
            draw_detection(frame, detection, distance_m)
        cv2.imshow("Blind Assist", frame)

        if cv2.waitKey(1) & 0xFF == ord("q"):
            break

    cap.release()
    cv2.destroyAllWindows()


if __name__ == "__main__":
    main()