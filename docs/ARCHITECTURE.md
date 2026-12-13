# FrameShift Architecture

This document describes the internal system design, threading model, data persistence, wallpaper rendering pipeline, and power management architecture of **FrameShift**.

---

## 1. Module & Package Structure

```text
app/src/main/java/io/github/snvishna/frameshift/
├── FrameShiftApplication.kt         # Application entry point & AppContainer DI graph
├── MainActivity.kt                  # Single-activity edge-to-edge Compose host
├── data/
│   ├── local/
│   │   ├── AlbumEntity.kt           # Room entities: AlbumEntity, PhotoEntity, AlbumWithCount
│   │   ├── AlbumDao.kt              # Parameterized SQL queries & reactive Flow projections
│   │   └── AppDatabase.kt           # Singleton Room database (frameshift_gallery.db)
│   ├── photos/
│   │   ├── GooglePhotosPickerApi.kt # Retrofit + Moshi API & strict HTTPS host allowlists
│   │   └── GooglePhotosAuthManager.kt # Play Services Identity AuthorizationClient wrapper
│   ├── preferences/
│   │   └── SettingsRepository.kt    # Jetpack DataStore Preferences for rotation state & config
│   ├── repository/
│   │   └── AlbumRepository.kt       # Unified SAF folder sync, Cloud Picker & API ingestion
│   └── work/
│       ├── ImportWork.kt            # Unique work names, data keys & ImportWorkScheduler (enqueue/observe)
│       ├── ImportWorker.kt          # Base: expedited, foreground (dataSync) progress notification
│       ├── GooglePhotosImportWorker.kt # Polls a Picker API session & downloads the selection
│       ├── SystemPickerImportWorker.kt # Copies persisted photo-picker URIs into app storage
│       └── LocalFolderLinkWorker.kt # Links a SAF folder & runs its initial sync
├── wallpaper/
│   ├── WallpaperApplier.kt          # ImageDecoder, Smart Fit, blur engine, theme toning & setStream
│   ├── WallpaperRotator.kt          # Fisher-Yates bag shuffle & strict target isolation
│   ├── WallpaperRotationService.kt  # Screen-aware & battery-aware <15m foreground service
│   ├── WallpaperRotationWorker.kt   # WorkManager periodic worker for >=15m schedules
│   ├── LocalFolderSyncWorker.kt     # WorkManager periodic worker for linked folder auto-sync
│   ├── RotationRestoreReceiver.kt   # Restores the timer service after reboot / app update
│   └── RotationScheduler.kt         # Unified orchestrator switching FGS vs WorkManager
└── ui/
    ├── FrameShiftViewModel.kt       # Unidirectional StateFlow + SharedFlow events
    ├── FrameShiftApp.kt             # Adaptive NavigationBar/Rail shell & ActivityResult launchers
    ├── screens/
    │   ├── StudioScreen.kt          # "Home" tab: first-run Add photos card, Home/Lock preview, quick controls
    │   ├── AlbumsScreen.kt          # Add photos sheet; tap a card to use it, ⋮ for view/sync/delete
    │   ├── AlbumDetailScreen.kt     # Cached photo grid with quick-apply & management
    │   └── ScheduleScreen.kt        # Frequency, target, framing, theme & battery settings
    └── theme/
        ├── Color.kt                 # Editorial Darkroom & Alabaster Gallery palettes
        ├── Type.kt                  # Bundled Playfair Display, Plus Jakarta Sans & JetBrains Mono
        └── Theme.kt                 # Material 3 theme with optional Android 12+ dynamic color
```

---

## 2. Dependency Injection & Concurrency

- **Constructor Injection (`AppContainer`):** Instantiated once in `FrameShiftApplication.onCreate()`. Every repository, engine component, and ViewModel receives explicit dependencies via constructor parameters, keeping unit and Robolectric tests fast and deterministic without reflection overhead.
- **Coroutines & Flows:**
  - All database reads expose reactive `Flow<T>` streams combined inside `FrameShiftViewModel` via `stateIn(SharingStarted.WhileSubscribed(5_000))`.
  - All disk I/O, `DocumentsContract` queries, network calls, bitmap decoding, blur passes, and `WallpaperManager.setStream()` calls execute strictly on `Dispatchers.IO`.
- **Serialization of shared state:**
  - `WallpaperRotator` guards `rotateOnce()` / `applySpecificPhoto()` with a `Mutex`. Rotations can be requested concurrently by the timer service, WorkManager, the in-app button and the notification action; each one reads, draws from and rewrites the persisted shuffle deck, so they must not interleave (covered by `RotationConcurrencyTest`).
  - `AlbumRepository` guards local-folder sync with a `Mutex` so overlapping triggers (ContentObserver, resume, worker, rotator) cannot import the same new file twice.
