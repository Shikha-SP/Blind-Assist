# Decision log

Short records of decisions that shape the project, newest first. Add an entry
whenever a choice would otherwise have to be re-explained later (and in the
final report).

---

## 2026-12 · Voice isolation, first version

* **Netra records the microphone itself** and hands the recognizer a
  cleaned stream (`EXTRA_AUDIO_SOURCE`, Android 13+), instead of letting the
  recognizer open the microphone. That is what makes any clean-up possible.
* **Basic clean-up first:** Android's own noise suppressor where the phone
  has one, a 120 Hz high-pass filter (traffic rumble and wind sit below the
  voice) and a gentle noise gate that turns the background down between
  words. A trained model (DTLN, then Kathmandu street noise) is meant to
  replace `NoiseCleaner` later, measured against this.
* **Off by default and falls back by itself.** Not every recognizer reads a
  stream it is given; if it fails or never reads, Netra goes back to the
  normal microphone for the rest of the session.

## 2026-12 · Recognising rupee notes

* **Transfer learning, not a model from scratch.** MobileNetV3-Small trained
  on ImageNet already knows edges, colours and print patterns; only the last
  layers are retrained on notes. A few hundred photos per note are enough,
  training takes minutes on Colab, and the model is about 1 MB.
* **Classification, not detection.** The user holds one note up to the
  camera, so "which note is this" is the whole question; a detector would
  need boxes drawn on every photo for no gain. "None" is its own class, so
  an empty table or a hand isn't read as a note.
* **Public dataset plus our own photos.** The Roboflow set alone looks like
  someone else's camera and lighting. Half of our own photos are kept back
  for testing, so the reported accuracy is on photos the model never saw.
* **Spoken only when sure.** A note is said once the model is at least 85 %
  sure on three frames in a row, and not again while it stays in view, so
  holding a note still doesn't repeat it every second. Taking it away and
  showing it again does. A wrong answer about money is worse than a slow one.
* **The light comes on by itself** when the picture stays dark, because the
  person holding the phone may not know the room is dim.
* **LiteRT 1.4** (the TensorFlow Lite runtime, renamed) with the plain
  `Interpreter` API: the model is small enough for the CPU, and the 1.x line
  has nothing newer to learn for a single image classifier.

## 2026-11 · Faster answers, phone status and weather

* **Answers are streamed.** Gemini's `streamGenerateContent` sends the reply
  in pieces; Netra speaks and shows each sentence as soon as it is complete,
  so the first words come after about a second instead of after the whole
  answer. Sentences end at ". ", "! " or "? ", and very short ones are joined
  to the next so "Yes." isn't spoken alone. A stream cut off part way keeps
  what was already said.
* **Phone status on the phone.** Battery, internet connection and location
  are what a sighted person checks at a glance in the status bar; Netra reads
  them from Android instantly, offline, without Gemini. Only questions about
  this phone count: "what is the internet" still goes to Gemini.
* **Weather from Open-Meteo**: free, no key, covers Nepal. Current
  temperature and conditions, today's range and chance of rain, with advice
  that matters on foot (umbrella, slippery paths, cold). Kathmandu is used
  when the user's position isn't known.

## 2026-11 · Pocket navigation and a better Ask Netra

* **A foreground location service during a route** (`NavigationService`).
  Android stops location updates to an app soon after the screen goes off,
  so guidance used to stop in the user's pocket. The service is only a
  shell that keeps the process allowed to receive location; the route,
  GPS and speech stay in the controller. Its notification shows the next
  instruction and has End route, and a partial wake lock (capped at three
  hours) keeps turn announcements on time. It stops on arrival.
* **No microphone in the background.** Android forbids it, so prompts don't
  try to listen while Netra is off screen.
* **Ask Netra keeps the conversation** on screen, newest at the bottom, each
  answer with its own Listen button, and Gemini's memory of it is kept until
  "New conversation". Questions can be typed as well as spoken, and an empty
  screen offers example questions.
* **"Is there a pharmacy near me?"** uses the Overpass API, which searches
  OpenStreetMap by tag within a radius (1.5 km, then 4 km). Nominatim, used
  for names, ranks by importance rather than distance. Netra says the
  nearest named place, how far and which way, and offers to walk there.

## 2026-11 · Emergency help

