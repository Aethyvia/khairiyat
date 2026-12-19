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
| Google Maps API key | `local.properties` → `MAPS_API_KEY=` (copy `local.properties.example`) | Others could use up your quota. It ends up inside the app anyway, so **restricting it** (step 3) is what protects it | Can be regenerated |
| `google-services.json` | `app/google-services.json` | Low (not a password). Kept out so the repo isn't tied to your project | Download again from Firebase |
| Play Console service account JSON (only for automated uploads) | `play-service-account.json` | Someone could publish releases | Password manager |

For a build server, set environment variables instead of files: `MAPS_API_KEY`, `KHAIRIYAT_STORE_FILE`, `KHAIRIYAT_STORE_PASSWORD`, `KHAIRIYAT_KEY_ALIAS`, `KHAIRIYAT_KEY_PASSWORD`. `app/build.gradle.kts` reads either.

> If a secret is ever committed by mistake, deleting the file isn't enough: it stays in git history. Regenerate the key and tell me, and I'll clean the history.

---

## 1. Accounts (about a day, mostly waiting)

1. **Google Play Console** developer account at play.google.com/console. One-time $25 fee, plus identity verification.
   - *Personal* account: before going public, you must run a **closed test with at least 12 testers for 14 days in a row**. Line up family and friends now.
   - *Organisation* account: needs a D-U-N-S number, but skips the 12-tester rule.
2. **Firebase** (console.firebase.google.com): sign in with the same Google account.
3. **Google Cloud billing account** (console.cloud.google.com/billing). Google Maps needs one, even though normal use stays free.

---

## 2. Release signing key (10 minutes, terminal)

```
keytool -genkeypair -v -keystore ../khairiyat-upload.jks -alias khairiyat-upload \
        -keyalg RSA -keysize 2048 -validity 10000
cp keystore.properties.example keystore.properties   # then fill in the two passwords
```

