# Development setup

## Tools

* Android Studio (recent stable) with the Android SDK. Gradle downloads the
  JDK it needs (see `gradle/gradle-daemon-jvm.properties`).
* Git, plus Git Bash on Windows for `scripts/push-models.sh`.
* Python 3.12 for `ml/` (see [ml/README.md](../ml/README.md)).

## Build and test

```bash
./gradlew spotlessApply              # format the code (run before committing)
./gradlew :app:testDebugUnitTest     # JVM unit tests
./gradlew :app:assembleDebug         # debug APKs, one per ABI
```

On Windows PowerShell use `.\gradlew.bat` instead of `./gradlew`.

CI runs `spotlessCheck`, the unit tests and the debug build on every push.

## Setting up a test phone

1. **Developer options:** Settings → About phone (Samsung: → Software
   information) → tap *Build number* 7 times.
2. **USB debugging:** Developer options → USB debugging on.
   * Samsung phones with **Auto Blocker** on block USB debugging. Turn it off
     under Settings → Security and privacy → Auto Blocker while developing.
   * Xiaomi / Redmi / POCO: also turn on *Install via USB* and *USB debugging
     (Security settings)*.
3. **Connect:** use a data cable, pick *Transferring files* if asked, accept
   "Allow USB debugging?" with *Always allow*. Check with `adb devices`; the
   phone should be listed as `device`, not `unauthorized`.
4. **Install:** press Run in Android Studio. It installs the APK that matches
   the phone's ABI. From the command line:

   ```bash
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-arm64-v8a-debug.apk
   ```

5. **Push the model weights** (see below), then force-stop and reopen Netra.
6. Allow microphone, precise location and camera when Netra asks.

Current test phone: Samsung Galaxy A57 (arm64-v8a). Earlier timings in code
comments were measured on a Galaxy A24.

## Model weights

The Piper voice and the FunctionGemma bundle are too large for the APK and
are not in Git. Keep them in a folder outside the repo (not in Windows'
Temp folder, which gets cleaned):

```
<MODEL_SRC_DIR>/
├── functiongemma.litertlm
└── piper_x/vits-piper-en_US-lessac-medium/
    ├── en_US-lessac-medium.onnx
    ├── tokens.txt
    └── espeak-ng-data/
```

Push them with Git Bash after installing the app:

```bash
scripts/push-models.sh ~/NetraModels       # voice + LLM
SKIP_LLM=1 scripts/push-models.sh ~/NetraModels   # voice only
VOICE=en_US-amy-low scripts/push-models.sh ~/NetraModels
```

Voices come from the
[sherpa-onnx TTS releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models).

**Uninstalling the app deletes the weights.** So does
`./gradlew connectedAndroidTest`, which uninstalls when it finishes; run
instrumented tests by hand instead:

```bash
./gradlew :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w \
  -e class io.github.shikhasp.netra.feature.assistant.RouterLatencyBenchmark \
  io.github.shikhasp.netra.test/androidx.test.runner.AndroidJUnitRunner
```

## Testing voice flows without speaking

Debug builds accept text as if it had been heard:

```bash
adb shell am broadcast -a io.github.shikhasp.netra.DEBUG_SAY --es text "take me to naxal bhatai"
# several recognizer alternatives, best first:
adb shell am broadcast -a io.github.shikhasp.netra.DEBUG_SAY --es text "naxal bhatai|naxal bhat bhateni"
```
