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
| FR-1.1 | Users can link a local phone folder as an album without granting broad storage permissions. Its photos are read in place, never copied. | Implemented (`OpenDocumentTree`, `REFERENCE` photos) |
| FR-1.2 | Newly added photos in a linked local folder (and immediate subfolders) automatically enter the shuffle without manual re-import; photos deleted from the folder leave the album. | Implemented (`ContentObserver` + `ON_RESUME` + `LocalFolderSyncWorker`) |
| FR-1.3 | Users can link one or more phone folders to any album. The album keeps its picked photos and gathers every folder's photos; unlinking a folder removes only that folder's photos. | Implemented (`album_folders`) |
| FR-1.3a | When adding photos or a folder, users choose the album they go into (an existing one or a new one), so one album can grow over several picks. | Implemented |
| FR-1.4 | Users can import photos from Google Photos albums via Android's built-in photo picker, without signing in. Picked photos are stored by FrameShift, so they rotate offline. | Implemented |
| FR-1.5 | Users can manage multiple albums, browse their photos, apply any single photo immediately, rename albums, and delete albums without touching original files. Applying a photo asks for the home screen, the lock screen or both. | Implemented |
| FR-1.5a | A photo's preview shows its file name (tap to copy) and capture date, and opens that day in Google Photos. Several selected photos' names can be copied at once. | Implemented (`PhotoDialog`) |
| FR-1.6 | Users can share one or more photos from any app (Gallery, Google Photos, Camera, Files) to FrameShift and choose the album they go to, or create a new one, from a sheet shown over the sharing app. | Implemented (`ShareActivity`, `ShareImportWorker`) |
| FR-1.7 | The most-used albums appear as Direct Share targets in Android's share menu (Android 10+); sharing to one skips the chooser. | Implemented (`ShareShortcuts`) |
| FR-1.8 | A photo whose bytes an album already holds is not stored again, whether picked or shared. | Implemented (SHA-256 of the source bytes) |
| FR-1.9 | Users can move one or more stored photos (shared or picked) to another album or a new one: long-press to select in the album grid, or *Move* from a photo's preview. A moved photo keeps its star, capture date and place in the removal order; if the target already holds the same bytes, the moved copy is dropped and its star carried over. Linked-folder photos cannot be moved (the folder's sync would restore them). | Implemented (`AlbumRepository.movePhotos`, `MovePhotosDialog`) |

### FR-2: Rotation Schedule & Playback
| ID | Requirement | Status |
|---|---|---|
| FR-2.1 | Configurable switch interval in **Seconds** (min 5s), **Minutes**, **Hours** or **Days** (max 7 days), via quick picks spanning 30s to 1 week, steppers, or custom numeric entry. | Implemented |
| FR-2.2 | No-repeat shuffle deck (Fisher-Yates) persisted across restarts so every photo cycles once before reshuffling; newly synced photos weave into the active deck. | Implemented |
| FR-2.3 | Sequential playback mode toggleable as an alternative to shuffle. | Implemented |
| FR-2.4 | Immediate manual **Next photo** action from both the Home screen and foreground timer notification. | Implemented |
| FR-2.5 | **Previous** per screen, through up to 50 earlier photos. *Next* and the timer replay photos stepped back from before drawing new ones. Choosing other albums starts the history over. | Implemented (`past_photos` / `upcoming_photos`) |

### FR-3: Display Targeting
| ID | Requirement | Status |
|---|---|---|
| FR-3.1 | Support **Lock Screen Only**, **Home Screen Only**, **Both (Same Photo)**, and **Both (Independent Different Photos)**. | Implemented |
| FR-3.3 | Each screen can rotate through **several albums at once**. Their photos are mixed into one no-repeat deck; at least one album stays selected. | Implemented (`home_album_ids` / `lock_album_ids`) |
| FR-3.2 | When Lock Screen Only or Home Screen Only is active, strictly pass only the single target flag (`FLAG_LOCK` or `FLAG_SYSTEM`) to `WallpaperManager.setStream()` and reflect the untouched screen clearly in the Home screen preview. | Implemented |

