"""Streamlit interface for the Blind Assist prototype (v2).

Run from the project root with:
    streamlit run src/app.py

Changes in v2:
- Location: browser's native Geolocation API (real GPS/Wi-Fi fix) is the
  primary source; IP geolocation is the fallback when the browser denies
  permission.  A JS snippet injected into the page calls
  navigator.geolocation.getCurrentPosition() and writes the result into a
  Streamlit query parameter so Python can read it.
- Voice: voice selector, volume slider, wider rate range, queue clearing for
  high-priority alerts.
- Model: live confidence / IOU sliders, device indicator, imgsz selector.
- UI: detection panel shows distances clearly; alert history auto-scrolls.
"""

import json
import os
import queue
import tempfile
import threading
import time
from pathlib import Path

import cv2
import streamlit as st
import streamlit.components.v1 as components

from alerts import AlertEngine, SpeechEngine
from detector import Detector, get_device
from distance import calibrate_focal_length_px, estimate_distance_meters, format_distance
from geocode import reverse_geocode
from gps import get_location_ip, parse_browser_coords, SOURCE_BROWSER, SOURCE_IP
from spatial import classify_position

MODE_LIVE = "Live Camera"
MODE_VIDEO = "MP4 Video"
VIDEO_EXTENSIONS = ("mp4", "mov", "avi")
MAX_ALERT_HISTORY = 10
DEFAULT_FOV_DEGREES = 60
DEFAULT_DETECT_EVERY_N = 3  # v2: default 3 (smoother on CPU)
DEFAULT_CONF = 0.35
DEFAULT_IOU = 0.45

_ACTIVE_WORKER = None

# ---------------------------------------------------------------------------
# Browser GPS JavaScript bridge
# ---------------------------------------------------------------------------

_GPS_JS = """
<script>
(function() {
    // Only run once per page load.
    if (window.__blindAssistGpsDone) return;
    window.__blindAssistGpsDone = true;

    function sendCoords(lat, lon, acc) {
        const url = new URL(window.location.href);
        url.searchParams.set('_gps_lat', lat.toFixed(7));
        url.searchParams.set('_gps_lon', lon.toFixed(7));
        url.searchParams.set('_gps_acc', acc ? acc.toFixed(1) : '');
        url.searchParams.set('_gps_ts', Date.now().toString());
        window.history.replaceState({}, '', url.toString());
        // Notify Streamlit to re-run with the new query params.
        window.parent.postMessage({type: 'streamlit:setQueryParam',
            queryParams: {
                _gps_lat: lat.toFixed(7),
                _gps_lon: lon.toFixed(7),
                _gps_acc: acc ? acc.toFixed(1) : '',
                _gps_ts: Date.now().toString()
            }}, '*');
    }

    if (!navigator.geolocation) {
        console.warn('[BlindAssist] Geolocation not supported by this browser.');
        return;
    }

    navigator.geolocation.getCurrentPosition(
        function(pos) {
            sendCoords(pos.coords.latitude, pos.coords.longitude,
                       pos.coords.accuracy);
        },
        function(err) {
            console.warn('[BlindAssist] Geolocation denied/failed:', err.message);
        },
        {enableHighAccuracy: true, timeout: 10000, maximumAge: 30000}
    );
})();
</script>
"""

_GPS_JS_TRIGGER = """
<script>
(function() {
    // Reset the "done" guard so get_browser_gps() can request again.
    window.__blindAssistGpsDone = false;

    if (!navigator.geolocation) {
        window.__blindAssistGpsError = 'Geolocation not supported';
        return;
    }

    navigator.geolocation.getCurrentPosition(
        function(pos) {
            const lat = pos.coords.latitude.toFixed(7);
            const lon = pos.coords.longitude.toFixed(7);
            const acc = pos.coords.accuracy ? pos.coords.accuracy.toFixed(1) : '';
            const params = new URLSearchParams(window.location.search);
            params.set('_gps_lat', lat);
            params.set('_gps_lon', lon);
            params.set('_gps_acc', acc);
            params.set('_gps_ts', Date.now().toString());
            // Navigate to the same page with new params — triggers Streamlit rerun.
            window.location.search = params.toString();
        },
        function(err) {
            console.warn('[BlindAssist] GPS denied:', err.message);
            // Set a flag we can check; Streamlit will fall back to IP.
            const params = new URLSearchParams(window.location.search);
            params.set('_gps_err', err.message);
            params.delete('_gps_lat');
            params.delete('_gps_lon');
            window.location.search = params.toString();
        },
        {enableHighAccuracy: true, timeout: 12000, maximumAge: 60000}
    );
})();
</script>
"""