* **"I need help"** (or "emergency", "SOS", or the button on Explore) texts
  the user's emergency contact a Google Maps link to where they are, the
  nearest place name and the GPS accuracy, then offers a big Call button.
* **A five-second countdown first**, with Cancel and "say cancel", because a
  misheard word or a stray tap must not alarm someone's family. "Help me"
  on its own still reads the menu.
* **Sent directly by SMS** when allowed, since a person in trouble may not
  be able to find and press Send. Without the permission, or without a SIM,
  the messages app opens with the text ready instead.
* **Calling is by voice too.** After the text Netra says "say call, and
  I'll phone them" and listens; "call", "phone them" or "yes" places the
  call directly (with the call permission), so nobody has to find a button.
  "Call my emergency contact" works at any time too.
* **Picking the emergency contact** uses the system contact picker, which
  hands Netra only the one number chosen.

## 2026-11 · Opening Netra without finding it on the screen

* **"Hey Google" can't be borrowed.** The always-on detector belongs to the
  Google app; Android gives no other app that trigger. A wake word of
  Netra's own would mean the microphone on in the background all day, a
  permanent notification, and Android 14's limits on starting it.
* **Netra can be the phone's digital assistant app instead.** It declares a
  VoiceInteractionService, so it appears in Android's list next to Gemini.
  Chosen there, holding the power button (or the phone's assist gesture)
  opens Netra, which says "Yes?" and listens. Switching back to Gemini is
  the same setting, any time; Settings in Netra links to it. Until then,
  "Hey Google, open Netra" works and Netra starts listening on its own.
* **Netra's recognizer is chosen explicitly.** Android insists an assistant
  names a speech recognition service and makes it the default, so Netra's
  placeholder would otherwise be what Netra itself listens with. The
  recognizer asks for the phone's real one (normally Google's) by name.
* **Not from the lock screen, for now.** It would open calling and contacts
  to anyone holding the phone.

## 2026-11 · Landmarks nearby and saved places

* **"What's nearby?"** lists the five closest named places within 150 m,
  nearest first, with distance, direction and what they are when the name
  doesn't say ("Ktm Espresso, a cafe, 40 meters straight ahead"). "Take me
  to" one of them straight after goes to exactly that one, not a map search
  that might find another branch. "What's around me" now means this; the
  camera keeps "what's in front of me" and "what do you see".
