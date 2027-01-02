# Testing Guide

FrameShift uses fast, deterministic **JVM Unit Tests**, **Robolectric Android JVM Tests**, and **Jetpack Compose UI Tests** so the entire verification suite runs reliably in CI and on developer workstations without requiring an Android emulator.

---

## Requirements

- **JDK 21.** Robolectric refuses to run Android SDK 35+ on older JDKs (`UnsupportedOperationException` from `DefaultSdkProvider`). CI pins Temurin 21.

## Running the Test Suite

```bash
# Run all unit, Robolectric, and Compose UI tests
./gradlew :app:testDebugUnitTest

# Run with verbose test output
./gradlew :app:testDebugUnitTest --info
```

Regenerate the README screenshots after UI changes:

```bash
./gradlew :app:testDebugUnitTest --tests '*ReadmeScreenshots*' -PscreenshotDir="$PWD/docs/screenshots"
```

The same command draws the wallpapers on the website. To preview the website, run `site/build.sh` and open `_site/index.html`. Merging to `main` publishes it through the *Website* workflow (once **Settings → Pages → Source** is set to *GitHub Actions*).

HTML test reports are generated at:
`app/build/reports/tests/testDebugUnitTest/index.html`

---

## Test Coverage Matrix

| Test Class | Type | Verified Behaviors |
|---|---|---|
| `RotationSettingsTest` | Pure JVM Unit | Interval millisecond calculations, 5-second minimum floor, 15-minute Foreground Service vs WorkManager boundary, interval formatting, safe default settings. |
| `WallpaperEngineTest` | Robolectric (`SDK 36`) | Strict Lock-only (`FLAG_LOCK`) vs Home-only (`FLAG_SYSTEM`) target isolation, no-repeat Fisher-Yates shuffle bag, automatic insertion of newly synced photos into active shuffle queue, Smart Fit & System Theme bitmap composition for both landscape and portrait inputs. |
| `FrameShiftUiTest` | Robolectric + Compose UI (`SDK 36`) | `HomeScreen` screen cards and first run, `ScreenSettingsScreen` lock modes, album choice, interval picker, framing and dimming, `SettingsScreen` toggles and theme, and album usage badges. |
| `PhotoDialogTest` | Robolectric + Compose UI (`SDK 36`) | One-line *Apply now* button, choosing the screen, copying the file name, the Google Photos day search using the capture date. |
| `StoreListingTest` | JVM | Google Play limits for the listing texts and graphics in `fastlane/`. |
| `RotationConcurrencyTest` | Robolectric (`SDK 36`) | Concurrent `rotateOnce()` calls (timer service + WorkManager + UI) draw every photo in the deck exactly once and record every switch. Fails without the rotation `Mutex`. |
| `ManifestPolicyTest` | Robolectric (`SDK 36`) | `app_name`, required wallpaper/FGS permissions, the absence of broad storage permissions, only `MainActivity` and `ShareActivity` exported, the share filter matching images only, Auto Backup off and *Keep app data* offered on uninstall. |
| `PerScreenRotationTest` | Robolectric (`SDK 36`) | Independent home and lock decks, lock modes, several albums per screen. |
| `OnThisDayTest` | Robolectric (`SDK 36`) | Capture-date parsing, anniversary rotation (each memory once, never stuck on one), schema 1→2 migration. |
| `AlbumFoldersTest` | Robolectric (`SDK 36`) | Several folders per album, unlinking, schema 2→3 migration. |
| `ImportWorkersTest` | Robolectric (`SDK 36`) | Folder-link and photo-picker workers, including the same photo picked twice being stored once. |
| `ReviewRequestTest` | Robolectric + Compose UI (`SDK 36`) | The review request waits for a week of use, appears only for Google Play installs, and never returns after an answer. |
| `PickedPhotosAccessTest` | Robolectric (`SDK 36`) | Picked photos stay readable for the background import, and the access is given back afterwards. |
| `PhotoSizingTest` | Pure JVM Unit | Storage cover size (portrait, landscape, small photos never upscaled, 200 MP, EXIF rotation) and wallpaper decode size. |
| `PhotoStorageTest` | Robolectric native graphics | WebP storage with source hash and capture date, duplicates, *Keep original photos*, linked folders read in place, unreadable references skipped, and the one-time storage migration. |
| `ShareIntentsTest` | Robolectric (`SDK 36`) | `SEND` / `SEND_MULTIPLE` parsing, mixed types, `file://` refused, `ClipData` fallback, shortcut album ids. |
| `ShareImportWorkerTest` | Robolectric (`SDK 36`) | Staging, new and existing albums, duplicates, recreating a deleted album, stale batch clean-up, path confinement. |
| `ShareShortcutsTest` | Pure JVM Unit | Which albums become Direct Share targets, and in what order. |
| `ShareSheetTest` | Robolectric + Compose UI | The album chooser and its progress state. |
| `StorageBudgetTest` | Robolectric (`SDK 36`) | Eviction order, starred and on-screen photos kept, folder photos ignored, starred-over-limit, Auto mode, `preview()` = `enforce()`, shared files and album covers. |
| `MovePhotosTest` | Robolectric + Room + Compose UI | Moving photos between albums: files follow the row, stars and order kept, duplicates merged, linked-folder photos left alone, name clashes, covers; long-press selection, *Select all*, the move dialog and moving into a new album. |
| `StorageSettingsUiTest` | Robolectric + Compose UI | *Settings → Storage* usage, limit confirmation dialog, Auto/Custom, stars on album tiles and Home cards. |
| `ReadmeScreenshots` | Robolectric native graphics | Renders the README screenshots in `docs/screenshots/`. Skipped unless `-PscreenshotDir` is passed (see below). |

---

## Guidelines for New Tests

1. Pin `@Config(sdk = [36])` on all Robolectric test classes.
2. Call `composeTestRule.waitForIdle()` before asserting Compose UI state. Screens with infinite animations (live countdown) never idle; drive `mainClock` manually there, as `ReadmeScreenshots` does.
3. Target UI elements via `Modifier.testTag(...)` rather than fragile text-only lookups where appropriate.
4. Keep tests fully isolated from network access and physical device state using in-memory Room databases and temporary directories.
