<p align="center"><img src="docs/images/netra-logo.png" width="240" alt="Netra logo: an eye in navy and teal"></p>

# Netra

[![CI](https://github.com/Shikha-SP/Blind-Assist/actions/workflows/ci.yml/badge.svg)](https://github.com/Shikha-SP/Blind-Assist/actions/workflows/ci.yml)

**Netra** is a smartphone-based AI research project designed to assist visually impaired pedestrians with everyday challenges such as navigating unfamiliar places, identifying obstacles, and remaining aware of hazards around them.

While smart canes and other assistive technologies exist, they can be expensive and difficult to access—especially in countries like Nepal, where the cost of specialized assistive devices can be significant compared to average income. Since smartphones are already widely available, **Netra** explores whether a regular smartphone can provide some of these capabilities through GPS, computer vision, and voice feedback, working alongside traditional mobility aids rather than replacing them.

## Key Features

- **Made for every level of sight** — most visually impaired people have some vision, so nothing is assumed. Visual and audio can each be turned on or off, with three colour themes (light, dark, yellow on black), text from 85 % to 200 %, bold text, bigger buttons and an optional camera picture. A short first-run setup asks once, read aloud step by step.
- **Opens with the power button** — Netra can be chosen as the phone's digital assistant app, so holding the power button opens it already listening. Switch back to Gemini any time.
- **Voice-first control** — hold anywhere on the screen to talk, or use the Talk to Netra bar, which also works with TalkBack. Everything that can be said can also be tapped, and the reverse.
- **Walking navigation** — keeps going with the phone locked in a pocket. OpenStreetMap routing with compass-aware guidance ("the turn is on your right"), pedestrian-scale callouts and off-route detection against the real road geometry. Destinations can be spoken or typed.
- **Answers questions** — spoken or typed, as a conversation. Google Gemini when online, with Wikipedia and the on-device rules as the offline fallback. Only text is sent, never audio, and it can be switched off.
- **Everyday questions answered on the phone** — battery, internet, whether location is on, and the weather ("will it rain today?"). Gemini answers start speaking after the first sentence instead of waiting for the whole reply.
- **Precise "where am I?"** — a fresh high-accuracy GPS fix, then the street or corner you're on, the nearest landmarks with distance and direction ("Bhatbhateni is 30 meters away, on your right"), which way you're facing and how accurate the fix is.
- **Landmarks nearby** — "what's nearby?" lists the closest named places with distance and direction, and on a route Netra mentions places as you pass them ("Passing Sanima Bank, on your right").
- **Saved places** — "save this place as home", then "take me home". Kept on the phone, listed by voice or in Settings.
- **Finds places nearby** — "is there a pharmacy near me?" searches OpenStreetMap around you, says how far and which way, and offers to take you there.
- **Emergency help** — say "I need help" and, after a five-second chance to cancel, Netra texts a chosen contact a map link to where you are, then offers to call them.
- **Tells rupee notes apart** — "what note is this?" opens the camera and Netra says the note ("One hundred rupees") once a few frames in a row agree, turning the light on by itself when it's dark. A MobileNetV3 image classifier fine-tuned on Nepali notes ([ml/currency](ml/currency)) and run on the phone with LiteRT.
- **Calls anyone by name** — "call Biru dai" finds the closest-sounding contact with a small neural network trained in Python with scikit-learn ([ml/name_matching](ml/name_matching)) and run on the phone, so "call Viru" still calls Biru. When unsure it asks "did you mean …?" first.
- **A familiar voice** — the phone's own text-to-speech, the voice users already know from TalkBack. With Audio off, every message has a speaker button instead.
- **Screen-reader correct** — works with TalkBack on *or* off, with the interaction model changing to suit. Typeface: Atkinson Hyperlegible Next.

## How command understanding works

Fastest and most private first:

1. **`IntentRouter` and `SmallTalk`** — deterministic, token-based matching over a context-aware intent table, plus instant replies to greetings and thanks. Scores every alternative the speech recognizer returns. Under **25 ms**, entirely on the phone.
2. **Gemini Flash-Lite** (online) — only when the rules aren't confident, or for a question. One call either picks a command or answers. Needs a free API key in `local.properties` ([setup](docs/setup.md#online-answers-gemini)).
3. **FunctionGemma 270M** (offline, optional) — the on-device fallback for unusual phrasing without internet. Takes several seconds, so it can be switched off.

`IntentRouter` and `SmallTalk` are pure Kotlin with no Android dependencies, so they are covered by JVM unit tests. The same is true of the navigation maths (`Geo`, `NavigationEngine`).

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
├── feature/   home, onboarding, explore, emergency, voice, assistant, navigation, camera, money, settings
└── ui/        theme, icons, shared components, previews
```

## Getting started

1. Clone the repository and open it in **Android Studio**:
   ```bash
   git clone https://github.com/Shikha-SP/Blind-Assist.git
   ```
2. Connect a phone with USB debugging on and press **Run**.
3. Optionally add a Gemini API key to `local.properties` for online answers
   (`GEMINI_API_KEY=...`, see [setup](docs/setup.md#online-answers-gemini)).
4. Optionally push the FunctionGemma model (it is not in the APK or in Git):
   ```bash
   scripts/push-models.sh
   ```
   Without either, Netra understands plain commands and answers
   "what is" questions from Wikipedia.

Full instructions, including phone setup, model files and instrumented
tests, are in [docs/setup.md](docs/setup.md).

## Development

```bash
./gradlew spotlessApply              # format (ktlint, rules in .editorconfig)
./gradlew :app:testDebugUnitTest     # unit tests
./gradlew :app:assembleDebug         # build
```

Unit tests cover intent routing, small talk, geodesic maths, turn-by-turn progress
(arrival, off-route and GPS-quality handling), place resolution, spoken
distance/duration wording and speech chunking. CI runs formatting, tests and
the build on every push, plus the `ml/` tests.

Debug builds accept text as if it had been heard, so voice flows can be
tested without speaking:

```bash
adb shell am broadcast -a io.github.shikhasp.netra.DEBUG_SAY --es text "take me to naxal bhatai"
```
