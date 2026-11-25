# Netra — ML and laptop prototype

This folder holds the Python side of Netra:

* `src/` — the original laptop prototype (Streamlit + YOLOv8): camera/video
  input, object detection, left/centre/right position, rough distance and
  spoken alerts. It is how the detection and alert logic was tried out before
  it moves into the Android app.
* `name_matching/` — the scikit-learn model that matches a misheard name
  ("call Viru") to the right contact. Trained here, run in the app. See its
  [README](name_matching/README.md).
* `training/` — dataset config and training scripts (local smoke test and
  Google Colab) for the custom hazard model.
* `tests/` — unit tests for the pure logic (position, distance, alerts, GPS,
  geocoding). They run in CI on every push.
* `datasets/`, `runs/`, `models/` — local only, ignored by Git (see
  `.gitignore`). Large data and weights never go into the repository.

All commands below are run from this `ml/` folder.

---

## Laptop prototype

A first prototype for a smartphone-based AI pedestrian assistance system for
visually impaired users. It uses your laptop webcam **or** a video file and
gives real-time text alerts and offline spoken warnings about objects and
their position.

This is intentionally simple: no Android app yet, no custom training, no
navigation. What it includes today: camera/video + pretrained YOLO + position
logic + rough distance estimates + alerts + offline text-to-speech + basic
(network-based) location.

## What it does

1. Takes input from your **webcam** or an uploaded **MP4/MOV/AVI** file.
2. Runs object detection on every frame using a pretrained lightweight YOLO
   model (`yolov8n.pt`, downloaded automatically by `ultralytics` on first run).
3. Decides if each detected object is on the **left**, **center**, or **right**
   of the view (by splitting the frame width into three regions).
