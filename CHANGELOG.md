# Changelog

All notable changes to **FrameShift** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [2.6.2] - 2027-01-02

### Added
- **Review on Google Play.** If you installed from Google Play, Home asks once for a review after a week of use, and never again after you answer. There is also a link in Settings.

### Fixed
- **Photos picked in Google Photos keep importing when you leave the app.** The import now runs in the background with a progress notification, even if you swipe FrameShift away. Before, it paused until you came back.
- **The import notification appears right away** instead of after up to 10 seconds.
- **The battery hints match newer Android versions**, where the settings are called *App battery usage* and *Manage app if unused*.

### Changed
- **A reminder to pick up to 100 photos at a time.** Google Photos can freeze when about 190 or more are picked from one folder. For more, pick again, or use *Choose a folder*.

## [2.6.1] - 2027-01-01

### Changed
- **Getting ready for Google Play.** The app works exactly as in 2.6.0. Google Play needs a new version number after a change of signing key, so GitHub and Play both move to 2.6.1. The key that signs FrameShift on GitHub is the same as before, and this version installs over 2.6.0 as usual.

## [2.6.0] - 2027-01-01

### Added
- **Previous.** Each screen on Home has *Previous* next to *Next*, like a music player. Go back up to 50 photos; *Next* then replays the ones you stepped back from before showing new ones.
- **Choose where a photo goes.** *Apply now* asks: home screen, lock screen, or both.
- **Copy a photo's file name.** Tap the name in a photo's preview, or select several photos and tap the copy icon.
- **Find more from the same day.** A photo's preview shows when it was taken, and *See that day in Google Photos* searches for that date (the date is copied too, for other apps).

### Changed
- **Smart Fit cuts off far less.** It now measures where the detail in a photo is. A photo fills the screen only when the crop keeps at least 85% of that detail; otherwise it is shown whole or nearly whole. Crops follow the subject instead of always using the middle. The *Whole photo ↔ Fill screen* slider still goes all the way to filling the screen.
- **New logo.** Your home and lock screens as two frames, with one sun shifted between them. It also follows your theme colors on Android 13+ and appears in notifications.
- **Battery setup opens App info.** Tap *Battery*, then *Unrestricted*. Google Play does not allow wallpaper apps to use the one-tap dialog.
- The **privacy policy** is linked in Settings.
- **The blurred backdrop continues the photo.** Sky goes on as sky and ground as ground, with no visible seam.

### Fixed
- The *Apply now* button in a photo's preview was squeezed into a tall, narrow shape.
- **A screen could be stuck on one photo all day.** When an album had a photo taken on today's date in an earlier year, *On This Day* showed only that photo until midnight, even after *Change now* or choosing the album again. Each memory is now shown once on its day, then the normal shuffle carries on.

## [2.5.0] - 2026-12-20

### Added
- **Move photos between albums.** In an album, long-press a photo to start selecting (tap more, or *Select all*), then tap **Move** and choose another album or create a new one. A single photo can also be moved from its preview. Moved photos keep their star and their place in the storage limit's order; a photo the other album already has is not stored twice. Photos from a linked folder stay with their folder's album.

## [2.4.1] - 2026-12-20

### Added
- **Keep your photos when you uninstall.** On Android 10 and later, uninstalling FrameShift now offers *Keep app data*. Tick it, and your shared photos, albums, stars and settings are all there again when you reinstall FrameShift. Updates installed over the app always keep everything.

## [2.4.0] - 2026-12-20

### Added
- **Share to FrameShift.** In Gallery, Google Photos, Camera or Files, pick photos, tap *Share* and choose *FrameShift*. A small sheet opens over the app so you can choose an album or make a new one. No more copying photos into a folder first.
- **Albums in the share menu.** On Android 10 and later, your most-used albums appear right in Android's share menu (*FrameShift › Beach*), so one tap adds the photos.
- **Storage limit.** *Settings → Storage* shows how much space your photos use.
  - *Auto* (the default) removes your oldest photos only when your phone runs low on space.
  - *Custom* sets a limit from 200 MB to 5 GB and shows about how many photos fit.
  - Lowering the limit tells you how many photos it would remove before it removes them.