* **Places mentioned while walking a route** ("Passing Sanima Bank, on your
  right"), from the map fetched ahead: within 30 m, never one behind, never
  the same one twice in ten minutes, at most one every 20 seconds, never
  within 30 m of a turn and never over other speech. Off in Settings for
  anyone who finds it chatty.
* **Saved places.** "Save this place as home" stores a precise fix (the
  same 12 m target as "where am I?", with a warning if the GPS was weak).
  Saved places are checked before any map search, so "take me to office"
  needs no map, and "take me home" walks to the saved home once there is
  one (before that it still means the main menu). "What places have I
  saved?" lists them with distances; they can be deleted by voice or in
  Settings.
* **Saved places are landmarks too.** "Where am I?" starts with "You're at
  Home" when the fix is within 25 m (or its own accuracy) of a saved place,
  and otherwise mentions one within 500 m with its direction. They're in
  the "what's nearby?" list and the callouts as well ("Home, a saved place").
* **A Saved places screen** (from Explore) lists them with "Take me there"
  and "Delete", and saves where the user is, by voice or a typed name.

## 2026-11 · "Where am I?", precisely

* **The problem:** the answer was "you're near Naxal. That's approximate":
  a neighbourhood name from the cheap background fix, which comes from
  Wi-Fi and cell towers and is often 50–100 m out. Someone who can't look
  around needs the street they're on and what's next to them.
* **A fresh precise fix on request.** "Where am I?" turns on the GPS at high
  accuracy and waits up to 10 seconds for a fix within 12 m, taking the best
  one seen if it never gets that good. It only says "getting a precise fix"
  if that takes more than two seconds.
* **Street, corner, landmarks, facing.** One Overpass query fetches named
  roads within 70 m (with their shape, to measure the distance to the road
  itself rather than a point on it), named shops, banks, temples and
  buildings within 90 m, and the nearest neighbourhood names. Netra says
  the street (or "the corner of A and B" when two are within 20 m), the
  neighbourhood, which way the user faces, and the two nearest landmarks with
  distance and direction ("on your right", or "to the north" without a
  compass).
* **Overpass is too slow to wait for, so it's fetched ahead.** In testing the
  main Overpass server answered "at capacity", two mirrors timed out after
  25 seconds and the one that answered took 12–16. So Netra fetches a
  200 m radius in the background whenever the user has moved 100 m (at most
  once a minute) and answers from that. Every Overpass query tries the
  servers in turn, two seconds apart, and takes the first answer.
* **Nominatim for the address, always.** Its reverse lookup answers in well
  under a second with the nearest named place, its street and the
  neighbourhood (in English, from `name:en`). It runs alongside, so even
  with no Overpass data the answer is "You're near Sama Marga, in Narayan
  Chaur. You're right by Sanima Bank."
* **Honest about accuracy.** Every answer ends with how accurate the fix is,
  and above 30 m says the signal is weak and where it's better.
* **Devanagari-only names are skipped,** since an English voice can't read
  them; `name:en` is used when the map has it.
* **"Approximate location only" is caught.** Android lets people allow only
  approximate location, which can be hundreds of metres out. Netra says so
  and asks for precise location, and Settings shows Location as not allowed
  until it is.
* **Emergencies get the precise fix too.** The five-second countdown before
  the help text is used to get one, so the map link points at where the
  user really is.

## 2026-11 · Calling anyone by name, with a trained model

* **"Call Biru" calls whoever in the phonebook sounds most like Biru.** The
  recognizer rarely spells a Nepali name the way it was saved ("call Viru",
  "call Billu", Kamal as "camel"), so exact matching failed and the request
  fell through to Gemini, which said it couldn't make calls.
* **A small model trained with scikit-learn, not an API.** Each (heard,
  saved) pair of words is described by twelve sound-alike features, and a
  neural network with one hidden layer of 16 gives the probability they are
  the same name. Logistic regression, a random forest and gradient boosting
  were trained too; the MLP called the right person most often in the
  simulated phonebooks, while the untrained Jaro-Winkler baseline asked
  "did you mean…?" far more and called the right person less (see
  `ml/name_matching/results.md`). Trees were ruled out for the app anyway,
  since they'd need a runtime.
* **Trained in Python, run in Kotlin.** `train.py` writes the weights into
  `NameModelWeights.kt`; running them is a dozen lines of maths, with no
  library, no download and no network. The Kotlin tests check the app gives
  the same features, probabilities and contact scores as Python, from
  vectors the training writes.
* **Training data is generated, the test set is not.** Names are split
  80/20 before anything is made, so the model is tested on names it never
  saw. Training pairs come from rules for how English recognizers mishear
  Nepali (b/v, dropped h, Gita/Geeta, Ram/Rum); the real-world check is a
  separate hand-written list, to be extended with real mishearings from the
  log (`call: heard ...`).
* **Three outcomes: call, ask, or not found.** Call straight away only when
  one contact scores at least 0.90 and no other is within 0.05; ask "did
  you mean Biru Thapa?" (then the next one on "no") from 0.35; otherwise
  "I couldn't find Biru in your contacts". The thresholds were tuned on
  validation phonebooks with a wrong call counted five times as bad as a
  right one is good. Two contacts called Biru always means asking.
* **Every call by name asks first:** "Did you mean Mamu? Say yes or no."
  An earlier version called straight away when it was confident, and in
  testing it phoned the wrong people, which is frightening and can't be
  undone. One "yes" is a small price. The only call without a question is
  "call" right after a help text, to the emergency contact.
* **Only a whole yes is a yes.** "Call Mamu" in answer to "did you mean
  Arjun Mama?" starts a new request; it used to count as yes to Arjun
  because it contained "call". Only the recognizer's top three guesses are
  read, so a yes can't come from far down its list.
* **A missed "yes" asks again.** Short answers are the ones the recognizer
  most often returns nothing for, so "did you mean Mamu? Say yes or no" is
  repeated rather than the call dropped. An exact name ("Mamu") is well
  ahead of a relation word for it (a contact saved as "Mummy"), and the
  emergency contact replaces their own phonebook entry, so one person saved
  twice isn't offered as two choices.
* **Heard exactly as saved wins.** The model rates "mamu" and "mama" as
  almost certainly the same name (one vowel apart), so "call Mamu" asked
  about Arjun Mama too. Now a contact whose name sounds exactly like what
  was heard is called, as long as no other contact does.
* **Kinship words are hints, not names.** "Mama", "kaka", "didi" and the
  like are treated like "sir": "call mama" asks which one, while "call
  Arjun mama" calls him.
* **It learns each voice** (`LearnedCalls`), like `LearnedPlaces`. Once the
  user says yes to "did you mean Mamu?", hearing the same thing again calls
  Mamu straight away. The recognizer is consistent about how it mishears a
  person, so one answer fixes it for good.
* **A "yes" shown on screen counts.** The recognizer sometimes shows a short
  word as a partial result and then reports "no match"; the partial result
  is used instead.
* **"Ring road" isn't a call.** If nobody matches after "phone", "ring" or
  "dial", the words go through the normal understanding instead; only
  "call" says "couldn't find". Only the recognizer's best guess decides
  whether something is a call at all, so "take me to Thamel" can't become
  one because a lesser guess was "call Thamel".
* **Contacts stay on the phone.** Reading them needs the Contacts
  permission, asked for the first time a name is called rather than during
  setup. Names and numbers are matched on the phone and never sent to
  Gemini or anywhere else; Gemini only learns the emergency contact's name.
  Starred contacts are given to the recognizer as hints.
* **Not a replacement for emergency services.** The text says it was sent
  automatically; it doesn't call 100 or 102.

## 2026-11 · Understanding spoken place names

* **The problem:** Android's English recognizer mangles Nepali place names
  ("naxal bhatai" for Bhatbhateni, Naxal), and OpenStreetMap search is literal.
* **Learned pronunciations** (`LearnedPlaces`). When Netra had to ask "did
  you mean …?" and the user says yes, every way the recognizer heard the name
  is stored against that place. Hearing it the same way again, or with only
  the vowels different, goes straight there. It adapts to one person's voice
  with no training, stays on the phone, and can be cleared in Settings.
  Learned names are also passed to the recognizer as hints.
* **A second opinion from Gemini**, only when the on-device matching had to
  guess or found nothing: it gets every recognizer alternative and suggests
  up to three real places, which are then searched and still confirmed.
* **Order of trust:** learned places, then exact gazetteer matches, then the
  name as heard, then corrections, then Gemini. Anything guessed is
  confirmed before setting off.

## 2026-11 · Online answers with Gemini Flash-Lite

* **The 270M on-device model wasn't enough.** It can sort commands but has
  almost no world knowledge and can't hold a conversation, and on the new
  phone it wasn't even installed, so "hello" ended in "I'm not sure what you
  meant".
* **Rules first, still.** Commands are matched on the phone in milliseconds,
  and greetings and thanks now have instant answers too (`SmallTalk`).
* **Gemini when online**, for questions and for whatever the rules can't
  settle. One call either picks a command (with structured JSON output) or
  answers directly. Flash-Lite because it is fast and its free tier (about
  500 requests a day in late 2026) is ample for one user; only those two
  cases use it.
* **Graceful fallback.** No key, no internet, a rate limit or a bad reply
  all return null, and Netra carries on with Wikipedia and the offline model.
* **Privacy trade-off, stated plainly.** Only the recognised text is sent,
  never audio, and it can be switched off in Settings. On the free tier
  Google may use that text to improve its products. This partly reverses the
  2026-09 "on-device instead of the Gemini API" decision, which stays true
  offline.
* **The key stays out of Git**: it is read from `local.properties` at build
  time.

## 2026-11 · Interface redesign: one app, set up per person

* **Low vision is a spectrum.** Most visually impaired people have some
  sight, so the app no longer assumes total blindness. Every visual and
  audio choice is a separate setting that can be changed at any time:
  visual and/or audio, three colour themes (light, dark, yellow on black),
  text size from 85 % to 200 %, bold text, bigger buttons, camera picture on or off,
  sound cues and vibration.
* **Text can also go smaller than the default.** People with tunnel vision
  often read better with smaller text, because more of it fits in the part
  of the screen they can see. Small (85 %) keeps body text above 16 sp.
* **Audio off** means Netra stays silent and writes what it would have said.
  Each message and every answer has a speaker button, so it can still be
  heard on request; Repeat does the same.
* **Audio only** reduces Home to one large talk area and three big buttons
  along the bottom edge, which are easy to find by touch.
* **Atkinson Hyperlegible Next** (Braille Institute, SIL OFL) as the only
  typeface, because it keeps easily confused letters distinct. Bundled as a
  Latin subset, about 130 KB for four weights.
* **Contrast checked for every pair**: text at least 4.5:1, borders and
  icons at least 3:1, in all three themes. Nothing smaller than 15 sp, and
  Netra's text size multiplies the phone's own font size (capped at 3x).
* **Talk to Netra bar on every screen.** It works under TalkBack, where the
  press-and-hold gesture can't, and tells everyone else the gesture exists.
* **Everything on screen can also be said**, and the reverse: Repeat, Where
  am I, Yes/No when confirming a place, and a text box for typing a
  destination when speaking isn't possible.
* **First-run setup** asks how the person uses Netra and adjusts the screen
  and voice before they start, read aloud step by step. Holding the screen
  on the welcome page skips it, for people who can't see the buttons.
* **Permissions only when needed.** Only the microphone is asked for at
  launch; location the first time navigation or Where am I needs it, and the
  camera from What's Around Me, when the reason is obvious.
* **Honest about unfinished features.** Explore lists reading text and
  finding objects as coming soon, and says so when tapped. (Money was on
  this list until 2026-12.)

## 2026-11 · Voice: the phone's text-to-speech instead of Piper

* **Removed the Piper voice** (sherpa-onnx). In testing on the Galaxy A57 the
  Lessac voice was disliked, the switch between Piper and the phone's voice
  was unreliable, and its weights were lost with the Windows Temp folder.
* **The phone's TextToSpeech is now the only engine.** Blind users already
  know their TalkBack voice and speed, Google's engine has offline Indian
  English voices that say Nepali place names better, and the APK drops the
  sherpa-onnx native libraries.
* Netra respects the user's preferred engine and default voice. "Next voice"
  (Settings, or "change your voice") steps through installed English voices;
  "More voices" opens Android's TTS settings to install more.
* The `SpeechEngine` interface in `TtsManager` stays, so a better on-device
  voice can be evaluated and added later.

## 2026-11 · Project structure and tooling

* **Package `io.github.shikhasp.netra`** replaces the `com.example.blindassist`
  template package. `com.example` cannot be published and the GitHub-based
  name is the usual convention for a personal open-source project.
* **Feature packages in one Gradle module** (`core/`, `feature/`, `ui/`)
  rather than layers or multiple modules. A feature's screen and logic sit
  together, and a solo project doesn't need the build overhead of modules.
  Revisit if build times grow or the detector needs its own module.
* **`voice.Intent` renamed to `VoiceIntent`** so it can't be confused with
  `android.content.Intent`.
* **Formatting:** ktlint through Spotless, `android_studio` style, 100
  columns. The max-line-length *check* is off because the FunctionGemma
  prompt strings are clearer unbroken; the formatter still wraps code.
* **One repository** for the app and the Python ML work (`ml/`), so the
  dataset/model experiments are versioned next to the code that uses them.
  Data and weights stay out of Git.
* **CI** on GitHub Actions: formatting, unit tests, debug build, ML tests.

## 2026-09 · Offline-first speech and command understanding

* **Rules first, model second.** Sending every utterance to FunctionGemma
  270M took 4.2–7.6 s per command on a Galaxy A24. `IntentRouter` resolves
  typical commands in under 25 ms; the model is only asked when the rules
  aren't confident, and can be switched off in Settings.
* **On-device instead of the Gemini API.** No API key, no network needed
  for understanding commands, and no user speech leaves the phone.
* **Piper voice via sherpa-onnx**, with the phone's TTS as a fallback and a
  setting to prefer it. *(Replaced in 2026-11, see above.)*
* **Model weights pushed separately**, not bundled: they would make the APK
  over 300 MB and need reinstalling with every build.

## 2026-09 · Maps and routing

* **OpenStreetMap services** (Nominatim for search, OSRM for routes, osmdroid
  tiles): free and keyless, which suits a student project and a Nepal
  context. Usage policies require a descriptive User-Agent and light use.
* **Local gazetteer of Kathmandu places** because Nominatim's literal search
  misses misheard or combined names ("naxal bhatai" for Bhatbhateni, Naxal).
* **Walking routes from the FOSSGIS foot server** (2026-11). The public OSRM
  demo server only has car data, so "walking" requests came back as car
  routes. FOSSGIS runs OSRM with a foot profile on the same OpenStreetMap
  data, free with at most one request a second; the car server is kept as a
  fallback.
