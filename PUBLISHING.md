# Publishing Khairiyat: everything left to do

Work top to bottom. Most steps happen in a web browser. A few need a terminal on your computer, in the project folder.

The code is ready for a release build. What's left needs your accounts, your keys and real phones.

---

## 0. Secrets: what they are and where they live

None of these may go in git. `.gitignore` already excludes every one of them. Check with `git status` before each commit.

| Secret | File (git-ignored) | How bad if leaked | Backup |
|---|---|---|---|
| Upload keystore `khairiyat-upload.jks` | outside the project folder, e.g. `../khairiyat-upload.jks` | Someone could sign updates as you (Play App Signing limits the damage, and you can ask Google to reset the upload key) | Password manager plus an offline copy (USB drive) |
| Keystore and key passwords | `keystore.properties` (copy `keystore.properties.example`) | As above | Password manager |
| Play Console service account JSON (only for automated uploads) | `play-service-account.json` | Someone could publish releases | Password manager |

For a build server, set environment variables instead of files: `KHAIRIYAT_STORE_FILE`, `KHAIRIYAT_STORE_PASSWORD`, `KHAIRIYAT_KEY_ALIAS`, `KHAIRIYAT_KEY_PASSWORD`. `app/build.gradle.kts` reads either.

> If a secret is ever committed by mistake, deleting the file isn't enough: it stays in git history. Regenerate the key and tell me, and I'll clean the history.

---

## 1. Account (about a day, mostly waiting)

1. **Google Play Console** developer account at play.google.com/console. One-time $25 fee, plus identity verification.
   - *Personal* account: before going public, you must run a **closed test with at least 12 testers for 14 days in a row**. Line up family and friends now.
   - *Organisation* account: needs a D-U-N-S number, but skips the 12-tester rule.

The app has no server, no Firebase and no Google Maps key, so there is nothing else to sign up for. The old Firebase and Google Cloud projects have been deleted.

---

## 2. Release signing key (10 minutes, terminal)

```
keytool -genkeypair -v -keystore ../khairiyat-upload.jks -alias khairiyat-upload \
        -keyalg RSA -keysize 2048 -validity 10000
cp keystore.properties.example keystore.properties   # then fill in the two passwords
```

