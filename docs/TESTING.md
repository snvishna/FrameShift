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

HTML test reports are generated at:
`app/build/reports/tests/testDebugUnitTest/index.html`

---

## Test Coverage Matrix

| Test Class | Type | Verified Behaviors |
|---|---|---|
| `RotationSettingsTest` | Pure JVM Unit | Interval millisecond calculations, 5-second minimum floor, 15-minute Foreground Service vs WorkManager boundary, interval formatting, safe default settings. |
| `GooglePhotosSecurityTest` | Robolectric (`SDK 36`) | Strict HTTPS allowlisting for `pickerUri` and `baseUrl` media downloads, rejection of HTTP/JavaScript/spoofed-host URLs, polling duration parsing & clamping. |
| `WallpaperEngineTest` | Robolectric (`SDK 36`) | Strict Lock-only (`FLAG_LOCK`) vs Home-only (`FLAG_SYSTEM`) target isolation, no-repeat Fisher-Yates shuffle bag, automatic insertion of newly synced photos into active shuffle queue, Smart Fit & System Theme bitmap composition for both landscape and portrait inputs. |
| `FrameShiftUiTest` | Robolectric + Compose UI (`SDK 36`) | `StudioScreen` honest untouched-screen state in Lock-only mode, Home/Lock preview toggling, `ScheduleScreen` unit switching, framing/theme selection, and battery protection toggles. |
| `RotationConcurrencyTest` | Robolectric (`SDK 36`) | Concurrent `rotateOnce()` calls (timer service + WorkManager + UI) draw every photo in the deck exactly once and record every switch. Fails without the rotation `Mutex`. |
| `ManifestPolicyTest` | Robolectric (`SDK 36`) | `app_name`, required wallpaper/FGS permissions, and the absence of broad storage permissions. |
| `ReadmeScreenshots` | Robolectric native graphics | Renders the README screenshots in `docs/screenshots/`. Skipped unless `-PscreenshotDir` is passed (see below). |

---

## Guidelines for New Tests

1. Pin `@Config(sdk = [36])` on all Robolectric test classes.
2. Call `composeTestRule.waitForIdle()` before asserting Compose UI state. Screens with infinite animations (live countdown) never idle; drive `mainClock` manually there, as `ReadmeScreenshots` does.
3. Target UI elements via `Modifier.testTag(...)` rather than fragile text-only lookups where appropriate.
4. Keep tests fully isolated from network access and physical device state using in-memory Room databases and temporary directories.
