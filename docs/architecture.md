# Architecture

Netra is a single-module Android app (Kotlin, Jetpack Compose) with a Python
workspace in `ml/` for the computer-vision work.

## Repository layout

```
.
├── app/                 Android app
├── ml/                  Python prototype, dataset config, training, tests
├── scripts/             Developer scripts (push model weights to a phone)
├── docs/                Architecture, setup and decision log
└── .github/workflows/   CI: formatting, unit tests, debug build, ML tests
```

## Package layout

Everything lives under `io.github.shikhasp.netra` in `app/src/main/java/`.
Tests mirror the same packages under `app/src/test/` and `app/src/androidTest/`.

```
MainActivity.kt        Compose host, permission requests, debug speech hook
NetraViewModel.kt      Keeps NetraController alive across rotation / theme changes
NetraController.kt     App state and orchestration: screens, listening, speech, navigation

core/                  Shared building blocks. No feature code.
  geo/                 LatLon, Geo (distance, bearing, polyline maths)
  location/            LocationHelper (fused location), HeadingProvider (compass)
  settings/            Prefs, NetraSettings (theme, text size, feedback choices as Compose state)
  speech/              TtsManager (phone's text-to-speech), VoiceRecognizer, SpokenUnits
  feedback/            Earcons, Haptics
  device/              PhoneStatus (battery, internet, location answers)
  net/                 OverpassClient (OpenStreetMap queries across several servers)

feature/               One package per thing the user can do.
  home/                HomeScreen, AudioOnlyHome, MenuOption
  explore/             ExploreScreen (more tools; unbuilt ones are marked coming soon)
  onboarding/          OnboardingScreen, OnboardingStep (first-run setup)
  emergency/           EmergencyScreen, EmergencyMessage, PickPhoneContact ("I need help")
  calls/               CallRequest, ContactMatcher, NameModel (+ generated NameModelWeights),
                       NameFeatures, PhoneContacts ("call Biru")
  nearby/              NearbyCategories, NearbySearch (Overpass), NearbyAnswer ("pharmacy near me")
  weather/             WeatherService (Open-Meteo), WeatherReport
  whereami/            WhereAmIAnswer, SurroundingsSearch (Overpass), NominatimReverse ("where am I?"),
                       NearbyLandmarks, LandmarkCallouts ("what's nearby?", places passed on a route)
  places/              SavedPlaces ("save this place as home")
  voice/               IntentRouter (rule-based command understanding), QuestionParser, EchoFilter
  assistant/           CommandProcessor, FunctionGemmaManager (on-device LLM), Wikipedia, AnswerScreen
  navigation/          NavigationEngine, NavigationState, RoutingManager, RouteModels,
                       PlaceResolver, Gazetteer, LearnedPlaces, NavigationScreen
  camera/              CameraPreview (with a FrameAnalyzer hook, torch), CameraScreen
  money/               CurrencyClassifier (LiteRT), NoteVoter, MoneyReader, MoneyScreen ("what note is this?")
  settings/            SettingsScreen

ui/                    Shared UI with no feature knowledge.
  components/          Buttons, Cards, TalkBar, BottomBar, SettingsControls, Banners, Headings
  icons/               NetraIcons (outline icons drawn from the design file)
  theme/               NetraColors (3 palettes), Atkinson typography, NetraDimens, NetraTheme
  preview/             Android Studio previews of the main screens in each theme
  Accessibility.kt     TalkBack detection
  HoldToTalk.kt        The press-and-hold-anywhere gesture
```

### Dependency rules

* `core/` never imports from `feature/` or `ui/`.
* `ui/` never imports from `feature/`.
* `feature/` packages may use `core/` and `ui/`. Cross-feature use is kept to
  small pure helpers (today: `navigation` uses `IntentRouter.tokenize`, and
  `voice` uses `NearbyCategories` to recognise "nearest pharmacy").
* Logic that can be pure Kotlin stays free of `android.*` so it runs as a
  plain JVM unit test: `Geo`, `SpokenUnits`, `IntentRouter`, `QuestionParser`,
  `EchoFilter`, `NavigationEngine`, `Gazetteer`, `PlaceResolver`, `LearnedPlaces`,
  `NearbyCategories`, `NearbyAnswer`.

