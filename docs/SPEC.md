# FrameShift Product & Technical Specification

- **Product Name:** FrameShift
- **Application ID:** `io.github.snvishna.frameshift` (debug builds: `io.github.snvishna.frameshift.debug`)
- **Version:** defined once as `frameshift.versionName` in `gradle.properties`; `versionCode` is derived (`major*10000 + minor*100 + patch`)
- **Platform Targets:** Android 7.0+ (`minSdk = 24`), Target/Compile SDK 36 (Android 16)

---

## 1. Functional Requirements

### FR-1: Album Sources & Synchronization
| ID | Requirement | Status |
|---|---|---|
| FR-1.1 | Users can link a local phone folder as a reference album without granting broad storage permissions. | Implemented (`OpenDocumentTree`) |
| FR-1.2 | Newly added photos in a linked local folder (and immediate subfolders) automatically enter the shuffle without manual re-import; deleted source photos are pruned from cache. | Implemented (`ContentObserver` + `ON_RESUME` + `LocalFolderSyncWorker`) |
| FR-1.3 | Users can link one or more phone folders to any album. The album keeps its picked photos and gathers every folder's photos; unlinking a folder removes only that folder's photos. | Implemented (`album_folders`) |
| FR-1.3a | When adding photos or a folder, users choose the album they go into (an existing one or a new one), so one album can grow over several picks. | Implemented |
| FR-1.4 | Users can import photos from Google Photos albums via Android's built-in photo picker, without signing in. | Implemented |
| FR-1.5 | Users can manage multiple reference albums, inspect cached photos, apply any single photo immediately, rename albums, and delete albums without touching original files. | Implemented |

### FR-2: Rotation Schedule & Playback
| ID | Requirement | Status |
|---|---|---|
| FR-2.1 | Configurable switch interval in **Seconds** (min 5s), **Minutes**, **Hours** or **Days** (max 7 days), via quick picks spanning 30s to 1 week, steppers, or custom numeric entry. | Implemented |
| FR-2.2 | No-repeat shuffle deck (Fisher-Yates) persisted across restarts so every photo cycles once before reshuffling; newly synced photos weave into the active deck. | Implemented |
| FR-2.3 | Sequential playback mode toggleable as an alternative to shuffle. | Implemented |
| FR-2.4 | Immediate manual **Next photo** action from both the Home screen and foreground timer notification. | Implemented |

### FR-3: Display Targeting
| ID | Requirement | Status |
|---|---|---|
| FR-3.1 | Support **Lock Screen Only**, **Home Screen Only**, **Both (Same Photo)**, and **Both (Independent Different Photos)**. | Implemented |
| FR-3.3 | Each screen can rotate through **several albums at once**. Their photos are mixed into one no-repeat deck; at least one album stays selected. | Implemented (`home_album_ids` / `lock_album_ids`) |
| FR-3.2 | When Lock Screen Only or Home Screen Only is active, strictly pass only the single target flag (`FLAG_LOCK` or `FLAG_SYSTEM`) to `WallpaperManager.setStream()` and reflect the untouched screen clearly in the Home screen preview. | Implemented |

### FR-4: Smart Framing & System Theme Adaptation
| ID | Requirement | Status |
|---|---|---|
| FR-4.1 | **Smart Fit** fills the screen whenever the crop keeps every face and most of the photo (face-aware, on-device ML Kit); wider shots are shown whole, fading softly into a blurred backdrop, with a per-screen *Whole photo ↔ Fill screen* zoom slider. The in-app preview uses the same renderer. | Implemented |
| FR-4.2 | Additional explicit framing options: **Fit + Blur**, **Fit + Theme Canvas**, and **Fill Crop**. | Implemented |
| FR-4.3 | **System Theme Styling** automatically adapts wallpaper luminance/contrast to Android Dark vs Light theme, with optional **System Dynamic Accent Harmony** (Android 12+ Material You) and **Original** passthrough. | Implemented |
| FR-4.4 | Continuous wallpaper dimming slider (`0%` – `45%`) for icon and lock-clock legibility. | Implemented |

---

## 2. Non-Functional Requirements

### NFR-1: Battery & Power Efficiency
- Sub-15-minute foreground rotation MUST suspend completely when the device screen turns off (`pauseWhenScreenOff = true` default) and wake cleanly on `ACTION_SCREEN_ON` / `ACTION_USER_PRESENT`.
- Rotation MUST pause automatically when Android Battery Saver is active or when battery level ≤ 15% and not charging (`respectBatterySaver = true` default).
- Intervals ≥ 15 minutes MUST execute via `WorkManager` rather than a foreground service.

### NFR-2: Security & Privacy
- **Zero Broad Storage Permissions:** Never declare `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, or `READ_MEDIA_VIDEO`.
- **No Accounts:** Never ask for an account or hold access tokens; photos arrive only through Android's pickers.
- **Path Confinement:** Every local cache read/write/delete MUST verify canonical path containment inside `context.filesDir/albums/`.

### NFR-3: Accessibility & Adaptive UX
- Full edge-to-edge rendering (`enableEdgeToEdge()`) respecting `WindowInsets.safeDrawing` across Android 15/16.
- Adaptive navigation switching from `NavigationBar` (<600dp) to `NavigationRail` (≥600dp) with content max-width constraints (`680.dp`).
- Minimum `48.dp` interactive touch targets, meaningful `contentDescription`s, scalable `sp` typography, and deterministic `Modifier.testTag()` identifiers on primary controls.

### NFR-4: Google Play Policy Compliance
- Compliant with Google Play Developer Program and Google Play Creator Program policies: zero advertising SDKs, zero prohibited permissions, zero dynamic code loading, explicit `android:foregroundServiceType="specialUse"` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, and custom adaptive launcher icon across all densities.
