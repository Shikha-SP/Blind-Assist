# Netra

[![CI](https://github.com/Shikha-SP/Blind-Assist/actions/workflows/ci.yml/badge.svg)](https://github.com/Shikha-SP/Blind-Assist/actions/workflows/ci.yml)

**Netra** is a smartphone-based AI research project designed to assist visually impaired pedestrians with everyday challenges such as navigating unfamiliar places, identifying obstacles, and remaining aware of hazards around them.

While smart canes and other assistive technologies exist, they can be expensive and difficult to access—especially in countries like Nepal, where the cost of specialized assistive devices can be significant compared to average income. Since smartphones are already widely available, **Netra** explores whether a regular smartphone can provide some of these capabilities through GPS, computer vision, and voice feedback, working alongside traditional mobility aids rather than replacing them.

## Key Features

- **Voice-first control** — press and hold anywhere to talk, or use the on-screen microphone button when TalkBack is running.
- **Walking navigation** — OpenStreetMap routing with compass-aware guidance ("the turn is on your right"), pedestrian-scale callouts, and off-route detection against the real road geometry.
- **A familiar voice** — Netra speaks with the phone's own text-to-speech, the voice users already know from TalkBack. Any installed English voice can be picked in Settings or by saying "change your voice".
- **On-device understanding** — FunctionGemma 270M (via LiteRT-LM) for unusual phrasing. No cloud API keys.
- **Screen-reader correct** — works with TalkBack on *or* off, with the interaction model changing to suit.

## How command understanding works

Two layers, fastest first:

1. **`IntentRouter`** — deterministic, token-based, fuzzy matching over a context-aware intent table. Scores every alternative the speech recognizer returns, not just the top one. Resolves a typical command in **under 25 ms**.
2. **FunctionGemma 270M** — consulted only when the rules are not confident. Costs **4–8 seconds** per turn on a Galaxy A24, so it is a fallback, not the main path, and can be switched off in Settings.

`IntentRouter` is pure Kotlin with no Android dependencies, so the whole table is covered by JVM unit tests (`IntentRouterTest`). The same is true of the navigation maths (`Geo`, `NavigationEngine`).

## Tech Stack

- **Language**: Kotlin
- **UI Framework**: Jetpack Compose
- **Target Platform**: Android (minSdk 24, targetSdk 37)
- **Speech out**: Android TextToSpeech (the phone's engine and voices, Indian English preferred in South Asia)
- **Speech in**: Android `SpeechRecognizer` (retries offline on network failure)
- **Maps & routing**: Nominatim geocoding + OSRM routes, osmdroid map
- **Computer vision** (in progress): YOLO-based hazard detection, trained in `ml/`

## Repository layout

| Path | What's there |
| --- | --- |
| `app/` | The Android app (`io.github.shikhasp.netra`) |
| `ml/` | Python laptop prototype, dataset config, model training, tests |
| `scripts/` | `push-models.sh` — copies the FunctionGemma model onto a phone |
| `docs/` | [Architecture](docs/architecture.md), [setup](docs/setup.md), [decision log](docs/decisions.md) |

Inside the app, code is grouped by feature:

```
io.github.shikhasp.netra
├── core/      geo, location, settings, speech, feedback
├── feature/   home, voice, assistant, navigation, camera, settings
└── ui/        theme, shared components
```

## Getting started

1. Clone the repository and open it in **Android Studio**:
   ```bash
   git clone https://github.com/Shikha-SP/Blind-Assist.git
   ```
2. Connect a phone with USB debugging on and press **Run**.
3. Optionally push the FunctionGemma model (it is not in the APK or in Git):
   ```bash
   scripts/push-models.sh
   ```
   Without it Netra understands plain commands only.

Full instructions, including phone setup, model files and instrumented
tests, are in [docs/setup.md](docs/setup.md).

## Development

```bash
./gradlew spotlessApply              # format (ktlint, rules in .editorconfig)
./gradlew :app:testDebugUnitTest     # unit tests
./gradlew :app:assembleDebug         # build
```

Unit tests cover intent routing, geodesic maths, turn-by-turn progress
(arrival, off-route and GPS-quality handling), place resolution, spoken
distance/duration wording and speech chunking. CI runs formatting, tests and
the build on every push, plus the `ml/` tests.

Debug builds accept text as if it had been heard, so voice flows can be
tested without speaking:

```bash
adb shell am broadcast -a io.github.shikhasp.netra.DEBUG_SAY --es text "take me to naxal bhatai"
```
