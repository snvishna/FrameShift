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
2. Create the app: *FrameShift: Wallpaper Changer*, English (United States), App, Free.
3. **Use your own signing key.** Google creates one by default, and then people who installed from GitHub cannot update from Play without uninstalling first. After uploading the first bundle to internal testing, open **Play app signing**, choose **Change key → Provide a copy of your app signing key** and export the key that signs the GitHub releases (`frameshift-release.jks`, alias `upload`). This is only possible before the first open testing or production release. Play then drops the bundle you uploaded and will not accept its version number again, so release a new patch version on GitHub and upload that one.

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

## 3. First release, by hand

Google's publishing tools only work once the app exists and its first releases are out, so do these in Play Console:

1. **Internal testing:** upload `FrameShift-vX.Y.Z.aab` from the [latest GitHub release](https://github.com/snvishna/FrameShift/releases/latest). Change the signing key (step 1 above), then install the app on your own phone through Play.
2. Finish every form under **App content** and the store listing.
3. **Closed testing** (the built-in *Alpha* track): choose countries, add testers and release the same version. Personal accounts created after November 13, 2023 need at least **12 testers opted in for 14 days in a row**.
4. On the Dashboard, **Apply for production**.
5. Once FrameShift is public on Play, change `data-play="soon"` to `data-play="live"` at the top of [`site/index.html`](../site/index.html). The website then shows *Get it on Google Play*.

## 4. Connect GitHub to Play (once)

1. In [Google Cloud Console](https://console.cloud.google.com/projectcreate), create a project, for example *FrameShift publishing*.
2. Open the [Google Play Android Developer API](https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com) page in that project and choose **Enable**.
3. Open [Service accounts](https://console.cloud.google.com/iam-admin/serviceaccounts) and choose **Create service account**. Name it `github-publisher` and skip the optional roles. Copy its email address.
4. Open the service account, then **Keys → Add key → Create new key → JSON**. A file downloads. Treat it like a password.
5. In Play Console, open **Users and permissions → Invite new users**. Enter the service account's email address, add FrameShift under **App permissions**, and tick only:
   - View app information and download bulk reports (read-only)
   - Release apps to testing tracks
   - Release to production, exclude devices, and use Play App Signing
   - Manage store presence
6. In GitHub, open [**Settings → Secrets and variables → Actions**](https://github.com/snvishna/FrameShift/settings/secrets/actions) and choose **New repository secret**. Name it `PLAY_SERVICE_ACCOUNT_JSON` and paste the whole contents of the JSON file.
7. Delete the downloaded file.

## 5. Publish updates from GitHub

1. Release on GitHub as usual ([RELEASE_PROCESS.md](RELEASE_PROCESS.md)). Include Play's release notes (500 characters at most) in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.
2. Open [**Actions → Google Play**](https://github.com/snvishna/FrameShift/actions/workflows/play.yml), choose **Run workflow** and pick where to publish:

   | Track | What it does |
   |---|---|
   | `internal` | Uploads the latest GitHub release for you to try |
   | `closed` | Moves that version from internal to closed testing |
   | `production` | Moves that version from closed testing to everyone, once Google has granted production access |

3. Google reviews the update before people get it. Follow it in Play Console under **Publishing overview**.

Tick *Also update the store text and pictures* to replace the listing with the one in `fastlane/metadata/android`. Edits made in Play Console are overwritten.

Nothing goes to Play by itself: the workflow only runs when you start it.

## Policy choices in the app

- **No `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.** Play allows it only when Doze breaks an app's core function, and a wallpaper changer is unlikely to qualify. The app opens App info instead, where the user picks *Battery → Unrestricted*.
- **No storage or media permissions.** Photos come through the photo picker, the share sheet and linked folders.
- **Target SDK 36**, which Play has required for new apps and updates since August 31, 2026.