### FR-4: Smart Framing & System Theme Adaptation
| ID | Requirement | Status |
|---|---|---|
| FR-4.1 | **Smart Fit** fills the screen whenever the crop keeps every face and at least 85% of the photo's detail (on-device ML Kit faces plus an edge and colour map); other photos are shown whole or nearly whole, fading softly into a blurred continuation of themselves, with a per-screen *Whole photo ↔ Fill screen* zoom slider. The in-app preview uses the same renderer. | Implemented |
| FR-4.2 | Additional explicit framing options: **Fit + Blur**, **Fit + Theme Canvas**, and **Fill Crop**. | Implemented |
| FR-4.3 | **System Theme Styling** automatically adapts wallpaper luminance/contrast to Android Dark vs Light theme, with optional **System Dynamic Accent Harmony** (Android 12+ Material You) and **Original** passthrough. | Implemented |
| FR-4.4 | Continuous wallpaper dimming slider (`0%` – `45%`) for icon and lock-clock legibility. | Implemented |

### FR-5: Photo Storage & Retention
| ID | Requirement | Status |
|---|---|---|
| FR-5.1 | Photos FrameShift stores (shared or picked) are kept at the smallest size that still fills the phone's screen without upscaling, as WebP quality 90; smaller photos are kept unchanged. Capture dates and orientation are preserved. | Implemented (`PhotoStore`, `PhotoOptimizer`) |
| FR-5.2 | *Keep original photos* stores photos byte for byte instead. | Implemented |
| FR-5.3 | *Settings → Storage* shows the space used and offers **Auto** (default: remove the oldest photos only when the phone is low on space) or a **custom limit** from 200 MB to 5 GB with an estimated photo count. Lowering the limit asks before removing photos. | Implemented (`StorageBudget`, `StorageSection`) |
| FR-5.4 | When over the limit, the oldest-added photos are removed first. Starred photos and the photos currently on the home or lock screen are never removed; if starred photos alone exceed the limit, nothing is removed and the user is warned. | Implemented |
| FR-5.5 | Users can star photos from an album, from the Home screen cards and from the rotation notification (*Keep*). | Implemented |
| FR-5.6 | After updating from a version that copied photos at full size, a one-time background task shrinks stored photos and replaces linked-folder copies with in-place reads. | Implemented (`StorageOptimizationWorker`) |
| FR-5.7 | Updates keep all data. On uninstall (Android 10+), the system offers *Keep app data* so a reinstall restores albums, photos, stars and settings. | Implemented (`hasFragileUserData`) |

---

## 2. Non-Functional Requirements

### NFR-1: Battery & Power Efficiency
- Sub-15-minute foreground rotation MUST suspend completely when the device screen turns off (`pauseWhenScreenOff = true` default) and wake cleanly on `ACTION_SCREEN_ON` / `ACTION_USER_PRESENT`.
- Rotation MUST pause automatically when Android Battery Saver is active or when battery level ≤ 15% and not charging (`respectBatterySaver = true` default).
- Intervals ≥ 15 minutes MUST execute via `WorkManager` rather than a foreground service.

### NFR-2: Security & Privacy
- **Zero Broad Storage Permissions:** Never declare `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, or `READ_MEDIA_VIDEO`.
- **No Accounts:** Never ask for an account or hold access tokens; photos arrive only through Android's pickers.
- **Path Confinement:** Every local cache read/write/delete MUST verify canonical path containment inside `context.filesDir/albums/` (and `noBackupFilesDir/share_staging/` for share batches).
- **Share Target Hardening:** Only `MainActivity` and `ShareActivity` are exported; the share target accepts `image/*` `content://` URIs only and refuses `file://`, so another app cannot make FrameShift read its private files.
- **No Backup:** Auto Backup and device transfer are off; data survives a reinstall only through the user's *Keep app data* choice.

### NFR-3: Accessibility & Adaptive UX
- Full edge-to-edge rendering (`enableEdgeToEdge()`) respecting `WindowInsets.safeDrawing` across Android 15/16.
- Adaptive navigation switching from `NavigationBar` (<600dp) to `NavigationRail` (≥600dp) with content max-width constraints (`680.dp`).
- Minimum `48.dp` interactive touch targets, meaningful `contentDescription`s, scalable `sp` typography, and deterministic `Modifier.testTag()` identifiers on primary controls.

### NFR-4: Google Play Policy Compliance
- Compliant with Google Play Developer Program and Google Play Creator Program policies: zero advertising SDKs, zero prohibited permissions (no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), a privacy policy linked in Settings, zero dynamic code loading, explicit `android:foregroundServiceType="specialUse"` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`, and custom adaptive launcher icon across all densities.

- Store listing and Play Console answers: [PLAY_STORE.md](PLAY_STORE.md).

### NFR-5: Storage Efficiency
- Unless *Keep original photos* is on, stored photos MUST NOT exceed the resolution needed to fill the screen. Linked folders MUST NOT be copied into app storage.
- Wallpaper decoding MUST always cover the target screen (no upscaling of photos large enough to fill it).
