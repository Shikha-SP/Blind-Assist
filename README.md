# Netra (Blind Assist)

**Netra** is a smartphone-based AI research project designed to assist visually impaired pedestrians with everyday challenges such as navigating unfamiliar places, identifying obstacles, and remaining aware of hazards around them.

While smart canes and other assistive technologies exist, they can be expensive and difficult to access—especially in countries like Nepal, where the cost of specialized assistive devices can be significant compared to average income. Since smartphones are already widely available, **Netra** explores whether a regular smartphone can provide some of these capabilities through GPS, computer vision, and voice feedback, working alongside traditional mobility aids rather than replacing them.

## Key Features

- **Voice-first control** — press and hold anywhere to talk, or use the on-screen microphone button when TalkBack is running.
- **Walking navigation** — OpenStreetMap routing with compass-aware guidance ("the turn is on your right"), pedestrian-scale callouts, and off-route detection against the real road geometry.
- **Offline speech** — Piper (via sherpa-onnx) for the voice, FunctionGemma 270M (via LiteRT-LM) for unusual phrasing. No cloud API keys.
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
- **Speech out**: sherpa-onnx / Piper, with the system TextToSpeech as a fallback
- **Speech in**: Android `SpeechRecognizer` (retries offline on network failure)
- **Maps & routing**: Nominatim geocoding + OSRM walking routes

## Getting Started

1. Clone the repository:
   ```bash
   git clone https://github.com/Shikha-SP/Blind-Assist.git
   ```
2. Open the project in **Android Studio** and sync Gradle.
3. Build and install. APKs are split per ABI, so install the one matching your device:
   ```bash
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```
4. **Push the model weights** (see below). Without them the app falls back to the system voice and rule-based understanding only.

## Model weights

The Piper voice (~63 MB) and the FunctionGemma bundle (~297 MB) are **not** in the repository or the APK. They live in the app's private storage and are pushed separately:

```bash
scripts/push-models.sh [MODEL_SRC_DIR]
```

Expected layout under `MODEL_SRC_DIR`:

```
functiongemma.litertlm
piper_x/vits-piper-en_US-lessac-medium/
    en_US-lessac-medium.onnx
    tokens.txt
    espeak-ng-data/
```

Voices come from the [sherpa-onnx TTS releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models) (`vits-piper-<name>.tar.bz2`). Pick one with `VOICE=<name>`; `SKIP_LLM=1` pushes only the voice. The app uses the highest-quality voice it finds (`-high` > `-medium` > `-low`), so pushing a better voice next to an old one upgrades it. Settings also has **Use the phone's voice**, which switches to Google's or Samsung's text-to-speech; you can also say "use the phone voice" or "use Netra's voice".

> **Uninstalling the app deletes these files.** In particular, `./gradlew connectedAndroidTest` uninstalls both APKs when it finishes, which wipes them. Run instrumented tests manually instead:
>
> ```bash
> ./gradlew :app:assembleDebugAndroidTest
> adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
> adb shell am instrument -w -e class com.example.blindassist.RouterLatencyBenchmark \
>   com.example.blindassist.test/androidx.test.runner.AndroidJUnitRunner
> ```

## Driving the app from adb (debug builds)

Debug builds accept text as if it had been heard, so a flow can be tested without speaking:

```bash
adb shell am broadcast -a com.example.blindassist.DEBUG_SAY --es text "take me to naxal bhatai"
# several recognizer alternatives, best first:
adb shell am broadcast -a com.example.blindassist.DEBUG_SAY --es text "naxal bhatai|naxal bhat bhateni"
```

## Tests

```bash
./gradlew :app:testDebugUnitTest
```

Covers intent routing, geodesic maths, turn-by-turn progress (including arrival, off-route and GPS-quality handling), distance/duration wording, and speech chunking.
