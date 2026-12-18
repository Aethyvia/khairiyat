# Play Console answers

Answers for the forms in Play Console → App content. These match what the code does today. If you change the code, update them.

## Data safety

**Does your app collect or share any of the required user data types?** Yes.
**Is all user data encrypted in transit?** Yes.
**Do you provide a way for users to request that their data be deleted?** Yes. In the app (Settings → Live map status → Unlink and delete live data) and on the web (`https://[YOUR-PROJECT].web.app/delete`).

| Data type | Collected | Shared | Optional? | Purpose | Notes |
|---|---|---|---|---|---|
| Location → Precise location | Yes | No | Optional (live map only) | App functionality | Only during a live session someone on the user's list asked for. Deleted when it ends. |
| Personal info → Name | Yes | No | Optional (live map only) | App functionality | Typed by the user, so linked family phones recognise each other. |
| Personal info → Phone number | Yes | No | Optional (live map only) | App functionality | Same as name. |
| App info → Other user-generated content | No | | | | |
| Device or other IDs | Yes | No | Optional (live map only) | App functionality, Fraud prevention and security | Anonymous Firebase account ID. Play Integrity check through App Check. |
| Messages → SMS or MMS | No | | | | Read on the phone only, never uploaded. Data handled only on the device doesn't count as "collected". |
| Contacts | No | | | | The system picker returns one number, which stays on the phone. |

"Shared" is No: Google (Firebase and Geocoding) are service providers acting for you, and texts to family are sent by the user's own action. Neither counts as sharing.

**Is the data processed ephemerally?** Location: No (kept for up to 30 minutes during a session). Others: No.

## Permissions declaration (Policy → App content → Sensitive permissions)

### SMS: `SEND_SMS`, `RECEIVE_SMS`
- **Core functionality:** choose **Physical safety / emergency alerts** (sending SMS alerts in emergencies).
- **Text to paste:**
  > Khairiyat is a family safety app for places with poor or no internet. A family member's phone asks by SMS ("Location 4821", with a private family code), and the phone of the person being found answers automatically by SMS with their location. Only numbers the user picked can ask. The user can pause it at any time, and is notified each time. "Come and get me" sends an emergency SMS with the user's location to the contacts they chose. RECEIVE_SMS is needed to recognise these requests and emergency replies. Other messages are ignored and never stored or uploaded. There is no alternative: the people we serve often have no mobile data, and SMS is the only channel that reaches them.
- **Video:** a 30 to 60 second screen recording, uploaded unlisted to YouTube. Show: setup choosing who can ask → asking from the other phone → the automatic SMS reply → Pause → Come and get me.
- **Risk:** the help pages clearly allow `SEND_SMS` for emergency alerts. It's less clear whether `RECEIVE_SMS` (needed to answer automatically) will be approved. If it's rejected, see "If Play rejects the SMS permissions" in `PUBLISHING.md`.

### Location: `ACCESS_BACKGROUND_LOCATION`
- **Feature:** answering a family member's location request, and "tell my family when I arrive", while the app is closed.
- **Text:** "When someone the user chose asks by SMS, Khairiyat replies with the user's location while the phone is locked in a pocket. Arrival alerts for saved places also need it. Users see a permanent notification and can pause at any time."
- **Video:** the same recording, showing the phone locked when the request arrives.

### Foreground service: `FOREGROUND_SERVICE_LOCATION`
- **Type:** Location. **Use:** "Answer location requests from chosen family members, and show live location for up to 30 minutes on request. A notification with a Stop button is always shown."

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