4. Estimates a rough **distance** to each object (from bounding-box size,
   assuming an average real-world height for that class — see "Distance
   estimation" below).
5. Ranks relevant objects by risk (a confident object dead ahead **and
   close by** is the most dangerous), and prints **and speaks** the top
   two as short warnings:

   ```
   Person ahead, about 2 meters
   Motorcycle on the left, about 5 meters
   Car on the right, very close
   ```

6. Shows the video/camera feed with bounding boxes, class names, confidence,
   position and distance, plus a detection panel with a summary and an alert
   history.

Frames are read and processed on a **background thread**, so the feed stays
smooth; the interface merely shows the newest processed frame.

Only objects relevant to pedestrian safety are spoken: people, vehicles
(car, motorcycle, bicycle, bus, truck), and hazards (pothole, stairs,
obstacle), plus common furniture a blind person could bump into (chair,
sofa, bench, dining table, potted plant). Everything else is drawn on the
feed but stays silent.

> Note: `pothole`, `stairs` and `obstacle` are not detectable by the default
> COCO YOLO model. The alert logic already understands them once a model that
> detects them is used.

Alerts are throttled: the same warning is only spoken again after a few
seconds (cooldown), so you are not spammed on every frame. The sidebar has
a **Voice rate** slider and a **Test voice** button so you can adjust and
verify the speech on demand.

Each spoken message uses a fresh text-to-speech engine instance. On
Windows, reusing one `pyttsx3` engine across multiple messages is a known
bug that makes it speak once and then go silent with no error — a fresh
engine per message avoids that entirely.

The sidebar's **Performance** control ("Run detection every N frames")
trades detection frequency for a smoother feed: object detection is the
slow step on a CPU-only laptop, so above 1 it skips detection on some
frames (redrawing the last known boxes) while every frame is still read
and displayed, so the video itself never looks laggy even at a lower
detection rate. Detection also now runs at a smaller inference size
(384px instead of ultralytics' 640px default) for a further speed-up.

The interface also shows a **Location** section (**Get My Location** and
**Where am I?** buttons) and a **System Status** section (camera, AI model
and location availability).

## Distance estimation — current state

`src/distance.py` is a **pure, self-contained module** (no knowledge of
detection, position or alert logic — same pattern as `spatial.py`) that
turns a bounding box into a rough distance in metres.

### How it works

* For classes with a roughly constant real-world height (person, vehicles,
  common furniture), distance is estimated with the standard pinhole-camera
  formula: `distance_m = (real_height_m * focal_length_px) / box_height_px`.
  A taller bounding box means the object is closer.
* `focal_length_px` is derived from the frame width and an assumed camera
  **field of view** (default 60°, adjustable with the sidebar's **Camera
  field of view** slider) — `calibrate_focal_length_px()`.
* Classes with no fixed height (`pothole`, `obstacle`) have no distance
  estimate; only the position is reported for them.
* Distances feed into both the spoken message (*"Person ahead, about 2
  meters"*, or *"very close"* under 1 meter) and the risk ranking: a closer
  object is prioritized over a farther one of similar confidence.

### Honest limitation

* This is a **rough, single-camera estimate**, not a depth sensor: it
  assumes the object is upright, fully visible, and close to the assumed
  average height for its class. Expect 20-30% error — enough to distinguish
  "very close" from "far away", not an exact figure.
* The field-of-view slider is a manual calibration knob. If a known object
  at a known distance reads noticeably wrong, adjust it until it looks
  right for your camera.

## Location (GPS) — current state

`src/gps.py` is a **self-contained location module** with no knowledge of the
detection code, so the current laptop version can be swapped for Android's
native location API later without touching anything else.

### What it does right now

* `gps.get_location()` returns a `LocationResult` with `latitude`,
  `longitude`, `provider`, `accuracy_meters`, `timestamp`, `ok` and a human
  `message` — or a clear, non-crashing error result.
* **On the laptop** there is no Python API for a GPS chip, so location comes
  from a **free, keyless network/IP service** (`ip-api.com`, falling back to
  `ipapi.co`). It is clearly labelled *"network (IP-based, approximate)"* —
  it is never presented as device GPS and never as a street address.
* The UI shows current coordinates and a **Get My Location** button. The
  **Where am I?** button speaks a **place name**, e.g. *"You are near
  Kartavya Path."*, using the reverse geocoding described below — falling
  back to *"Current location: latitude 28.61, longitude 77.21. Place name
  unavailable."* if the place lookup itself fails.
* If no location service can be reached (offline/blocked/timeout), the app
  shows "Location unavailable" and never crashes.

### Honest limitation (laptop testing)

* Coordinates are estimated from your **Internet connection**, not a GPS
  chip, so they can be a few km off and are wrong without an Internet
  connection. That is fine for testing the UI flow, not for real guidance.
* Accuracy is reported as `None` because the IP services don't provide it.
* The place name comes from `src/geocode.py` (see below) — it is a separate
  lookup from the coordinates and can fail independently.

## Reverse geocoding (place names) — current state

`src/geocode.py` is a **separate module from `gps.py`** — it only turns
coordinates into a name, and never touches raw GPS/IP acquisition — so the
"Where am I?" feature can speak a place instead of numbers without either
module needing to know about the other.

* `geocode.reverse_geocode(lat, lon)` calls the free, keyless **OpenStreetMap
  Nominatim** API and returns a `PlaceResult` (`name`, `ok`, `message`) —
  never an exception.
* It prefers a short, speakable part of the address (road, neighbourhood,
  suburb, town, city, ...) over Nominatim's full comma-separated
  `display_name`.
* Nominatim's usage policy requires a descriptive `User-Agent` instead of an
  API key, and is meant for light/occasional use — one lookup per button
  press, not continuous tracking.
* If the lookup fails (offline, rate-limited, no address for that spot), the
  UI and speech fall back to plain coordinates rather than staying silent.

### How it becomes real (Android)

In the phone app, `gps.py`'s `get_location()` is replaced by a thin wrapper
around Android's native `LocationManager`:

| Android                              | Blind Assist `LocationResult`   |
| ------------------------------------ | ------------------------------- |
| `Location.getLatitude()`             | `latitude`                      |
| `Location.getLongitude()`            | `longitude`                     |
| `Location.getAccuracy()`             | `accuracy_meters`               |
| `Location.getProvider()`             | `provider` ("gps"/"network")    |
| `Location.getTime()`                 | `timestamp`                     |
| Async callback / permission denied   | `ok=False` result, no crash     |

Nothing else in the prototype needs to change: the Streamlit UI and `Where
am I?` response only read the `LocationResult`.

## Roadmap note — custom training data

The default COCO YOLO cannot see `stairs`, `potholes` or trash bins. The
training set is the public Roboflow Universe dataset
**"blind assit walk street complete"** (esera, CC BY 4.0, 3,574 images):
classes `escaliers` (stairs), `poteau` (pole), `poubelles` (trash bins).
https://universe.roboflow.com/esera/blind-assit-walk-street-complete

The whole pipeline is **free** (verified, no paid APIs):

1. **Download**: sign in with a *free* Roboflow account, then
   *Download Dataset -> YOLOv8* as a ZIP from the dataset page (no API key).
2. **Smoke test on CPU**: `training\train_local.py` trains a 40-image slice,
   5 epochs on this laptop in a few minutes.
3. **Real training**: upload `training\train_colab.ipynb` to
   **Google Colab** and run on the free T4 GPU (~3,500 images, 50 epochs —
   within the free session limit).
4. **Use it**: drop `best.pt` in the project root; the app sidebar shows
   a **Model** picker so `stairs`/`pole`/`trash_bin` warnings light up.

Full details: `training/README.md`.

## Roadmap — free mapping/navigation (OpenStreetMap)

In support of the final app (map + "from here to here" navigation), all
remaining pieces can also be free, verified:

* **Reverse geocoding** ("Where am I?" -> place name) is already implemented
  — see `src/geocode.py` above. **Destination -> coordinates** (forward
  geocoding, for "navigate to X") would reuse the same free Nominatim API,
  in the same module.
* **Walking routes**: a free OSRM public server (no key) computes
  turn-by-turn walking directions from GPS fixes.
* **Voice input**: speech-to-text can also be free (e.g. Google Web Speech
  in the browser prototype; on Android, the native speech recogniser).
* **On Android**: `gps.py` (location) and the router are each replaced with
  the equivalent native/free APIs; `geocode.py` (already a plain HTTP call)
  and obstacle warnings (`detector.py` + `alerts.py`) already work unchanged.

## Project layout

| File                    | Responsibility                                        |
| ----------------------- | ----------------------------------------------------- |
| `src/app.py`            | Streamlit UI: input modes, feed, detection panel      |
| `src/main.py`           | Optional command-line webcam loop                     |
| `src/detector.py`       | Loads YOLO, returns class name, confidence, box, center |
| `src/spatial.py`        | Pure left/center/right logic, one reusable function   |
| `src/distance.py`       | Pure box-size -> distance-in-metres estimate          |
| `src/alerts.py`         | Alert selection, cooldown and text-to-speech          |
| `src/gps.py`            | Location acquisition (swappable for Android GPS)     |
| `src/geocode.py`        | Coordinates -> human place name (Nominatim)           |
| `tests/test_spatial.py` | Unit tests for the position logic                     |
| `tests/test_distance.py`| Unit tests for the distance estimation logic          |
| `tests/test_alerts.py`  | Unit tests for alert ranking, cooldown and messages   |
| `tests/test_gps.py`     | Unit tests for the location module (mocked)           |
| `tests/test_geocode.py` | Unit tests for the reverse geocoding module (mocked)  |

Both input modes reuse the same `detector.py`, `spatial.py`, `distance.py`
and `alerts.py`.

## Setup

### 1. Create a virtual environment

Run this from the `ml` folder:

```powershell
python -m venv .venv
```

### 2. Activate it

```powershell
.venv\Scripts\Activate.ps1
```

### 3. Install the dependencies

```powershell
pip install -r requirements.txt
```

> `requirements.txt` contains `ultralytics`, `opencv-python`, `pyttsx3` and
> `streamlit`. Installing `ultralytics` also pulls in PyTorch and NumPy. On
> your first run the YOLO weights are downloaded automatically.

## Run the Streamlit app

From the project root:

```powershell
streamlit run src\app.py
```

Your browser opens at `http://localhost:8501`.

### Using webcam mode

1. In the sidebar, keep **Live Camera** selected.
2. Press **Start**. The feed appears with bounding boxes and position tags.
3. Relevant objects are spoken aloud and shown as "Current alert".
4. Press **Stop** to pause, or **Reset** to close the camera and clear the panel.

### Uploading an MP4

1. Put a test clip in `videos\` (or anywhere you like).
2. In the sidebar, select **MP4 Video**.
3. Use **Choose a video file** to upload an `.mp4`, `.mov` or `.avi`.
4. Press **Start**. The video plays through the same detector as the webcam,
   with bounding boxes, position tags, progress bar and audio alerts.
5. Use **Stop** to pause and **Reset** to start over.

## Run the command-line webcam loop (optional)

```powershell
python src\main.py
```

Press **Q** in the video window to quit.

## Run the tests

```powershell
pip install pytest   # only needed once, not part of requirements.txt
pytest tests\ -v
```

## How the data flows

1. The **input** is a frame from the webcam or the video file.
2. `Detector.detect(frame)` returns detections: class name, confidence,
   bounding box `(x1, y1, x2, y2)` and box center.
3. `classify_position(center_x, width)` returns `"left"`, `"center"` or
   `"right"`.
4. `estimate_distance_meters(class_name, box, focal_length_px)` returns a
   rough distance in metres, or `None` for classes with no known height.
5. `AlertEngine.update(...)` keeps only relevant objects, ranks them by
   risk (confidence weighted by how central and how close they are), builds
   messages like `"Person ahead, about 2 meters"`, and uses a per-message
   cooldown so the same warning is not repeated every frame.
6. `SpeechEngine.speak(message)` reads the warning aloud on a background
   thread (no audio device? it stays silent and just logs; a failed
   utterance re-initialises and retries).
7. The processed frame (with boxes) is shown, and the detection panel is
   updated.
8. **Location** is a separate path: `gps.get_location()` is called on demand
   (Get My Location / Where am I?) and its result is stored in the app
   state. On success, `geocode.reverse_geocode(lat, lon)` turns it into a
   place name for display and for the "Where am I?" speech; if that lookup
   fails, the speech falls back to plain coordinates instead of staying
   silent. Either failure produces a readable message, never an exception.

The `gps` and `geocode` modules are independent of the detection/alerts
side (and of each other's internals): `gps` never imports `detector`/
`spatial`/`alerts`, and `geocode` only ever takes a lat/lon in and a place
name out, so either can be swapped (e.g. for Android's native
`LocationManager`) as a one-file change.