- **Stars.** Star a photo in an album, on the Home screen, or with *Keep* on the notification. Starred photos and the photos on your screens right now are never removed to make room.
- **Keep original photos** in *Settings → Storage*, if you'd rather store photos exactly as you add them.

### Changed
- **Photos take far less space.** Photos are stored at your screen's resolution instead of the camera's. A 12 MP photo drops from 3–5 MB to about 1–2 MB, and a 50 MP photo from up to 15 MB. Wallpapers look the same: every pixel your screen can show is kept. Photos you already have are shrunk once in the background after you update.
- **Linked folders are no longer copied.** FrameShift reads their photos where they are, so a linked folder takes almost no extra space. Copies made by earlier versions are removed after the update.
- **The same photo is stored only once.** Adding or sharing a photo an album already has is skipped.

### Fixed
- Landscape photos that fill a tall screen are slightly sharper; they were stretched a little before.
- On Android 7–8.1, photos taken sideways now show upright.

## [2.3.0] - 2026-12-16

### Added
- **Choose the album when adding photos.** *Pick photos* and *Choose a folder* now ask which album the photos go to: a new album, or one you already have. Picking 50 photos at a time into the same album now builds one album instead of a new one each time.
- **Albums can gather several folders.** Link as many phone folders as you like to one album, next to the photos you picked. Everything in it rotates together. *Link a folder* and *Link another folder* are in each album's ⋮ menu and on its page.
- **Mix several albums on one screen.** On the Home screen or Lock screen page, tick as many albums as you like; their photos are shuffled together into one deck, and every photo shows once before any repeats. The page shows how many albums and photos you're using, and the Home cards say e.g. *Family + 2 more*.
- **See and unlink folders.** An album's page lists its folders. *Unlink* removes only that folder's photos; the folder stays on your phone.

### Changed
- *Add more photos* now appears on every album, folder albums included. Linking a folder to an album no longer stops you from picking more photos into it.

## [2.2.1] - 2026-12-15

### Changed
- **Smarter Smart Fit.** Photos now fill the screen whenever the crop keeps everyone's face and most of the photo. 3:4 photos fill the screen, and square photos do when the people fit. Only wide shots, panoramas and spread-out groups are shown whole.
- **Softer framing.** Photos shown whole no longer sit in a box with a shadow. Their edges fade into a lighter blur of the photo that keeps its colors.
- **The preview matches the real wallpaper.** It is drawn by the same code and stays in view while you change fit, zoom and dimming.

### Added
- **Whole photo ↔ Fill screen slider** on each screen's page, under *Photo fit*. It zooms photos that are shown whole, shrinking the bands. It starts a little zoomed in.

## [2.2.0] - 2026-12-15

### Added
- **Setup on first launch.** A short guide walks through adding photos, how often to change, the lock screen, and the permissions that keep changes on time, then *Done*. Every step can be skipped, and *Run setup again* is in Settings. If you already have photos in FrameShift, you won't see it after updating.
- **One-tap battery permission.** *Allow* now opens Android's "Let app always run in background?" dialog instead of sending you through App info.
- **Separate home and lock screens.** Each screen can have its own album, how often it changes, fit and dimming. For example: family photos on the home screen, behind your PIN, and scenery on the lock screen that anyone can see. The lock screen can also stay *Same as home*, or be left alone.

### Changed
- **Pick photos opens Google Photos** when it's installed. It's full screen, includes your albums and search, and keeps your selection while you scroll. Before, Android's picker sheet could close on a fast scroll and lose the selection. Phones without Google Photos still use Android's picker.
- **One main screen instead of three tabs.** Home shows both screens side by side, each with *Next*, plus one *Pause* button. Tap a screen to choose its photos and timing. Albums and Settings open from the top bar.
- **Settings in one place, grouped** into Keep running, Photos, Battery and Colors, with shorter text throughout.
- Albums now show which screen uses them (*Home*, *Lock* or *Both*). Tapping an album opens its photos.
- Your current settings carry over. If you had different photos on each screen, the lock screen starts with a copy of your home screen settings.

### Removed
- **Google Photos albums (advanced).** This option needed a Google sign-in that was never set up for the published app, so it could only show "Sign in cancelled". *Pick photos* still includes your Google Photos, with no sign-in. Albums you already imported this way keep working, and *Add more photos* now opens the photo picker. The app is also smaller without the sign-in and network libraries.

