# Khairiyat

Family safety by text, for Android (Kotlin, Jetpack Compose). Built from the "Khairiyat app design" artifact.

Everything goes by SMS between the family's own phones. No server, no accounts, no internet needed, nothing to pay for or maintain. Users need a message package.

- **Ask once.** "Khairiyat: Location?" by SMS; Mum's phone texts back her place, time, battery and a map link. Only people on her list get an answer.
- **Follow for 30 minutes** (driving to pick her up). The request ends in " Live 30 min". After the first reply, Mum's phone sends her position about once a minute while she moves (every 5 minutes while still) as **silent data SMS** to the app's port 6747 (`core/.../sms/Follow.kt`). They never show in the Messages app.
- **No map in the app.** The asker sees a compass, distance, "updated … ago" and battery, with buttons for Google Maps (`geo:` link) and Directions (`google.navigation:` link).
- **Street names** come from Android's built-in `Geocoder` (free, no key), after saved places.

## When silent texts don't get through

Some networks drop data SMS. Two checks, so following still works:

- Mum's phone (`service/Following.kt`): if the first silent update isn't reported delivered within 90 seconds, the rest go as normal texts.
- The follower (`core/.../ask/AskCoordinator.kt`): if no silent update arrives within 3 minutes of the reply, it asks again with " by text" (normal-text updates). It remembers this per person (`Person.silentTexts`), so the next follow asks for normal texts straight away. "Stop following" sends a silent stop, or "Khairiyat: Stop" as a normal text.

## Languages

There are eight: English, Urdu, Punjabi (Shahmukhi), Sindhi, Pashto, Hindi, Bengali and Arabic. They cover the app screens (per-app language, Android 13+ settings too) and the SMS texts. Settings → Reply text has an "English letters" switch for Urdu, Punjabi, Sindhi and Pashto texts (one text instead of two).

People in one family can each use a different language:

- Each phone sends its request in its own language ("Khairiyat: Location?", "خیریت: کہاں؟").
- Mum's phone replies in the language it was asked in. It also remembers that language per person, so Help, "I've reached" and low-battery texts reach each person in their language.
- Every phone reads texts in any language and shows them in its own. A son on English and a mother on Punjabi each see their own language.
- Settings → Reply text has a switch to turn this off ("Reply in each person's own language"), so every reply uses one fixed language.

UI text lives in `tools/strings_core.py` (English and Urdu, complete) and `tools/strings_more.py` (the other six: everyday screens and alerts). Setup screens fall back to Urdu for Punjabi, Sindhi and Pashto, and to English for Hindi, Bengali and Arabic. Regenerate the files with `python3 tools/make_strings.py`. **Have native speakers review the six extra languages and the SMS phrasebook (`core/.../sms/Phrasebook.kt`) before release.**

## Build

```
./gradlew :app:assembleDebug        # no keys or setup needed
./gradlew -PcoreOnly :core:test     # core logic tests (plain JVM)
```

Testing on two emulators: `python3 tools/emu_relay.py` passes texts and calls between them (emulators only reach each other by bare port number). Debug builds send silent texts straight to the bare port, because emulators don't relay them otherwise. In practice the emulator doesn't deliver data SMS between instances, so on emulators following runs on the normal-text fallback. Real SIMs are needed to check silent texts.

## Publishing

Everything left to do, step by step, is in **[PUBLISHING.md](PUBLISHING.md)**. The store texts and the answers for Play's forms are in `store/`. The privacy policy pages are in `docs/`, served by GitHub Pages at `https://alymurtza.github.io/khairiyat/` and bundled into the app (Settings → Privacy policy).
