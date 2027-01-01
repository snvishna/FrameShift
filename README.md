<div align="center">

<img src="docs/brand/icon.svg" width="112" alt="" />

# FrameShift

**Turn the photos you love into ever-changing home and lock screen wallpapers. Share them from any app, link a folder or pick from Google Photos, and FrameShift rotates them on your schedule, sharp on your screen and light on your storage and battery.**

[![CI](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml/badge.svg)](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/snvishna/FrameShift?sort=semver)](https://github.com/snvishna/FrameShift/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

<img src="docs/screenshots/home.webp" width="16%" alt="Home: both screens side by side with Next and Pause" />
<img src="docs/screenshots/lock-screen.webp" width="16%" alt="Lock screen page: its own album, timing, fit and dimming" />
<img src="docs/screenshots/albums.webp" width="16%" alt="Albums: badges show which screen uses each album" />
<img src="docs/screenshots/storage.webp" width="16%" alt="Storage: usage, a storage limit and starred photos that are always kept" />
<img src="docs/screenshots/settings.webp" width="16%" alt="Settings: grouped toggles in one place" />
<img src="docs/screenshots/album.webp" width="16%" alt="Album: your photos, with the one on screen marked" />

[**Website**](https://snvishna.github.io/FrameShift/) · [**Download**](https://github.com/snvishna/FrameShift/releases/latest) · [Install guide](docs/INSTALL.md) · [Architecture](docs/ARCHITECTURE.md) · [Changelog](CHANGELOG.md)

</div>

## Features

- **Two taps to start.** Choose a folder or pick photos, and your wallpaper starts changing right away. Tap a screen to change its album or how often it changes.
- **Share to FrameShift.** Found a photo you love? Share it from Gallery, Google Photos, Camera or Files and pick the album it goes to. Your top albums appear right in Android's share menu, so it's one tap.
- **Organize as you go.** Long-press photos in an album to select them and move them to another album, or to a new one.
- **Auto-syncing folders.** Link any folder on your phone; photos you add later join the rotation automatically. Photos are read where they are, so a linked folder takes almost no extra space. Uses the Storage Access Framework, so FrameShift never asks for broad storage permission.
- **Google Photos.** Pick photos with Android's built-in photo picker, which includes Google Photos. No sign-in or setup.
- **Separate home and lock screens.** Give each screen its own album, timing, fit and dimming (say, people on the home screen and scenery on the lock screen), keep them in step, or leave one untouched.
- **Any interval** from 5 seconds to a week, with one-tap picks like 1 hour, 12 hours, 1 day and 1 week, with a no-repeat shuffle that shows every photo once before reshuffling.
- **On This Day.** On anniversaries, the rotation starts with photos taken on today's date in earlier years, using the date stored in each photo. Each one is shown once, then normal rotation carries on.
- **Smart framing.** FrameShift looks at where the detail and the faces are. A photo fills the screen when nothing important is lost; otherwise you see all of it, blending into a soft blur.
- **Previous and Next** for each screen, and *Apply now* to put any photo on the home screen, the lock screen or both.
- **Find the original.** Copy a photo's file name, or open the day it was taken in Google Photos.
- **Theme aware.** Optionally softens highlights in dark mode and harmonizes with Material You colors on Android 12+.
- **Battery conscious.** Pauses while the screen is off and under Battery Saver; intervals of 15 minutes or more run on WorkManager with no persistent service.
- **Small on your phone, sharp on your screen.** Shared and picked photos are stored at your screen's resolution, usually a third of the original size or less, with no visible difference. Each photo is stored once, however often you share it.
- **You decide how much space it uses.** Leave storage on *Auto*, or set a limit from 200 MB to 5 GB. When space runs short the oldest photos make room; **star** the ones you always want to keep.
- **Private by design.** No accounts or ads, and your photos never leave your phone. Shared and picked photos are kept in app-private storage; originals are never modified. See the [privacy policy](PRIVACY.md).

## Install

Download `FrameShift-vX.Y.Z.apk` from the [latest release](https://github.com/snvishna/FrameShift/releases/latest) on your phone and open it. See the [install guide](docs/INSTALL.md) for step-by-step instructions, checksum verification and troubleshooting.

## Your photos and your storage

| | Shared and picked photos | Photos in a linked folder |
|---|---|---|
| Where they live | A copy in FrameShift's private storage, sized for your screen | Where they already are; FrameShift reads them in place |
| Delete the original from your gallery | FrameShift keeps its copy | It leaves FrameShift at the next sync |
| Update FrameShift | Kept | Kept |
| Uninstall FrameShift | Kept only if you tick **Keep app data** (Android 10+) | Stay in your folder; link it again |

FrameShift's copies are for wallpapers, not archives: they are sized for your screen and drop camera details such as location. Keep your full-size originals in your gallery or Google Photos, or turn on **Settings → Storage → Keep original photos**. If you delete an original, star FrameShift's copy so the storage limit never removes it.

## How it works

```text
 Compose UI (Home · Albums · Settings)      Share sheet (ShareActivity, Direct Share)
          │ StateFlow / events                        │ staged copy → ShareImportWorker
   FrameShiftViewModel                                │
          │                                           │
 ┌────────┴──────────────────────────────┐            │
 │ Data                                  │◀───────────┘
 │  AlbumRepository (folders, picker)    │  Wallpaper engine
 │  PhotoStore (screen-sized, deduped)   │   RotationScheduler ── < 15 min ─▶ foreground timer service
 │  StorageBudget (limit, stars)         │                    └─ ≥ 15 min ─▶ WorkManager
 │  Room · DataStore                     │   WallpaperRotator (per-screen shuffle decks)
 └───────────────────────────────────────┘   WallpaperApplier (decode, frame, tone, apply)
```

Details: [Architecture](docs/ARCHITECTURE.md) · [Specification](docs/SPEC.md) · [Security model](SECURITY.md)

## Building from source

Requirements: **JDK 21** and the Android SDK (platform 36). Android Studio's bundled JDK works.

```bash
./gradlew :app:assembleDebug          # debug APK → app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest      # unit, Robolectric and Compose UI tests
./gradlew :app:lintDebug              # Android lint (fails on new issues)
./gradlew :app:assembleRelease        # minified release APK (unsigned without signing secrets)
```

Debug builds use the application ID `io.github.snvishna.frameshift.debug`, so they install alongside a release build.

## Releasing

Bump `frameshift.versionName` in `gradle.properties`, merge to `main`, then run the **Release** workflow from the Actions tab (or push a matching `vX.Y.Z` tag). GitHub Actions tests, builds, signs and publishes the release. See [Release process](docs/RELEASE_PROCESS.md), including the one-time signing setup.

## Contributing

Issues and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) first, and report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
