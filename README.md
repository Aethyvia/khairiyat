# Khairiyat

Family safety by text, for Android (Kotlin, Jetpack Compose). Built from the "Khairiyat app design" artifact.

One app covers both designs:

- **Live until a limit.** A live map for 30 minutes, with street names. Runs on free plans: Firebase (about 20,000 updates a day), Google Maps on the phone (no charge) and Google place names (10,000 a month).
- **Texts only.** Ask "Location 4821" by SMS, and Mum's phone texts back where she is. Works with no internet and no server.

## The switch to free mode

When a free allowance runs out, the app moves to texts by itself, and moves back when the allowance resets. Nobody has to do anything.

- `core/.../mode/QuotaGuard.kt` counts use of each plugin (`Plugin.LIVE_SYNC`, `Plugin.PLACE_NAMES`). It stops at 95% of the free limit, using a count that every phone shares through `usage/{day}`. It also stops at once if Firebase or Google reports a quota error. It resets at midnight Pacific time (daily) or on the 1st of the month (monthly).
- `core/.../mode/ModeController.kt` combines the plan, linking, internet and quota into one state: **LIVE** or **TEXTS**, with a reason. It wakes itself at the reset time.
- `core/.../ask/AskCoordinator.kt` tries live first. It falls back to SMS in any of these cases: the limit is already reached, the limit is hit part-way through a session, there's no live answer within 40 seconds, the updates stop, Mum's phone moves to texts, or there's any error.
- On Mum's side, `LiveResponder` texts the answer whenever the live upload fails.
- When street names run out, replies use saved places and a compass direction ("1.2 km north-east"). The live map keeps working.

## Languages

There are nine: Roman Urdu, English, Urdu, Punjabi (Shahmukhi), Sindhi, Pashto, Hindi, Bengali and Arabic. They cover the app screens (per-app language, Android 13+ settings too) and the SMS texts.

People in one family can each use a different language:

- Each phone sends its request in its own language ("Location 4821", "کہاں 4821", "कहाँ 4821").
- Mum's phone replies in the language it was asked in. It also remembers that language per person, so Help, "I've reached" and low-battery texts reach each person in their language.
- Every phone reads texts in any language and shows them in its own. A son on English and a mother on Punjabi each see their own language.
- Settings → Reply text has a switch to turn this off ("Reply in each person's own language"), so every reply uses one fixed language.

UI text lives in `tools/strings_core.py` (English, Urdu, Roman Urdu, complete) and `tools/strings_more.py` (the other six: everyday screens and alerts). Setup screens fall back to Urdu for Punjabi, Sindhi and Pashto, and to English for Hindi, Bengali and Arabic. Regenerate the files with `python3 tools/make_strings.py`. **Have native speakers review the six extra languages and the SMS phrasebook (`core/.../sms/Phrasebook.kt`) before release.**

## Build

```
# Texts-only build: no setup needed
./gradlew :app:assembleDebug

# Core logic tests (plain JVM, no Android SDK needed)
./gradlew -PcoreOnly :core:test
```

For the live map:

1. Create a Firebase project on the free Spark plan and turn on Firestore and Anonymous Auth. Put `google-services.json` in `app/`. The build sees the file and turns live mode on (`BuildConfig.HAS_FIREBASE`).
2. Deploy `firestore.rules`.
3. Add `MAPS_API_KEY=...` to `local.properties`. Create the key in a **separate** Google Cloud project that has billing (see PUBLISHING.md, step 3), restricted to this app, with the Maps SDK for Android and the Geocoding API enabled.

## Publishing

Everything left to do, step by step, is in **[PUBLISHING.md](PUBLISHING.md)**: accounts, keys and secrets, the Firebase and Maps setup, phone testing, and Play Console. The store texts and the answers for Play's forms are in `store/`. The privacy policy pages are in `site/` and are hosted free with `firebase deploy --only hosting`.

Notes:
- QR pairing from the design isn't built. Phones link by typing a 6-number code.
- The app compiles, a signed release bundle builds, and it passes lint and the core tests. It hasn't been run on a phone yet.