Back up the `.jks` file and both passwords **now** (see the table above). In Play Console, keep **Play App Signing** on (it's the default). Google then holds the real app-signing key, and yours is only the "upload key".


---

## 3. Host the privacy pages (5 minutes, free)

Play needs a public privacy policy URL. The pages are in this repository's `docs/` folder (`index.html`, `privacy.html`, `delete.html`), filled in with Aethyvia, help@aethyvia.com and 19 December 2026. The app shows the same `privacy.html` under Settings → Privacy policy, so the two never differ.

They are served by **GitHub Pages** from this repository, once it is public:
1. Make the repository public: github.com/aethyvia/khairiyat → Settings → General → Danger Zone → Change visibility → Public.
2. Settings → Pages → Source: "Deploy from a branch", branch `main`, folder `/docs` (already set). Save.
3. After a minute the pages are at `https://aethyvia.github.io/khairiyat/privacy.html` and `https://aethyvia.github.io/khairiyat/delete.html`.
4. Put the privacy URL in Play Console (App content → Privacy policy).

---

## 4. Message package

Everything goes by SMS from the users' own SIMs, so they need a message package (the app and the store listing say so). A follow sends about one short text a minute from the followed phone, for up to 30 minutes.

---

## 5. Translations

Ask a native speaker to read:
- `core/src/main/kotlin/app/khairiyat/core/sms/Phrasebook.kt`: the SMS wording. **Most important**, because it's what family members receive.
- `tools/strings_core.py`: Urdu and Roman Urdu screens (Roman Urdu: Settings → English letters, under Language).

To add a language later: a complete column in `strings_core.py`, an entry in `Phrasebook.kt` and `ReplyLanguage`, and one line in `LangChoice.all`.

After edits, run `python3 tools/make_strings.py` and `./gradlew -PcoreOnly :core:test`.

---

## 6. Test on real phones (the step that matters most)

Use at least two Android phones with SIM cards and SMS balance. Ideally one older Android 8 or 9 phone, and one popular brand (Infinix, Tecno, Xiaomi, Oppo, Vivo or Samsung, since their battery savers are the usual problem).

The easiest way is through Play itself: upload the release to **Internal testing** (step 8.4) and install it from the Play link on each phone. Your closed-test testers (step 8.5) then run this same list on their own phones. Or install a debug build directly with `./gradlew installDebug`.

- [ ] Setup on both phones: Mum shares, you find. Permissions, the battery step, the self-test.
- [ ] Ask by text with mobile data **off** on both phones. The reply arrives and the map link opens.
- [ ] While asking: the bubble goes Sending → Sent → "Delivered to Mum's phone" (the last needs delivery reports from the network). With no signal it shows "Not sent" and Try again.
- [ ] When the answer comes: an "Mum answered" notification with Open in Maps and Call. Tapping it opens her full answer. On home, "See full answer" opens it too.
- [ ] A phone that both finds and shares: the Find family / My sharing switch at the top works both ways.
- [ ] Same with Mum's phone **locked in a pocket for 30+ minutes**, and again after a restart.
- [ ] **Follow (most important to check on real SIMs):** tap "Follow … for 30 min". Mum's phone shows "… can see you live". Walk or drive: the distance and "Updated … ago" change about once a minute, and **nothing new shows in either Messages app** (silent texts).
  - If updates only start after about 3 minutes and then arrive as normal texts, your network drops silent texts. That still works, but it fills Messages. Try with SIMs from different networks (Jazz, Zong, Telenor, Ufone) and tell me which ones drop them.
- [ ] Stop following: Mum's "can see you live" notification goes away and updates stop.
- [ ] Open in Google Maps and Directions open the Google Maps app at Mum's place.
- [ ] Street names show up in replies ("At Liberty Market") when Mum's phone has some internet. Without internet the reply still comes, just without a name.
- [ ] Pause: the asker gets "Not sharing right now". Help still works while paused.
- [ ] "Come and get me": countdown, texts sent, the call starts, the other phone shows the full-screen alarm, "I'm coming" goes back.
- [ ] "I've reached" from the widget and from a saved place (arrival alert).
- [ ] Languages: phone A in English, phone B in Urdu. Each gets texts in its own language.
- [ ] A number that isn't on the list asks: no reply is sent.
- [ ] Accessibility: large text, Listen, hold-to-press.
- [ ] Widgets (Settings → Widgets): each "Add to home screen" adds the widget. Ask one person: picking the person works. Answer cards update when a reply comes; Open in Maps shows only once there's a location.
- [ ] Mum's widget: Pause and Resume ask to unlock; I've reached sends; Come and get me counts down first. Paused shows "Paused until …".
- [ ] Notification buttons work from the lock screen: Listen, Call, Stop (asks to unlock), Directions, I'm coming.

Send me anything that fails (a screenshot and what you did), and I'll fix it.

Store screenshots are ready in `store/screenshots/`: 8 designed frames (headline plus the app screen in a phone). To change a headline or screen, edit `store/frames/frame.html` and run `tools/store_frames.sh`.

---

## 7. Build the release (terminal)

1. In `app/build.gradle.kts`, raise `versionCode` by 1 for every upload (1, 2, 3…), and set `versionName` (e.g. 1.0.0).
2. Build:
   ```
   ./gradlew -PcoreOnly :core:test     # logic tests
   ./gradlew :app:bundleRelease        # → app/build/outputs/bundle/release/app-release.aab
   ```

---

## 8. Play Console

1. **Create app:** name "Khairiyat: Family Safety", default language, App, Free.
2. **Store listing:** paste from `store/listing.md`. Upload `store/icon-512.png`, `store/feature-graphic-1024x500.png` and your screenshots.
3. **App content:** fill every form using `store/play-console-answers.md`. That covers privacy policy URL, data safety, permissions declarations with the demo video, target audience 13+/18+, ads, content rating and data deletion URL.
4. **Testing → Internal testing:** upload the `.aab` and install it on your own phones from the Play link. This is the first check of the real signed build.
5. **Testing → Closed testing:** at least 12 testers for 14 days (personal accounts). Ask them to really use it.
6. **Production → Apply / Create release:** start with a **staged rollout** (e.g. 20%) and watch Android vitals (crashes and ANRs) before going to 100%.

Review of the SMS and location declarations can take from a few days to a few weeks.

### 8a. "Support Khairiyat" gifts (Google Play billing)

The app offers three one-time gifts. Nothing is unlocked; they are consumable, so people can give again.

**Removed for now.** The gift code and the Google Play Billing library were taken out so the store page doesn't show "In-app purchases". To bring them back, revert the commit "Remove gifts and billing for now" (ask me), raise `versionCode`, rebuild and upload, then do the steps below and change the content rating answer "purchase digital goods" to Yes.

1. **Setup → Payments profile:** create or link one (needed to sell anything, even with a free app).
2. **Upload a build first:** Play only allows in-app products once a build containing the billing library has been uploaded (internal testing is enough).
3. **Monetize → Products → One-time products:** create these ids exactly, each **Active**:
   - `support_small` (e.g. "Small gift")
   - `support_medium` (e.g. "Kind gift")
   - `support_large` (e.g. "Big gift")
   Set the prices you like; Play converts them per country. The name you give shows on the button.
4. **Test it:** Setup → License testing → add your Google account. Purchases from that account are free test orders.
5. **Data safety:** the app itself stores no purchase data; Google handles payment. Answer the purchase questions accordingly.

Until the products exist, the Support screen says gifts work when installed from Google Play.

---

## 9. If Play rejects the SMS permissions

Google's policy clearly allows **sending** SMS for physical safety and emergency alerts. It's less clear whether it allows **reading** incoming SMS, which Mum's phone needs to answer automatically. If that part is rejected, the options are:

1. **Appeal with more detail:** a clearer video, and evidence that your users can't use location-sharing apps or lack mobile data.
2. **Change the app so the asker needs no SMS permission.** I can make the asking phone open the normal messaging app with the request filled in. Then only Mum's phone needs SMS permission.
3. **Publish outside Play:** a direct APK download from your website, or other app stores (e.g. Samsung Galaxy Store, Huawei AppGallery). The same code works with no changes.

Tell me which way you want to go and I'll make the code changes.

---

## 10. After launch

- **Play Console:** check Android vitals, reviews and policy emails weekly.
- **Each release:** raise `versionCode`, run the tests, build, upload to internal testing, then promote it.
- **Once a year:** Play raises the required target API level every August. Ask me to update `targetSdk` and the libraries before then.