# ---------------------------------------------------------------------------
# Frame drawing helpers
# ---------------------------------------------------------------------------

_COLORS = {
    "person": (0, 200, 255),
    "car": (0, 80, 255),
    "motorcycle": (0, 150, 255),
    "bus": (0, 60, 200),
    "truck": (30, 30, 200),
    "bicycle": (200, 200, 0),
    "default": (0, 220, 80),
}


def _box_color(name):
    return _COLORS.get(name, _COLORS["default"])


def draw_detection(frame, detection, position, distance_m=None):
    """Draw one bounding box with label on the frame."""
    x1, y1, x2, y2 = [int(v) for v in detection["box"]]
    color = _box_color(detection["name"])
    label = (
        f'{detection["name"]} {detection["confidence"]:.2f} [{position.upper()}]'
    )
    dist_phrase = format_distance(distance_m)
    if dist_phrase:
        label += f" ({dist_phrase})"

    cv2.rectangle(frame, (x1, y1), (x2, y2), color, 2)
    # Background rectangle for readability
    (lw, lh), baseline = cv2.getTextSize(label, cv2.FONT_HERSHEY_SIMPLEX, 0.45, 1)
    label_y = max(y1 - 5, lh + 5)
    cv2.rectangle(frame, (x1, label_y - lh - 3), (x1 + lw, label_y + baseline), (0, 0, 0), cv2.FILLED)
    cv2.putText(frame, label, (x1, label_y), cv2.FONT_HERSHEY_SIMPLEX, 0.45, color, 1, cv2.LINE_AA)


def process_frame(detector, frame, focal_length_px):
    """Run detection + position + distance on one frame; draw boxes in place.

    Returns (frame_with_boxes, list of (detection, position, distance_m) triples).
    """
    detections = detector.detect(frame)
    positions = [
        classify_position(d["center"][0], frame.shape[1]) for d in detections
    ]
    distances = [
        estimate_distance_meters(d["name"], d["box"], focal_length_px)
        for d in detections
    ]
    for d, pos, dist in zip(detections, positions, distances):
        draw_detection(frame, d, pos, dist)
    return frame, list(zip(detections, positions, distances))


# ---------------------------------------------------------------------------
# Session-state helpers
# ---------------------------------------------------------------------------

def get_or_create(key, factory):
    if key not in st.session_state:
        st.session_state[key] = factory()
    return st.session_state[key]


def open_capture(mode, uploaded):
    previous = st.session_state.get("cap")
    if previous is not None:
        previous.release()

    if mode == MODE_LIVE:
        cap = cv2.VideoCapture(0)
    else:
        ext = os.path.splitext(uploaded.name)[1] or ".mp4"
        tmp = tempfile.NamedTemporaryFile(suffix=ext, delete=False)
        tmp.write(uploaded.getvalue())
        tmp.close()
        st.session_state.upload_path = tmp.name
        cap = cv2.VideoCapture(tmp.name)

    if not cap.isOpened():
        st.session_state.cap = None
        return False

    st.session_state.cap = cap
    return True


def stop_active_worker():
    global _ACTIVE_WORKER
    worker = _ACTIVE_WORKER
    _ACTIVE_WORKER = None
    if worker is not None:
        worker.stop()
        worker.join(timeout=2)
    st.session_state.worker = None


def camera_available():
    if st.session_state.get("run") and st.session_state.get("worker") is not None:
        return True
    cap = cv2.VideoCapture(0)
    ok = cap.isOpened()
    cap.release()
    return ok


