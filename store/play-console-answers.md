# Play Console answers

Answers for the forms in Play Console → App content. These match what the code does today. If you change the code, update them.

## Data safety

Khairiyat has no server and no accounts. Nothing reaches the developer. The only data that leaves the phone is what the user's own phone texts to the people the user chose.

**Does your app collect or share any of the required user data types?** Yes. Location goes by SMS to people on the user's list. To be safe, declare it, even though it never reaches us.
**Is all user data encrypted in transit?** No. SMS messages are not encrypted.
**Do you provide a way for users to request that their data be deleted?** No account is created, and the developer holds no data. If asked for a URL, give the delete page, which explains this (https://alymurtza.github.io/khairiyat/delete.html).

| Data type | Collected | Shared | Optional? | Purpose | Notes |
|---|---|---|---|---|---|
| Location → Precise location | Yes | No | Required | App functionality | Sent by SMS, only to people the user chose: when they ask, during a 30-minute follow they asked for, or when the user presses Help / I've reached. |
| Personal info → Name, Phone number | No | | | | Stay on the phone. |
| Device or other IDs | No | | | | |
| Messages → SMS or MMS | No | | | | Read on the phone only, never uploaded. Data handled only on the device doesn't count as "collected". |
| Contacts | No | | | | The system picker returns one number, which stays on the phone. |
| Financial info → Purchase history | No | | | | Optional gifts go through Google Play Billing. Play handles the payment. |

"Shared" is No: texts to family happen because of the user's own choice (who can ask, Help), which Play counts as user-initiated, not sharing. Street names come from Android's built-in place lookup, which is part of the phone's own system.

**Is the data processed ephemerally?** No. A text stays in the recipient's phone.

## Permissions declaration (Policy → App content → Sensitive permissions)

### SMS: `SEND_SMS`, `RECEIVE_SMS`
- **Core functionality:** choose **Physical safety / emergency alerts** (sending SMS alerts in emergencies).
- **Text to paste:**
  > Khairiyat is a family safety app for people who cannot share their location themselves (older parents, people unfamiliar with smartphones) and for places with poor or no internet. A family member's phone asks by SMS ("Khairiyat: Location?"), and the phone of the person being found answers automatically by SMS with their location. If they ask to follow for 30 minutes (for example, driving to pick someone up), position updates go about once a minute as data SMS to the app's own port, or as normal SMS if the network drops data SMS. Only numbers the user picked can ask. The user can pause it at any time, and is notified each time. "Come and get me" sends an emergency SMS with the user's location to the contacts they chose. RECEIVE_SMS is needed to recognise these requests, follow updates and emergency replies. Other messages are ignored and never stored or uploaded. There is no alternative: the people we serve often cannot use location-sharing apps or have no mobile data, and SMS is the only channel that reaches them.
- **Video:** a 30 to 60 second screen recording, uploaded unlisted to YouTube. Show: setup choosing who can ask → asking from the other phone → the automatic SMS reply → Pause → Come and get me.
- **Risk:** the help pages clearly allow `SEND_SMS` for emergency alerts. It's less clear whether `RECEIVE_SMS` (needed to answer automatically) will be approved. If it's rejected, see "If Play rejects the SMS permissions" in `PUBLISHING.md`.

### Location: `ACCESS_BACKGROUND_LOCATION`
- **Feature:** answering a family member's location request, and "tell my family when I arrive", while the app is closed.
- **Text:** "When someone the user chose asks by SMS, Khairiyat replies with the user's location while the phone is locked in a pocket. Arrival alerts for saved places also need it. Users see a permanent notification and can pause at any time."
- **Video:** the same recording, showing the phone locked when the request arrives.

### Foreground service: `FOREGROUND_SERVICE_LOCATION`
- **Type:** Location. **Use:** "Answer location requests from chosen family members, and send position updates for up to 30 minutes when one of them asks to follow. A notification is always shown, and the user can pause at any time."

### Full-screen intent: `USE_FULL_SCREEN_INTENT`
- **Use:** an alarm-like alert when a family member presses "Come and get me" (an emergency). If Play doesn't allow it, the alert still appears as a high-priority notification.

### Battery optimisation: `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
- **Reason:** "Safety app that must answer an emergency location request within seconds while the phone is idle. Many phones' battery savers otherwise stop it from receiving the request."

## Other App content forms

- **Target audience:** 18 and over, or 13 and over. Don't select under-13 age groups: that brings in the much stricter Families policy (rules on location, SMS and data from children).
- **Ads:** No ads.
- **Content rating questionnaire:** Category "Utility, productivity, communication or other". It shares the user's location with other users (Yes). No violence or other content (No).
- **News app:** No. **COVID app:** No. **Government app:** No. **Financial features:** None.
- **Health:** None.
