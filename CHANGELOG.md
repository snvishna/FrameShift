# Changelog

All notable changes to **FrameShift** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