# ---------------------------------------------------------------------------
# Background video-processing worker
# ---------------------------------------------------------------------------

class VideoWorker:
    """Continuously reads and processes frames on a background thread."""

    def __init__(self, cap, detector, alert_engine, speech,
                 fov_degrees=DEFAULT_FOV_DEGREES, detect_every_n=DEFAULT_DETECT_EVERY_N):
        self.cap = cap
        self.detector = detector
        self.alert_engine = alert_engine
        self.speech = speech
        self.detect_every_n = max(1, detect_every_n)
        frame_width = int(cap.get(cv2.CAP_PROP_FRAME_WIDTH)) or 1
        self.focal_length_px = calibrate_focal_length_px(frame_width, fov_degrees)
        self.stop_event = threading.Event()
        self.latest_frames: queue.Queue = queue.Queue(maxsize=1)
        self.state = {
            "finished": False,
            "error": None,
            "processed_count": 0,
            "fps": 0.0,
            "total_frames": int(cap.get(cv2.CAP_PROP_FRAME_COUNT)),
            "current_alert": None,
            "alert_history": [],
            "pairs": [],
        }
        self.thread = threading.Thread(target=self._run, daemon=True)

    def start(self):
        self.thread.start()

    def stop(self):
        self.stop_event.set()

    def join(self, timeout=None):
        self.thread.join(timeout)

    def latest(self):
        frame = None
        while True:
            try:
                frame = self.latest_frames.get_nowait()
            except queue.Empty:
                break
        return frame

    def _run(self):
        start = time.time()
        frame_index = 0
        last_pairs = []
        while not self.stop_event.is_set():
            ok, frame = self.cap.read()
            if not ok:
                self.state["finished"] = True
                break
            try:
                if frame_index % self.detect_every_n == 0:
                    processed, pairs = process_frame(
                        self.detector, frame, self.focal_length_px
                    )
                    last_pairs = pairs
                    detections = [t[0] for t in pairs]
                    positions = [t[1] for t in pairs]
                    distances = [t[2] for t in pairs]
                    alerts = self.alert_engine.update(
                        detections, positions, time.time(), frame.shape[1], distances
                    )
                else:
                    processed = frame
                    pairs = last_pairs
                    for d, pos, dist in pairs:
                        draw_detection(processed, d, pos, dist)
                    alerts = []
            except Exception as exc:
                self.state["error"] = str(exc)
                self.state["finished"] = True
                break

            frame_index += 1

            if alerts:
                for message, high_priority in alerts:
                    self.speech.speak(message, high_priority=high_priority)
                    self.state["alert_history"].append(message)
                    self.state["current_alert"] = message
                if len(self.state["alert_history"]) > MAX_ALERT_HISTORY:
                    del self.state["alert_history"][:-MAX_ALERT_HISTORY]

            self.state["pairs"] = pairs
            self.state["processed_count"] += 1
            self.state["fps"] = self.state["processed_count"] / (time.time() - start)

            try:
                self.latest_frames.put_nowait(processed)
            except queue.Full:
                try:
                    self.latest_frames.get_nowait()
                except queue.Empty:
                    pass
                self.latest_frames.put_nowait(processed)

        self.cap.release()


# ---------------------------------------------------------------------------
# Main Streamlit app
# ---------------------------------------------------------------------------

def _init_session_state():
    defaults = {
        "run": False,
        "cap": None,
        "worker": None,
        "frame_image": None,
        "voice_rate": SpeechEngine.DEFAULT_RATE,
        "voice_volume": SpeechEngine.DEFAULT_VOLUME,
        "voice_index": 0,
        "alert_history": [],
        "location_result": None,
        "place_result": None,
        "model_name": "yolov8n.pt",
        "camera_fov_degrees": DEFAULT_FOV_DEGREES,
        "detect_every_n": DEFAULT_DETECT_EVERY_N,
        "conf_threshold": DEFAULT_CONF,
        "iou_threshold": DEFAULT_IOU,
        "mode": MODE_LIVE,
        "gps_pending": False,
    }
    for k, v in defaults.items():
        st.session_state.setdefault(k, v)
    st.session_state.setdefault("detected_pairs", [])
    st.session_state.setdefault("current_alert", "—")
    st.session_state.setdefault("frame_count", 0)
    st.session_state.setdefault("processing_fps", 0.0)