Back up the `.jks` file and both passwords **now** (see the table above). In Play Console, keep **Play App Signing** on (it's the default). Google then holds the real app-signing key, and yours is only the "upload key".

Get the fingerprints. You'll need them in steps 3 and 4:
```
keytool -list -v -keystore ../khairiyat-upload.jks -alias khairiyat-upload   # SHA-1 and SHA-256
```
After your first upload, Play Console → Test and release → App integrity also shows the **app signing key** SHA-1 and SHA-256. You need those too.

---

## 3. Two Google projects, on purpose (30 minutes)

**Keep Firebase and Maps in separate projects.** Linking a billing account to the Firebase project moves it to the pay-as-you-go Blaze plan. Then, at the free limit, Firestore starts charging instead of refusing. The app would never get the "limit reached" signal it uses to switch to texts, and you'd get a bill.

### 3a. Firebase project, no billing (Spark plan)
1. Add project "Khairiyat". Turn Google Analytics **off** (the privacy policy says there are no analytics).
2. Add an Android app with package `com.aethyvia.khairiyat`. Add the SHA-1 and SHA-256 of your upload key, your debug key and the Play app-signing key.
3. Download `google-services.json` and put it in `app/`.
4. **Build → Authentication → Sign-in method:** turn on **Anonymous**.
5. **Build → Firestore Database:** create it in production mode. Pick a nearby region (e.g. `asia-south1`); this can't be changed later.
6. **No TTL policies:** they need billing, which would move the project off the free plan. The phones delete old link codes and sessions themselves (`FirebaseLive.cleanUp`). In Authentication, leave **automatic clean-up of anonymous accounts off**: a phone's family membership is tied to its anonymous account.
7. **App Check:** register the Android app with **Play Integrity** (it asks for the app-signing SHA-256). Run the app for a few days, check that verified requests show up, then press **Enforce** for Cloud Firestore.
   - For debug builds, copy the debug token from Logcat ("DebugAppCheckProvider") into App Check → Manage debug tokens.
8. Install the Firebase command-line tool on your computer (`npm install -g firebase-tools`), then in the project folder:
   ```
   firebase login
   firebase use --add            # pick the Khairiyat project
   firebase deploy --only firestore:rules,hosting
   ```
   This uploads `firestore.rules` and publishes the privacy pages at `https://<project-id>.web.app/privacy` and `/delete`. Free on Spark.

### 3b. Maps project, with billing
1. In console.cloud.google.com, create a project "Khairiyat Maps" and link your billing account.
2. **APIs & Services → Library:** turn on **Maps SDK for Android** and **Geocoding API**.
3. **Credentials → Create API key**, then:
   - Application restriction: **Android apps**. Add package `com.aethyvia.khairiyat` with each SHA-1 (upload, Play app-signing, debug).
   - API restriction: only the two APIs above.
4. **Quotas** (APIs & Services → Geocoding API → Quotas): cap requests per day at **330**. That stays inside the 10,000 free a month even if something goes wrong. The app already stops by itself before the limit.
5. **Billing → Budgets & alerts:** set a budget of $1 with email alerts.
6. Put the key in `local.properties`: `MAPS_API_KEY=...`

---

## 4. Fill in the blanks (15 minutes)

- `site/privacy.html` and `site/delete.html`: replace `[DATE]`, `[YOUR NAME OR COMPANY]` and `[CONTACT EMAIL]`, then run `firebase deploy --only hosting` again.
- `store/listing.md`: replace `[CONTACT EMAIL]` and `[YOUR-PROJECT]`.
- Use a contact address you don't mind being public, because Play shows it on the store page.

---

## 5. Translations (in parallel, a native speaker per language)

Ask a native speaker to read:
- `core/src/main/kotlin/app/khairiyat/core/sms/Phrasebook.kt`: the SMS wording. **Most important**, because it's what family members receive.
- `tools/strings_more.py`: Punjabi, Sindhi, Pashto, Hindi, Bengali and Arabic screens.
- `tools/strings_core.py`: Urdu and Roman Urdu.

After edits, run `python3 tools/make_strings.py` and `./gradlew -PcoreOnly :core:test`.

---

## 6. Test on real phones (the step that matters most)

Use at least two Android phones with SIM cards and SMS balance. Ideally one older Android 8 or 9 phone, and one popular brand (Infinix, Tecno, Xiaomi, Oppo, Vivo or Samsung, since their battery savers are the usual problem).

Install a debug build with `./gradlew installDebug`, or in Android Studio press Run.

- [ ] Setup on both phones: Mum shares, you find. Permissions, the battery step, the self-test.
- [ ] Ask by text with mobile data **off** on both phones. The reply arrives and the map link opens.
- [ ] Same with Mum's phone **locked in a pocket for 30+ minutes**, and again after a restart.
- [ ] Live map: link the phones, ask, the map moves, it stops after 30 minutes, and Stop works.
- [ ] Street names show up in replies ("At Liberty Market"). If you only ever see a compass direction ("1.2 km north-east"), Google is refusing the key for Geocoding. Tell me, and I'll switch street names to the Android Geocoder or a separate key.
- [ ] Turn Wi-Fi/data off part-way through a live session. It switches to texts.
- [ ] Pause: the asker gets "Not sharing right now". Help still works while paused.
- [ ] "Come and get me": countdown, texts sent, the call starts, the other phone shows the full-screen alarm, "I'm coming" goes back.
- [ ] "I've reached" from the widget and from a saved place (arrival alert).
- [ ] Languages: phone A in English, phone B in Urdu. Each gets texts in its own language.
- [ ] Settings → Unlink and delete live data. Check in the Firebase console that the member record is gone.
- [ ] Wrong family code, and a number that isn't on the list: no reply is sent.
- [ ] Accessibility: large text, Listen, hold-to-press.

Send me anything that fails (a screenshot and what you did), and I'll fix it.

Take **screenshots** for the store while testing (2 to 8 phone screenshots).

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

1. **Appeal with more detail:** a clearer video, and evidence that your users lack mobile data.
2. **Change the app so the asker needs no SMS permission.** I can make the asking phone open the normal messaging app with the request filled in. Then only Mum's phone needs SMS permission.
3. **Publish outside Play:** a direct APK download from your website, or other app stores (e.g. Samsung Galaxy Store, Huawei AppGallery). The same code works with no changes.
4. **Live-only Play version:** a separate Play build without SMS (the live map only), with the full SMS version distributed outside Play.

Tell me which way you want to go and I'll make the code changes.

---

## 10. After launch

- **Firebase console → Usage:** if the free daily limit is hit often, the family texts more. That works, but it costs SMS.
- **Play Console:** check Android vitals, reviews and policy emails weekly.
- **Each release:** raise `versionCode`, run the tests, build, upload to internal testing, then promote it.
- **Once a year:** Play raises the required target API level every August. Ask me to update `targetSdk` and the libraries before then.
