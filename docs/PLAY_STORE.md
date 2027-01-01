# Publishing on Google Play

Everything needed for the store is in this repository. This page has the answers for Play Console's forms, in the order Play asks for them. Policies were last checked on January 1, 2027.

## What is ready

| Item | Where |
|---|---|
| App bundle (`.aab`) | Built and signed by the Release workflow, attached to each GitHub release |
| Name, short and full description | `fastlane/metadata/android/en-US/*.txt` |
| Icon, feature graphic, phone screenshots | `fastlane/metadata/android/en-US/images/` |
| Privacy policy | <https://github.com/snvishna/FrameShift/blob/main/PRIVACY.md> (also linked in the app's Settings) |

`StoreListingTest` checks Play's length and size limits. To redraw the graphics after a UI change, render the screenshots (see [TESTING.md](TESTING.md)) and run `node docs/store/render.js`.

## 1. Before the first upload

1. Create a [Play Console](https://play.google.com/console) account (one-time fee and identity check).
2. Create the app: *FrameShift: Photo Wallpapers*, English (United States), App, Free.
3. **Choose the signing key with care.** In **App signing**, choose to provide your own key and use the one that signs the GitHub releases. If Google generates a new key, people who installed from GitHub cannot update from Play; they would have to uninstall first. This choice is hard to change after release.

## 2. App content

| Form | Answer |
|---|---|
| Privacy policy | The link above |
| App access | All functionality is available without special access |
| Ads | No ads |
| Content rating | Utility app; answer *No* to every content question |
| Target audience | 13 and over (adding younger groups brings in the Families rules) |
| News, government, financial, health | No |
| Advertising ID | Not used |

### Data safety

FrameShift itself sends nothing. Google's ML Kit, which finds faces on the phone, sends technical data to Google, and Play counts that as collection by the app.

- Does the app collect or share user data? **Yes**
- Encrypted in transit? **Yes**
- Data types, each **collected, not shared, required**, purpose **Analytics**:
  - *App info and performance → Diagnostics*
  - *Device or other IDs*
- **Photos: do not declare.** They are processed only on the phone.
- Check the current list at [Google's ML Kit disclosure](https://developers.google.com/ml-kit/android-data-disclosure) before you submit.

### Foreground services

Play asks for a description, the effect of interrupting the work, and a link to a short screen recording for each type.

**Special use** (`FOREGROUND_SERVICE_SPECIAL_USE`)
- *What it does:* Changes the wallpaper on a timer the user sets to less than 15 minutes. The user starts it, a notification shows the next change with buttons to pause or skip, and it stops when the user pauses or picks a longer interval. Intervals of 15 minutes or more use WorkManager instead.
- *Why not another type or WorkManager:* No other type covers it, and WorkManager cannot run more often than every 15 minutes.
- *If interrupted:* The wallpaper stops changing, which is the app's main function.
- *Recording:* Home → tap a screen → set 1 minute → back → show the notification and the wallpaper changing → Pause.

**Data sync** (`FOREGROUND_SERVICE_DATA_SYNC`), use case *Local processing: import*
- *What it does:* Imports the photos the user just picked or shared into the chosen album.
- *If interrupted:* The import is incomplete and photos are missing from the album.
- *Recording:* Albums → Add photos → pick many photos → show the progress notification.

Special use is reviewed by hand, and approval is not guaranteed. If it is refused, the fallback is a 15-minute minimum interval, which needs no service.

## 3. Testing, then production

1. **Internal testing:** upload the `.aab` and install it on your own phone through Play.
2. **Closed testing:** personal accounts created after November 13, 2023 need at least **12 testers opted in for 14 days in a row** before they can apply for production.
3. **Production:** apply for access, then roll out.

For release notes, Play allows 500 characters per language. Keep them in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

## Policy choices in the app

- **No `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.** Play allows it only when Doze breaks an app's core function, and a wallpaper changer is unlikely to qualify. The app opens App info instead, where the user picks *Battery → Unrestricted*.
- **No storage or media permissions.** Photos come through the photo picker, the share sheet and linked folders.
- **Target SDK 36**, which Play has required for new apps and updates since August 31, 2026.