## [2.1.2] - 2026-12-14

### Added
- **Keep your wallpaper changing.** Once the wallpaper has started changing, Home shows a one-time card with the two Android settings that let a rarely opened app keep working in the background. Each one shows a checkmark when it's done, and the card disappears once both are done or you tap *Not now*. The same two items stay available under *Settings → Keep it running*.
  - **Unrestricted battery** opens App info, where *Battery → Unrestricted* stops Android from postponing or rationing changes. The app opens the settings page rather than showing Android's direct "allow" pop-up, which Google Play policy restricts.
  - **Don't pause if unused** opens Android's *Pause app activity if unused* switch. Android otherwise stops all background work after a few months without the app being opened, which is normal for a set-and-forget wallpaper app.
  - A tip points owners of Samsung, Xiaomi, OnePlus and similar phones to dontkillmyapp.com for their extra battery limits.

## [2.1.1] - 2026-12-14

### Changed
- **Clearer photo picking.** *Pick photos* now says it takes up to 100 photos at a time, and that you open an album and tap its photos to use an album. Android's photo picker and Google's APIs don't let apps import a whole Google Photos album, so the *Add photos* sheet now suggests a working route: download the album in the Google Photos app, then use *Choose a folder*.
- **Add more photos** is now a button on picked albums, instead of being hidden in the ⋮ menu, so an album can grow past one 100-photo pick.
- The *Google Photos albums (advanced)* option no longer claims to import whole albums.

## [2.1.0] - 2026-12-14

### Added
- **Longer intervals.** Change wallpaper every few hours, daily or weekly: a new *Days* unit (up to 7 days) and one-tap picks from 30 seconds to 1 week (30s, 5m, 15m, 1h, 4h, 12h, 1d, 1w) that work whichever unit is selected. Intervals of 15 minutes or more already run on WorkManager with no background service.
- **On This Day.** On a photo's anniversary, the rotation shows photos taken on that date in earlier years, using each photo's EXIF date (or the date in its file name). The shuffle deck is untouched, so normal rotation resumes the next day. Toggle it under *Settings → Battery & extras*; on by default.
- **Face-aware cropping.** When a photo is cropped to fill the screen (*Smart Fit* portraits and *Fill Crop*), on-device face detection (ML Kit via Google Play services) keeps faces, with hair and chin, in frame instead of using a fixed focus point. Photos never leave the phone; without Play services it falls back to the previous framing.

### Fixed
- **Duplicate photos and repeated wallpapers under concurrent triggers.** Rotations (timer service, WorkManager, *Shuffle Now*, notification action) and local-folder syncs (ContentObserver, app resume, periodic worker) are now serialized, so the shuffle deck and imports can no longer race.
- **Notification *Pause* could be ignored.** The setting is now persisted on an application-lifetime scope instead of the service scope that `onDestroy()` cancels.
- **Fast rotation stopped after reboot or app update.** A boot/update receiver re-arms it, and opening the app restarts the timer service if the system stopped it.
- **Crash when Google Photos listing hit a network error**; it is now reported as a normal import failure.
- **Excessive memory use from bundled illustrations.** They were stored as mdpi JPEGs and upscaled up to 4× on modern phones when decoded; now density-independent WebP.
- **Status-bar icon** rendered as a solid blob; it now uses a proper monochrome icon.
- **Truncated button labels** on album cards with three actions.
- **Lost album choice** if the activity was recreated while the photo or folder picker was open.
- *Home & Lock (Different)* no longer records a photo as shown on a screen where applying it failed.

