# Testing Guide

FrameShift uses fast, deterministic **JVM Unit Tests**, **Robolectric Android JVM Tests**, and **Jetpack Compose UI Tests** so the entire verification suite runs reliably in CI and on developer workstations without requiring an Android emulator.

---

## Running the Test Suite

```bash
# Run all unit, Robolectric, and Compose UI tests
./gradlew :app:testDebugUnitTest

# Run with verbose test output
./gradlew :app:testDebugUnitTest --info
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
| `ExampleRobolectricTest` | Robolectric (`SDK 36`) | Application resource verification (`app_name == "FrameShift"`). |

---

## Guidelines for New Tests

1. Pin `@Config(sdk = [36])` on all Robolectric test classes.
2. Always call `composeTestRule.waitForIdle()` before asserting Compose UI state.
3. Target UI elements via `Modifier.testTag(...)` rather than fragile text-only lookups where appropriate.
4. Keep tests fully isolated from network access and physical device state using in-memory Room databases and temporary directories.
