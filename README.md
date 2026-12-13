# FrameShift

**Automated Android Wallpaper & Lock Screen Rotator for Local Folders and Google Photos Albums**

[![Android](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%E2%80%9336)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-E87A48.svg)](LICENSE)

FrameShift connects to your **local phone folders** (with automatic background & real-time sync) or **Google Photos albums**, and automatically shuffles your **Home Screen**, **Lock Screen**, or **both independently** at any custom interval from **5 seconds to 24 hours**—with smart aspect-ratio framing, system theme toning, and screen-aware battery protection.

---

## Key Features

- **Automatic Local Folder Sync (Zero Storage Permissions):** Link any folder on your phone via Android's Storage Access Framework (`OpenDocumentTree`). New photos added to the folder (and immediate subfolders) are automatically detected via `ContentObserver`, `ON_RESUME` sync, and a battery-friendly periodic `WorkManager` job, then woven directly into your active shuffle deck.
- **Google Photos Integration:** Browse Google Photos albums directly via Android's native Cloud Photo Picker (`PickMultipleVisualMedia`) with zero extra setup, or connect via the official Google Photos Picker API (`photospicker.googleapis.com/v1`) using OAuth 2.0.
- **Strict Target Isolation:** Choose **Lock Screen Only**, **Home Screen Only**, **Home & Lock (Same Photo)**, or **Home & Lock (Different Shuffled Photos)**. Uses `WallpaperManager.setStream()` with exact screen bounds (`visibleCropHint`) and `allowBackup = false` so untargeted screens stay untouched.
- **Smart Positioning & Scaling:**
  - **Smart Fit (Default):** Automatically detects photo orientation—wide landscape photos render uncropped over a fast color-matched blurred ambient backdrop (no awkward zoom-in), while portrait shots fill cleanly with upper-third focal bias so faces and horizons stay framed.
  - Also supports **Fit + Blur**, **Fit + Theme Canvas**, and **Fill Crop**.
- **System Default Theme Adaptation:**
  - **Adapt to System Dark / Light:** Automatically softens harsh white peaks in Dark Mode and gently lifts shadows in Light Mode.
  - **System Dynamic Accent Harmony:** Harmonizes wallpapers and the app's Material 3 palette with your device's Android 12+ Material You dynamic colors.
- **Battery-Smart Hybrid Scheduler:**
  - **Intervals < 15 minutes:** Screen-aware `specialUse` foreground service that completely suspends while the screen is off (zero pocket wakeups), resumes cleanly on screen wake, and pauses under Android Battery Saver or low battery (≤ 15%).
  - **Intervals ≥ 15 minutes:** Delegates to Android `WorkManager` with `RequiresBatteryNotLow` constraints for near-zero idle power draw.
- **Smart No-Repeat Shuffle Deck:** Persisted Fisher-Yates bag shuffle ensures every photo in your album displays once before reshuffling, with zero back-to-back repeats.

---

## Architecture Overview

FrameShift follows clean **MVVM** architecture with unidirectional state flow (`StateFlow`), manual constructor dependency injection (`AppContainer`), and strict separation between UI, scheduling, image composition, and storage.

```text
┌──────────────────────────────────────────────────────────────────────┐
│                   Jetpack Compose UI (Material 3)                    │
│   StudioScreen  │  AlbumsScreen  │  AlbumDetailScreen  │ Schedule    │
└───────────────────────────────┬──────────────────────────────────────┘
                                │ StateFlow / UiEvent
┌───────────────────────────────▼──────────────────────────────────────┐
│                        FrameShiftViewModel                           │
└──────────────┬───────────────────────────────────┬───────────────────┘
               │                                   │
┌──────────────▼──────────────────┐ ┌──────────────▼───────────────────┐
│        Data & Sync Layer        │ │   Wallpaper & Scheduler Engine   │
│  • AlbumRepository (SAF + API)  │ │  • RotationScheduler (Hybrid)    │
│  • AppDatabase (Room + KSP)     │ │  • WallpaperRotationService      │
│  • SettingsRepository(DataStore)│ │  • WallpaperRotationWorker       │
│  • GooglePhotosPickerApi        │ │  • LocalFolderSyncWorker         │
│  • GooglePhotosAuthManager      │ │  • WallpaperRotator (Bag Shuffle)│
│                                 │ │  • WallpaperApplier (Smart Fit)  │
└─────────────────────────────────┘ └──────────────────────────────────┘
```

For full technical details, see:
- [Architecture Guide](docs/ARCHITECTURE.md)
- [Product & Technical Specification](docs/SPEC.md)
- [Testing Guide](docs/TESTING.md)
- [Release & Distribution Process](docs/RELEASE_PROCESS.md)
- [Security Policy](SECURITY.md)

---

## Getting Started

### Prerequisites
- Android Studio Ladybug / Meerkat or newer (JDK 17+)
- Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`)

### Build & Run Locally

```bash
# Run all JVM unit, Robolectric, and Compose UI tests
./gradlew :app:testDebugUnitTest

# Build debug APK
./gradlew :app:assembleDebug

# Run release vital lint checks
./gradlew :app:lintVitalRelease
```

### Optional: Google Photos Picker API OAuth Setup
Android's built-in Cloud Photo Picker works out of the box with no configuration. If you also want to use the **Google Photos Cloud Picker API** OAuth session mode:
1. Enable the **Google Photos Picker API** in your Google Cloud project.
2. Create an **Android OAuth 2.0 Client ID** matching `applicationId = "com.aistudio.frameshift.qvmxkr"` and your signing keystore's SHA-1 fingerprint.
3. Configure the OAuth consent screen with scope `https://www.googleapis.com/auth/photospicker.mediaitems.readonly`.

---

## Automated Releases & APK Downloads

Pushing a semantic version tag (e.g., `v2.0.0`) automatically triggers the [Release GitHub Action](.github/workflows/release.yml), which:
1. Runs the complete unit + Robolectric test suite as a required gate.
2. Builds the APK (signed release APK + AAB when keystore secrets are configured, or ready-to-install debug APK otherwise).
3. Computes SHA-256 checksums (`SHA256SUMS.txt`).
4. Publishes a **GitHub Release** with attached installable `.apk` artifacts.

See [docs/RELEASE_PROCESS.md](docs/RELEASE_PROCESS.md) for signing secrets and Play Console Internal Testing setup.

---

## Contributing & License

Contributions are welcome—please read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request.

Licensed under the [MIT License](LICENSE).