### Changed
- **Simpler first run.** The Home tab now leads with *Add your photos* (choose a folder or pick photos), and the wallpaper starts changing as soon as the first photos arrive, instead of needing a separate trip to Albums and a *Start* tap. Play/shuffle controls stay hidden until there is something to show.
- **Plain-language labels.** Tabs are now *Home · Albums · Settings*; jargon such as "Reference Album", "Shuffle Bag", "Rotation" and "WorkManager" is replaced with everyday words (*No repeats*, *Next photo*, *Change every*).
- **Redesigned Albums screen.** One *Add photos* button opens a sheet with the three ways to add photos; tapping an album card makes it the one in use (shown with a check), and less common actions (view, get new photos, link a folder, delete) live in a ⋮ menu. The naming dialog before importing is gone.
- *Home & Lock (Same)* is now the first screen option in Settings.
- **Imports keep running in the background.** Google Photos Picker sessions (polling while you pick in the browser, then downloading), linking a local folder and importing a photo-picker selection now run in WorkManager as foreground work with a progress notification, so leaving the app or the system killing it no longer loses the import. Re-linking an already linked folder now syncs its existing album instead of creating a duplicate.
- **Release APK is 85% smaller** (16.4 MB → 2.5 MB): R8 code and resource shrinking enabled, reflective Moshi adapter (and `kotlin-reflect`) removed in favor of the generated adapters, images converted to WebP.
- Retrofit updated to 3.0.0. OkHttp stays on 4.12.0, the version Retrofit 3 is built against.
- Application ID is now `io.github.snvishna.frameshift` (debug builds add `.debug` and can be installed alongside releases).
- Auto Backup is disabled: restored databases pointed at cached files and folder grants that no longer exist.
- **Ready for translation.** All user-facing text (screens, snackbars, notifications, error messages) now lives in string resources with proper plurals, so the app can be localized without code changes.
- Room schema is exported to `app/schemas/` so future schema changes can ship tested migrations.
- Removed unused AI Studio scaffolding (Gemini secrets plugin, google-services plugin, commented-out Firebase/CameraX dependencies).

### Build & release
- CI runs on JDK 21 (Robolectric requires it for SDK 36; every CI run had been failing), runs lint, and builds the minified release APK on every change.
- Releases are published only from `v*` tags, are always signed with the project key, verify the tag matches the app version, and use the matching CHANGELOG section as release notes.
- Toolchain and libraries upgraded to current stable releases (AGP 9.5, Kotlin 2.5, Gradle 9.9, Compose BOM 2026.12, Room 2.8, WorkManager 2.12, and others); compiles against SDK 37.
- Dependabot keeps Gradle dependencies and GitHub Actions current.

## [2.0.0] - 2026-12-12

### Added
- **Automatic Local Folder Sync:** Linked local phone folders now auto-sync in real time via `ContentObserver`, silently on app resume (`ON_RESUME`), and periodically via battery-aware `LocalFolderSyncWorker` (including immediate subfolders).
- **One-Tap Auto-Sync Upgrade:** Existing manual albums can be linked to a local phone folder directly from the Albums tab.
- **Smart Image Framing & Positioning:** Added **Smart Fit** (default), **Fit + Blur Backdrop**, **Fit + Theme Canvas**, and **Fill Crop** modes to prevent unwanted zoom-in on landscape and wide photos.
- **System Default Theme Styling:** Added **Adapt to System Dark / Light** toning and **System Dynamic Accent Harmony** (Android 12+ Material You integration for both wallpapers and app UI).
- **Battery-Smart Rotation Protection:** Added **Pause When Screen Is Off** (zero pocket wakeups via `ACTION_SCREEN_OFF`/`ACTION_SCREEN_ON`) and **Respect Battery Saver** (auto-pause under Battery Saver or battery ≤ 15%).
- **Production Engineering Suite:** Added comprehensive unit, Robolectric, and Compose UI tests, GitHub Actions CI & automated APK Release workflows, and full technical documentation.

### Fixed
- **Strict Home / Lock Screen Isolation:** Switched wallpaper application to `WallpaperManager.setStream()` with exact screen `visibleCropHint` and `allowBackup = false` so Lock-only and Home-only targets never bleed onto the untargeted screen.
- **Honest Studio Preview:** When Lock-only or Home-only mode is active, the untargeted preview tab clearly indicates that the other screen remains untouched.

## [1.0.0] - 2026-12-12

### Added
- Initial release of **FrameShift** with Google Photos Picker API (`photospicker.googleapis.com/v1`), Android Cloud Photo Picker, Local Folder SAF linking, custom second/minute/hour rotation schedules, no-repeat Fisher-Yates shuffle deck, and Editorial Darkroom Material 3 UI.