- **Process-lifetime work:** `AppContainer.applicationScope` (`SupervisorJob` + logging `CoroutineExceptionHandler`) runs work that must outlive a component, e.g. persisting the notification's *Pause* action after the service is destroyed, or the boot receiver's `goAsync()` work.

---

## 3. Storage & Sync Architecture

### 3.1 Local Phone Folder Auto-Sync (Zero Broad Permissions)
FrameShift never declares `READ_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES`. Instead, it uses Android's **Storage Access Framework (`ActivityResultContracts.OpenDocumentTree`)**:
1. Persists read access via `contentResolver.takePersistableUriPermission(treeUri, FLAG_GRANT_READ_URI_PERMISSION)`.
2. Scans root and immediate non-hidden subfolders via `DocumentsContract.buildChildDocumentsUriUsingTree`.
3. Incrementally diffs discovered `documentId`s against `PhotoEntity.remoteMediaId`:
   - Newly added images are copied into app-private storage (`filesDir/albums/album_<id>/`) with canonical path confinement checks.
   - Images removed from the source folder are pruned from both Room and the private cache.
4. **4-Layer Automatic Sync Triggers:**
   - **Real-time:** `ContentObserver` attached to the active folder's children URI inside `WallpaperRotationService` (debounced by 2.5s to coalesce bursts).
   - **Foreground resume:** Silent `syncAllLocalFoldersSilently()` on `Lifecycle.Event.ON_RESUME`.
   - **Periodic background:** `LocalFolderSyncWorker` scheduled every 30 minutes with `RequiresBatteryNotLow(true)`.
   - **Rotation fallback:** Throttled check inside `WallpaperRotator.rotateOnce()` (at most once every 10 minutes).

### 3.2 Google Photos Integration
- **Android Cloud Photo Picker (`PickMultipleVisualMedia`):** Zero-permission system UI that natively surfaces Google Photos albums via Android's Cloud Media Provider.
- **Google Photos Picker API (`photospicker.googleapis.com/v1`):** Requests `photospicker.mediaitems.readonly` via Play Services `AuthorizationClient`, creates a picker session, opens the validated `pickerUri` in Chrome Custom Tabs, polls `mediaItemsSet`, downloads photos before the 60-minute `baseUrl` expiry, and deletes the session.

### 3.3 Background Imports (WorkManager)
User-initiated imports can take minutes (the Picker API flow polls for up to 5 minutes while the user is in a Custom Tab), so their long-running part runs in WorkManager instead of `viewModelScope` and survives the app being backgrounded, the ViewModel being cleared or the process being killed:

| Import | Unique work name / policy | ViewModel does first | Worker (`data/work/`) |
|---|---|---|---|
| Google Photos Picker API | `import_google_photos_picker` / `REPLACE` (a new session supersedes an abandoned one) | Authorize, create the session, open `pickerUri` | `GooglePhotosImportWorker` → `pollAndImportPickerSession()` |
| Local folder link | `import_local_folder` / `APPEND_OR_REPLACE` | `takePersistableUriPermission` on the tree (fails fast if refused) | `LocalFolderLinkWorker` → `linkAndSyncLocalFolder()`, then records the sync time and ensures the periodic sync |
| Photo picker selection | `import_system_picker` / `APPEND_OR_REPLACE` | Persist read access to *every* URI, write the URI list to `noBackupFilesDir/pending_imports/` (input `Data` is capped at 10 KB) | `SystemPickerImportWorker` → `importFromSystemPhotoPicker()`, then releases the grants and deletes the list |

- Workers are thin: `AlbumRepository` does the work, and every worker sets the new album active if none is (as the ViewModel used to).
- Requests are expedited (`RUN_AS_NON_EXPEDITED_WORK_REQUEST` when out of quota) and promote themselves with `setForeground()` to a `dataSync` foreground service (`SystemForegroundService` is merged into the manifest with `foregroundServiceType="dataSync"`), showing a silent, low-importance progress notification on the *Photo Imports* channel.
- Progress is published with `setProgress()` (text, done/total, picker phase). `FrameShiftViewModel` observes `getWorkInfosForUniqueWorkFlow()` and maps it to the existing `PickerSessionProgress`, `isImportingLocal` and `localImportProgressText` state, emitting the completion/failure snackbar once per work it saw running (finished work from an earlier app session is not replayed). *Cancel Session* cancels the unique work.
- The OAuth access token is passed as worker input data and is therefore persisted in WorkManager's app-private database until the work is pruned; this is accepted because the token is short-lived (~1 h) and read-only scoped. It is never logged.
- Photo-picker grants belong to the receiving activity, so if any selected URI cannot be persisted (e.g. a provider without persistable grants) that selection is copied in-process as before rather than risking unreadable URIs in the worker.