## UI conventions

* Screens read colours and sizes from `NetraTheme.colors` / `NetraTheme.dimens`,
  never hard-coded values, so all three themes and "Bigger buttons" work everywhere.
* Every icon sits next to a text label and is hidden from TalkBack.
* Tappable things are at least 56 dp.
* No live regions: Netra speaks its own status, and `say()` also shows it on
  screen, so a TalkBack user never hears a message twice.
* Anything that can be said can also be tapped, and the reverse.
* The press-and-hold gesture is off under TalkBack, which takes the touches
  first; the Talk to Netra bar is the way in instead.

## How a voice command flows

1. The user presses and holds anywhere (or taps the mic button when TalkBack
   is on). `NetraController.startListening` opens `VoiceRecognizer`, which
   wraps Android's `SpeechRecognizer` and returns the n-best transcripts.
2. Transcripts that are just Netra hearing its own voice are dropped
   (`EchoFilter`).
3. `CommandProcessor.process` asks `IntentRouter` first. It scores every
   transcript against an intent table in under 25 ms on the phone. Only if
   its confidence is below `IntentRouter.ACT_THRESHOLD`, and the fallback is
   switched on in Settings, is the on-device FunctionGemma model consulted
   (4–8 s per turn on a Galaxy A24).
4. `NetraController.handleIntent` acts on the `RoutedIntent`: switch screen,
   start or stop navigation, answer a question (Wikipedia), change a setting.
5. Replies are spoken by `TtsManager` through the phone's text-to-speech
   engine, with earcons and haptics for state changes.

## How walking navigation flows

1. `PlaceResolver` turns the spoken destination into a place. It reads every
   recognizer alternative against the local `Gazetteer` of Kathmandu names
   (which also repairs mishearings such as "naxal bhatai"), searches
   Nominatim (`RoutingManager.searchPlaces`), and asks the user to confirm
   whenever it had to guess.
2. `RoutingManager.fetchRoute` gets a route from OSRM as a `RouteResult`
   (steps and full road geometry).
3. Each GPS fix (`LocationHelper`) plus compass heading (`HeadingProvider`)
   becomes a `Fix`, and `NavigationEngine.update` returns a `NavUpdate`: the
   new `NavigationState` and a list of `NavEvent`s.
4. `NetraController` turns events into speech (`Say`), vibration (`TurnBuzz`,
   `OffRouteBuzz`), a new route (`Reroute`) or arrival (`Arrived`).

## External services

| Service | Used for | Key needed |
| --- | --- | --- |
| Nominatim (OpenStreetMap) | Place search | No (a descriptive User-Agent is required) |
| FOSSGIS OSRM, foot profile (car demo server as fallback) | Walking routes | No |
| Wikipedia REST API | Short spoken answers | No |
| OpenStreetMap tiles (osmdroid) | Map on the navigation screen | No |

## On-device models

FunctionGemma 270M (~297 MB, LiteRT-LM) is not in the APK. It is pushed into
the app's private storage with `scripts/push-models.sh`; see
[setup.md](setup.md). Speech uses the phone's own text-to-speech, so there is
no voice model to ship.

The banknote classifier (`currency.tflite`, about 1 MB, MobileNetV3-Small) is
trained on Colab from `ml/currency` and copied into `app/src/main/assets/`
with `currency_labels.txt`. It is stored uncompressed so LiteRT can memory-map
it. Without it the Money screen says the model hasn't been added.

## Known issues and next steps

* **Walking routes need checking on real walks.** Routes now come from the
  FOSSGIS foot server (`routing.openstreetmap.de/routed-foot`), with the car-only
  OSRM demo server as a fallback. Compare a few against routes you know.
* `NetraController` is about 1,100 lines and owns too much. Split it into
  smaller coordinators (listening, navigation session, assistant) that it
  delegates to.
* `RoutingManager` and `Wikipedia` are singletons with the HTTP client built
  in. Put them behind interfaces so they can be faked in tests.
* The camera feature has the `FrameAnalyzer` hook but no detector yet. The
  model trained in `ml/` (exported to TFLite/LiteRT) plugs in there.
