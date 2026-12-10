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

5. **Push the FunctionGemma model** (see below), then force-stop and reopen Netra.
6. Allow microphone, precise location and camera when Netra asks.

Current test phone: Samsung Galaxy A57 (arm64-v8a). Earlier timings in code
comments were measured on a Galaxy A24.

## Voice

Netra speaks with the phone's own text-to-speech. For the best result install
or update **Speech Recognition & Synthesis from Google** and choose it under
Settings → General management → Text-to-speech → Preferred engine (Samsung).
In Netra, **Settings → Next voice** (or saying "change your voice") steps
through the installed English voices; **More voices** opens Android's voice
settings to download others.

## Online answers (Gemini)

Netra uses Google Gemini, when the phone is online, to answer questions and
to understand anything the on-device rules can't. Without a key it still
works, just offline only.

1. Go to [Google AI Studio](https://aistudio.google.com/apikey), sign in and
   create an API key. The free tier needs no card.
2. Open `local.properties` in the project root (Android Studio creates it;
   it is in `.gitignore`, so it never goes to GitHub) and add:

   ```properties
   GEMINI_API_KEY=paste-your-key-here
   ```

   Optionally `GEMINI_MODEL=...` to use a different model. The default is
   `gemini-3.5-flash-lite`; if that is ever retired Netra falls back to
   `gemini-flash-lite-latest`.
3. Sync Gradle and run the app. Settings, Understanding you, Online answers
   should no longer say a key is needed.

The free tier allowed about 500 Flash-Lite requests a day in late 2026
(per project, reset at midnight Pacific time). Only questions and unclear
commands use it. If the limit is hit, or there is no internet, Netra falls
back to the rules, Wikipedia and the offline model. Check the live limits in
AI Studio. On the free tier Google may use the text sent to improve its
products; audio is never sent.

To see what's happening: `adb logcat -s GeminiAssistant CommandProcessor`.

## Khalti (paying for Netra Plus)

Optional. Without a key, Netra Plus is a free demo. With one, "Get Netra
Plus" pays through Khalti's ePayment gateway, in its sandbox, where nothing
is real money.

1. Sign up as a merchant at <https://test-admin.khalti.com> (the sandbox
   login code is `987654`).
2. Copy the **live secret key** shown there (in the sandbox it is a test key
   despite the name) into `local.properties`:

   ```properties
   KHALTI_SECRET_KEY=paste-your-key-here
   ```

3. Sync Gradle and run. On Khalti's page use Khalti ID `9800000001`, MPIN
   `1111` and code `987654`; Netra reads these out too. The price is under
   Khalti's Rs 999 test limit.

A secret key inside an app is only acceptable for a test account: a real
Netra would start and check payments from its own server. Set
`KHALTI_BASE_URL` only to point at Khalti's live API.

To see what's happening: `adb logcat -s Khalti Netra`.

## FunctionGemma model

The FunctionGemma bundle (~300 MB) is too large for the APK and is not in Git.
Keep it outside the repo — not in Windows' Temp folder, which gets cleaned —
as `~/NetraModels/functiongemma.litertlm`, and push it with Git Bash after
installing the app:

```bash
scripts/push-models.sh              # uses ~/NetraModels
scripts/push-models.sh /other/dir   # or a different folder
```

Without it Netra still works, with rule-based command understanding only.

**Uninstalling the app deletes the model.** So does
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
