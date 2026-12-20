<div align="center">

# FrameShift

**Rotate your Android home and lock screen wallpapers from a photo folder or Google Photos — on your schedule, without draining your battery.**

[![CI](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml/badge.svg)](https://github.com/snvishna/FrameShift/actions/workflows/ci.yml)
[![Latest release](https://img.shields.io/github/v/release/snvishna/FrameShift?sort=semver)](https://github.com/snvishna/FrameShift/releases/latest)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

<img src="docs/screenshots/home.webp" width="19%" alt="Home: both screens side by side with Next and Pause" />
<img src="docs/screenshots/lock-screen.webp" width="19%" alt="Lock screen page: its own album, timing, fit and dimming" />
<img src="docs/screenshots/albums.webp" width="19%" alt="Albums: badges show which screen uses each album" />
<img src="docs/screenshots/settings.webp" width="19%" alt="Settings: grouped toggles in one place" />
<img src="docs/screenshots/setup.webp" width="19%" alt="Setup: one-tap permissions that keep changes on time" />

[**Download**](https://github.com/snvishna/FrameShift/releases/latest) · [Install guide](docs/INSTALL.md) · [Architecture](docs/ARCHITECTURE.md) · [Changelog](CHANGELOG.md)

</div>

## Features

- **Two taps to start.** Choose a folder or pick photos, and your wallpaper starts changing right away. Tap a screen to change its album or how often it changes.
- **Share to FrameShift.** Share photos from Gallery, Google Photos or Camera and pick the album they go to. Your top albums also appear directly in Android's share menu.
- **Auto-syncing folders.** Link any folder on your phone; photos you add later join the rotation automatically. Photos are read where they are, so a linked folder takes almost no extra space. Uses the Storage Access Framework, so FrameShift never asks for broad storage permission.
- **Google Photos.** Pick photos with Android's built-in photo picker, which includes Google Photos. No sign-in or setup.
- **Separate home and lock screens.** Give each screen its own album, timing, fit and dimming (say, people on the home screen and scenery on the lock screen), keep them in step, or leave one untouched.
- **Any interval** from 5 seconds to a week, with one-tap picks like 1 hour, 12 hours, 1 day and 1 week, with a no-repeat shuffle that shows every photo once before reshuffling.
- **On This Day.** On anniversaries, the rotation switches to photos taken on today's date in earlier years, using the date stored in each photo. Normal rotation resumes the next day.
- **Smart framing.** Landscape photos are shown whole over a blurred backdrop instead of being cropped into a portrait screen; portraits fill the screen, and on-device face detection keeps heads from being cut off.
- **Theme aware.** Optionally softens highlights in dark mode and harmonizes with Material You colors on Android 12+.
- **Battery conscious.** Pauses while the screen is off and under Battery Saver; intervals of 15 minutes or more run on WorkManager with no persistent service.
- **Small on your phone, sharp on your screen.** Shared and picked photos are stored at your screen's resolution, usually a third of the original size or less, with no visible difference. Set a storage limit or leave it on Auto; the oldest photos make room, and starred photos are always kept.
- **Private by design.** No accounts, analytics or ads. Shared and picked photos are kept in app-private storage; originals are never modified.

## Install

Download `FrameShift-vX.Y.Z.apk` from the [latest release](https://github.com/snvishna/FrameShift/releases/latest) on your phone and open it. See the [install guide](docs/INSTALL.md) for step-by-step instructions, checksum verification and troubleshooting.

## How it works

```text
 Compose UI (Home · Albums · Settings)
          │ StateFlow / events
   FrameShiftViewModel
          │
 ┌────────┴─────────────────────┐
 │ Data                         │ Wallpaper engine
 │  AlbumRepository (SAF, picker)│  RotationScheduler ── < 15 min ─▶ foreground timer service
 │  Room · DataStore            │                     └─ ≥ 15 min ─▶ WorkManager
 │                              │  WallpaperRotator (per-screen shuffle decks)
 └──────────────────────────────┘  WallpaperApplier (decode, frame, tone, apply)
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

Push a `vX.Y.Z` tag matching `frameshift.versionName` in `gradle.properties`; GitHub Actions tests, builds, signs and publishes the release. See [Release process](docs/RELEASE_PROCESS.md), including the one-time signing setup.

## Contributing

Issues and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md) first, and report security issues privately as described in [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