def _read_browser_gps():
    """Check Streamlit query params for browser-GPS coordinates.

    Returns a LocationResult if fresh coords are present, else None.
    """
    params = st.query_params
    lat_str = params.get("_gps_lat", "")
    lon_str = params.get("_gps_lon", "")
    ts_str = params.get("_gps_ts", "0")
    err_str = params.get("_gps_err", "")

    if err_str:
        return None  # browser denied — caller falls back to IP

    if not lat_str or not lon_str:
        return None

    # Reject stale readings older than 5 minutes.
    try:
        ts = int(ts_str) / 1000.0
        if time.time() - ts > 300:
            return None
    except (ValueError, TypeError):
        return None

    acc_str = params.get("_gps_acc", "")
    result = parse_browser_coords(lat_str, lon_str, acc_str)
    return result if result.ok else None


def main():
    global _ACTIVE_WORKER

    st.set_page_config(
        page_title="Blind Assist AI — Prototype",
        page_icon="👁️",
        layout="wide",
    )

    _init_session_state()

    # ---- Page title ----
    st.markdown(
        "<h1 style='margin-bottom:0'>👁️ Blind Assist AI <span style='font-size:0.6em;opacity:0.6'>prototype v2</span></h1>",
        unsafe_allow_html=True,
    )
    st.caption(
        f"Running on **{get_device().upper()}**  •  "
        "Object detection + distance estimation + audio alerts + location"
    )

    # ==================================================================
    # Sidebar
    # ==================================================================
    with st.sidebar:
        st.header("⚙️ Settings")

        # --- Input mode ---
        st.subheader("📹 Input")
        mode = st.radio("Input mode", [MODE_LIVE, MODE_VIDEO], horizontal=True)
        st.session_state.mode = mode

        uploaded = None
        if mode == MODE_VIDEO:
            uploaded = st.file_uploader("Video file", type=list(VIDEO_EXTENSIONS))

        # --- Model ---
        st.subheader("🤖 Model")
        model_files = ["yolov8n.pt"] + sorted(
            str(p.name) for p in Path(".").glob("best*.pt")
        ) + sorted(
            str(p.name) for p in Path(".").glob("*.onnx")
        )
        selected_model = st.selectbox("Detection model", model_files, index=0)
        st.caption("`.pt` = PyTorch weights  |  `.onnx` = faster CPU inference")
        if st.session_state.get("model_name") != selected_model:
            st.session_state.pop("detector", None)
            st.session_state.model_name = selected_model

        # Inference parameters
        conf = st.slider(
            "Confidence threshold",
            min_value=0.10, max_value=0.90,
            value=st.session_state.conf_threshold,
            step=0.05,
            help="Detections below this confidence are ignored.",
        )
        st.session_state.conf_threshold = conf

        iou = st.slider(
            "NMS IoU threshold",
            min_value=0.10, max_value=0.90,
            value=st.session_state.iou_threshold,
            step=0.05,
            help="Controls overlap tolerance in non-maximum suppression.",
        )
        st.session_state.iou_threshold = iou

        # Performance
        st.subheader("⚡ Performance")
        detect_every_n = st.slider(
            "Detect every N frames",
            min_value=1, max_value=6,
            value=st.session_state.detect_every_n, step=1,
            help="Higher = smoother video, fewer detections per second.",
        )
        st.session_state.detect_every_n = detect_every_n

        fov = st.slider(
            "Camera FOV (degrees)",
            min_value=40, max_value=120,
            value=st.session_state.camera_fov_degrees, step=5,
            help="Horizontal field of view — used for distance estimation.",
        )
        st.session_state.camera_fov_degrees = fov

        # Voice
        st.subheader("🔊 Voice")
        rate = st.slider(
            "Speaking rate (WPM)",
            min_value=80, max_value=350,
            value=st.session_state.voice_rate, step=10,
        )
        st.session_state.voice_rate = rate

        volume = st.slider(
            "Volume",
            min_value=0.0, max_value=1.0,
            value=st.session_state.voice_volume, step=0.05,
        )
        st.session_state.voice_volume = volume

        # Voice selector — populate lazily
        speech_for_voices = get_or_create("speech", SpeechEngine)
        voices = speech_for_voices.list_voices()
        if voices:
            voice_names = [name for _, name in voices]
            voice_idx = st.selectbox(
                "Voice",
                options=list(range(len(voice_names))),
                format_func=lambda i: voice_names[i],
                index=min(st.session_state.voice_index, len(voice_names) - 1),
            )
            st.session_state.voice_index = voice_idx
        else:
            st.caption("No voices found (pyttsx3 unavailable).")

        # Controls
        st.subheader("🎛️ Controls")
        start_clicked = st.button("▶ Start", type="primary", use_container_width=True)
        stop_clicked = st.button("⏹ Stop", use_container_width=True)
        reset_clicked = st.button("🔄 Reset", use_container_width=True)
        test_voice = st.button("🔉 Test voice", use_container_width=True)

    # ------------------------------------------------------------------
    # Apply live slider changes to an already-loaded detector & speech
    # ------------------------------------------------------------------
    if "detector" in st.session_state:
        det = st.session_state.detector
        det.update_thresholds(conf, iou)

    if "speech" in st.session_state:
        sp = st.session_state.speech
        sp.set_rate(rate)
        sp.set_volume(volume)
        sp.set_voice(st.session_state.voice_index)

    # If the mode is switched mid-run, stop the current processing.
    if st.session_state.run and st.session_state.get("running_mode") != mode:
        stop_active_worker()
        st.session_state.run = False
        st.session_state.running_mode = mode

    # ------------------------------------------------------------------
    # Button actions
    # ------------------------------------------------------------------
    if reset_clicked:
        stop_active_worker()
        cap = st.session_state.get("cap")
        if cap is not None:
            cap.release()
        st.session_state.cap = None
        st.session_state.run = False
        st.session_state.frame_image = None
        st.session_state.detected_pairs = []
        st.session_state.current_alert = "—"
        st.session_state.frame_count = 0
        st.session_state.alert_history = []
        st.session_state.pop("alert_engine", None)
        path = st.session_state.pop("upload_path", None)
        if path and os.path.exists(path):
            os.remove(path)

    if stop_clicked:
        stop_active_worker()
        st.session_state.run = False

    if test_voice:
        speech = get_or_create("speech", SpeechEngine)
        speech.set_rate(st.session_state.voice_rate)
        speech.set_volume(st.session_state.voice_volume)
        speech.set_voice(st.session_state.voice_index)
        speech.speak("Blind Assist voice test. Hello, I am ready.")

    if start_clicked:
        if mode == MODE_VIDEO and uploaded is None:
            st.warning("Please upload a video file first.")
        else:
            try:
                if "detector" not in st.session_state:
                    st.session_state.detector = Detector(
                        model_name=st.session_state.model_name,
                        confidence_threshold=st.session_state.conf_threshold,
                        iou_threshold=st.session_state.iou_threshold,
                    )
                detector = st.session_state.detector
            except Exception as exc:
                st.error(f"Could not load the YOLO model: {exc}")
            else:
                stop_active_worker()
                if open_capture(mode, uploaded):
                    speech = get_or_create("speech", SpeechEngine)
                    speech.set_rate(st.session_state.voice_rate)
                    speech.set_volume(st.session_state.voice_volume)
                    speech.set_voice(st.session_state.voice_index)
                    alert_engine = get_or_create("alert_engine", AlertEngine)
                    worker = VideoWorker(
                        st.session_state.cap, detector, alert_engine, speech,
                        st.session_state.camera_fov_degrees,
                        st.session_state.detect_every_n,
                    )
                    st.session_state.worker = worker
                    _ACTIVE_WORKER = worker
                    worker.start()
                    st.session_state.running_mode = mode
                    st.session_state.run = True
                else:
                    st.error(
                        "Could not open the input. Check camera permissions or "
                        "that the video file is valid."
                    )

    # ==================================================================
    # Main layout: video feed + detection panel
    # ==================================================================
    feed_col, panel_col = st.columns([3, 1], gap="medium")

    with feed_col:
        st.subheader("📷 Video Feed")
        image_slot = st.empty()
        if st.session_state.frame_image is not None:
            image_slot.image(
                st.session_state.frame_image, channels="BGR", use_container_width=True
            )
        else:
            image_slot.info("Camera idle — press ▶ Start in the sidebar.")

    with panel_col:
        st.subheader("🔍 Detection")
        st.write(f"Mode: **{st.session_state.mode}**")
        pairs = st.session_state.detected_pairs
        st.metric("Objects detected", len(pairs))

        if pairs:
            for d, pos, dist_m in pairs:
                dist_phrase = format_distance(dist_m) or "distance unknown"
                icon = "🚨" if dist_m and dist_m < 2.0 else "⚠️"
                st.write(
                    f"{icon} **{d['name']}** — {pos.upper()} "
                    f"— conf {d['confidence']:.2f} — {dist_phrase}"
                )

        st.divider()
        alert_val = st.session_state.current_alert or "—"
        st.write(f"**Latest alert:** {alert_val}")

        history = st.session_state.alert_history
        if history:
            with st.expander("Alert history", expanded=False):
                for msg in reversed(history[-MAX_ALERT_HISTORY:]):
                    st.write(f"• {msg}")

        if mode == MODE_VIDEO:
            total = 0
            processed = st.session_state.frame_count
            worker = st.session_state.get("worker")
            if worker is not None:
                total = worker.state["total_frames"]
            progress = (processed / total) if total else 0.0
            st.progress(min(max(progress, 0.0), 1.0))
            st.caption(f"Frame {processed} / {total}")

        fps_val = st.session_state.processing_fps
        st.caption(f"~{fps_val:.1f} FPS processing")

    # ==================================================================
    # Location section
    # ==================================================================
    st.divider()
    st.subheader("📍 Location")

    # Check if browser GPS result just arrived via query params
    browser_result = _read_browser_gps()
    if browser_result and browser_result.ok:
        # Only update if it's newer than what we already have
        existing = st.session_state.location_result
        if existing is None or not existing.ok or not existing.is_browser_gps() or \
                browser_result.timestamp > existing.timestamp:
            st.session_state.location_result = browser_result
            place = reverse_geocode(browser_result.latitude, browser_result.longitude)
            st.session_state.place_result = place
            st.session_state.gps_pending = False

    loc = st.session_state.location_result
    place = st.session_state.place_result

    # Display current location info
    loc_display_col, loc_btn_col = st.columns([2, 1])
    with loc_display_col:
        if loc is not None and loc.ok:
            source_icon = "🛰️" if loc.is_browser_gps() else "🌐"
            source_label = loc.source
            if loc.accuracy_meters:
                source_label += f" (±{loc.accuracy_meters:.0f} m)"
            st.success(f"{source_icon} **{source_label}**")

            col_a, col_b = st.columns(2)
            col_a.metric("Latitude", f"{loc.latitude:.5f}")
            col_b.metric("Longitude", f"{loc.longitude:.5f}")

            if place is not None and place.ok:
                st.write(f"📌 **Place:** {place.name}")
                if place.street and place.area:
                    st.caption(f"Street: {place.street}  |  Area: {place.area}")
                if place.country:
                    st.caption(f"Country: {place.country}")
            elif place is not None:
                st.caption(f"Place lookup failed: {place.message}")
        elif st.session_state.gps_pending:
            st.info("📡 Requesting browser GPS… (check your browser for a permission popup)")
        else:
            st.write("No location yet. Use the buttons to get your location.")

    with loc_btn_col:
        get_loc_btn = st.button("📡 Get Location", use_container_width=True,
                                help="Asks browser for GPS first; falls back to IP if denied.")
        where_am_i_btn = st.button("🗣️ Where am I?", use_container_width=True,
                                   help="Speaks your current place name aloud.")

    # "Get Location" — inject JS to request browser GPS, then fall back to IP
    if get_loc_btn or where_am_i_btn:
        st.session_state.gps_pending = True
        # Inject JS to request browser GPS (result arrives on next rerun via query params)
        components.html(_GPS_JS_TRIGGER, height=0)

        # Also try IP geolocation immediately as a parallel fast path
        # (browser GPS may take a few seconds and needs a rerun)
        ip_result = get_location_ip()
        if ip_result.ok:
            existing = st.session_state.location_result
            # Only use IP result if we don't already have a better browser fix
            if existing is None or not existing.ok or not existing.is_browser_gps():
                st.session_state.location_result = ip_result
                place = reverse_geocode(ip_result.latitude, ip_result.longitude)
                st.session_state.place_result = place

        result = st.session_state.location_result
        if result and result.ok and where_am_i_btn:
            speech = get_or_create("speech", SpeechEngine)
            speech.set_rate(st.session_state.voice_rate)
            speech.set_volume(st.session_state.voice_volume)
            speech.set_voice(st.session_state.voice_index)
            pl = st.session_state.place_result
            if pl and pl.ok:
                response = f"You are near {pl.name}."
            else:
                response = (
                    f"Current location: latitude {result.latitude:.4f}, "
                    f"longitude {result.longitude:.4f}. Place name unavailable."
                )
            speech.speak(response)
            st.info(f"🗣️ Speaking: {response}")

        st.rerun()

    if loc is None or not loc.ok:
        pass  # already shown above
    
    with st.expander("ℹ️ About location accuracy", expanded=False):
        st.write(
            "**Browser GPS** (🛰️): Uses your device's GPS chip, Wi-Fi, or cell towers. "
            "Accuracy typically 5–50 metres. Your browser will ask for permission — click Allow.\n\n"
            "**IP geolocation** (🌐): Estimates location from your internet provider's IP address. "
            "Accuracy is city-level (5–100 km). This is why you might see a wrong city — "
            "the IP address can be registered far from where you actually are.\n\n"
            "The Android app will use the device's native GPS API directly."
        )

    # ==================================================================
    # System Status
    # ==================================================================
    st.divider()
    st.subheader("🖥️ System Status")
    s_col1, s_col2, s_col3, s_col4 = st.columns(4)
    s_col1.metric("Camera", "✅ Available" if camera_available() else "❌ Unavailable")
    model_loaded = "detector" in st.session_state
    s_col2.metric("AI Model", f"✅ {st.session_state.get('model_name', 'yolov8n.pt')}" if model_loaded else "⏳ Not loaded")
    s_col3.metric("Device", get_device().upper())
    loc_ok = loc is not None and loc.ok
    s_col4.metric("Location", f"✅ {loc.source[:6]}" if loc_ok else "❌ None")

    # ==================================================================
    # Worker frame polling
    # ==================================================================
    if st.session_state.run:
        worker = st.session_state.get("worker")
        if worker is None:
            st.session_state.run = False
        else:
            frame = worker.latest()
            if frame is not None:
                st.session_state.frame_image = frame

            st.session_state.current_alert = (
                worker.state["current_alert"] or st.session_state.current_alert
            )
            st.session_state.detected_pairs = worker.state["pairs"]
            st.session_state.frame_count = worker.state["processed_count"]
            st.session_state.processing_fps = worker.state["fps"]
            st.session_state.alert_history = worker.state["alert_history"]

            if worker.state["finished"]:
                st.session_state.run = False
                if _ACTIVE_WORKER is worker:
                    _ACTIVE_WORKER = None
                if worker.state["error"]:
                    st.error("Processing stopped: " + worker.state["error"])
                elif mode == MODE_VIDEO:
                    st.success("Reached the end of the video.")
            else:
                time.sleep(0.03)
                st.rerun()


if __name__ == "__main__":
    main()