### 3.4 On This Day
On a photo's anniversary (same month and day, earlier year), `WallpaperRotator` rotates only through that day's memories, least recently shown first, and leaves the persisted shuffle deck untouched so normal rotation resumes the next day.
- **Capture dates** are read once per photo by `AlbumRepository.ensureCaptureDates()` from the cached copy's EXIF (`DateTimeOriginal`, then `DateTimeDigitized`, then `DateTime`), falling back to a date in the file name (`IMG_20231213_…`, `PXL_…`, `Screenshot_2023-12-13…`). Imports copy files byte for byte, so EXIF survives for every source.
- They are stored in `photos.captureDate` as a `yyyyMMdd` integer, not an instant: EXIF has no reliable time zone and only the calendar day matters. `NULL` means not yet scanned, `0` means no date found.
- 29 February photos appear on 28 February in common years. Dates in the future are ignored.
- Schema version 2 adds the column through a Room `AutoMigration`; `OnThisDayTest` verifies it with `MigrationTestHelper` against the exported schemas.

---

## 4. Wallpaper Composition & Target Isolation Pipeline

`WallpaperApplier` processes every wallpaper on `Dispatchers.IO`:

1. **Memory-Safe Decoding:** Uses `ImageDecoder` (API 28+) with EXIF orientation support and target size clamping (`1.25x` display max dimension), falling back to two-pass `BitmapFactory` (`inSampleSize`) on API 24–27.
2. **Smart Fit Classifier:**
   - Computes `srcRatio = srcW / srcH` vs `targetRatio = screenW / screenH`.
   - If `SMART_FIT` and `srcRatio > targetRatio * 1.28f` (landscape on portrait screen) or `< 0.65f`: draws a downscaled 2-pass box-blurred ambient backdrop (48px wide, fast O(1) memory) tinted to the active system theme, then draws the complete uncropped sharp image centered with subtle drop shadow.
   - Otherwise fills edge-to-edge with a **face-aware crop** (`FaceAwareCrop`):
     - Faces are found on-device with ML Kit through Google Play services (`MlKitFaceLocator`), on a copy downscaled to 720 px, only when the photo will actually be cropped. The model is delivered by Play services (`com.google.mlkit.vision.DEPENDENCIES` = `face`), so the APK stays small and nothing leaves the phone.
     - The crop keeps every prominent face (faces under 12% of the largest face's area count as background) with room for hair and chin, placed just above the middle of the screen, below the lock-screen clock. If the group cannot fit, it keeps the largest face.
     - Without faces, or if detection is unavailable or takes over 5 s, it falls back to the centre for wide photos and an upper-middle band (`36%` from top) for tall ones. Detection failures never fail the wallpaper change.
3. **System Theme Toning:**
   - Inspects `Configuration.UI_MODE_NIGHT_MASK`.
   - Applies a `ColorMatrix` darkroom curve in Dark Mode (`0.84` peak luminance, `0.92` saturation) or luminous clarity curve in Light Mode (`1.04` scale, `+8` shadow lift).
   - In `SYSTEM_ACCENT_HARMONY` mode, reads Android 12+ `system_accent1` / `system_neutral1` resources for subtle tonal cohesion.
4. **Target Isolation:**
   - Compresses the composed frame to JPEG (quality 92) and calls `WallpaperManager.setStream(stream, Rect(0, 0, targetWidth, targetHeight), false, flags)` with strictly `FLAG_LOCK` or `FLAG_SYSTEM`, preventing unintended cross-screen mirroring and parallax over-zoom.

---

## 5. Power & Battery Architecture

| Interval | Execution Engine | Power Safeguards |
|---|---|---|
| `5s – 14m 59s` | `WallpaperRotationService` (`specialUse` FGS) | Suspends timer completely on `ACTION_SCREEN_OFF`; resumes on `ACTION_SCREEN_ON`/`ACTION_USER_PRESENT` with single catch-up shift; pauses during `isPowerSaveMode` or non-charging battery ≤ 15%; throttles inline folder scans to ≥10 min. |
| `≥ 15m` | `WorkManager` (`WallpaperRotationWorker`) | No persistent service or notification; `RequiresBatteryNotLow` constraint; checks `isPowerSaveMode` before decoding. |
| Local Folder Auto-Sync | `LocalFolderSyncWorker` (30m) + `ContentObserver` | Only runs background WorkManager sync when battery is not low; `ContentObserver` debounces file bursts. |
| Reboot / app update | `RotationRestoreReceiver` | `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` re-arm an active rotation (WorkManager re-arms itself; the timer service would otherwise stay stopped). `onAppResumed()` also idempotently restarts the service if the system killed it. |

---

## 6. Backup Policy

Auto Backup and device-to-device transfer are disabled (`allowBackup="false"` plus exclude-all `data_extraction_rules.xml`). The Room database stores absolute cache paths and Storage Access Framework grants that are meaningless after a restore, and the photo cache would routinely exceed the 25 MB Auto Backup quota, which causes the entire backup to be skipped.
