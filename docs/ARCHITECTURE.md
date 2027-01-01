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
│   │   ├── CaptureDates.kt          # EXIF / file-name capture dates for On This Day
│   │   ├── PhotoDecoder.kt          # Opens a File or content Uri; decodes upright at a target size
│   │   ├── PhotoLocation.kt         # pixelLocation / imageModelOf: file path or content URI
│   │   └── PhotoSource.kt           # isReference, imageModel()
│   ├── storage/
│   │   ├── PhotoStore.kt            # The single path into app storage (dedupe, optimize)
│   │   ├── PhotoOptimizer.kt        # Screen-sized WebP for photos larger than the screen
│   │   ├── PhotoSizing.kt           # Pure sizing math (cover size, decode size)
│   │   ├── StorageMigration.kt      # One-time optimization of photos stored by earlier versions
│   │   ├── StorageBudget.kt         # Keeps owned photos under the storage limit
│   │   └── StorageNotifications.kt  # "Made room" notification after a clean-up
│   ├── preferences/
│   │   └── SettingsRepository.kt    # Jetpack DataStore Preferences for rotation state & config
│   ├── repository/
│   │   └── AlbumRepository.kt       # Unified SAF folder sync, Cloud Picker & API ingestion
│   └── work/
│       ├── ImportWork.kt            # Unique work names, data keys & ImportWorkScheduler (enqueue/observe)
│       ├── ImportWorker.kt          # Base: expedited, foreground (dataSync) progress notification
│       ├── SystemPickerImportWorker.kt # Copies persisted photo-picker URIs into app storage
│       ├── ShareImportWorker.kt     # Adds a staged share batch to an album (see §3.8)
│       ├── LocalFolderLinkWorker.kt # Links a SAF folder & runs its initial sync
│       └── StorageOptimizationWorker.kt # Runs StorageMigration once per install
├── wallpaper/
│   ├── WallpaperApplier.kt          # ImageDecoder, rendering (also used for the in-app preview), theme toning & setStream
│   ├── WallpaperRotator.kt          # Fisher-Yates bag shuffle & strict target isolation
│   ├── WallpaperRotationService.kt  # Screen-aware & battery-aware <15m foreground service
│   ├── WallpaperRotationWorker.kt   # WorkManager periodic worker for >=15m schedules
│   ├── LocalFolderSyncWorker.kt     # WorkManager periodic worker for linked folder auto-sync
│   ├── RotationRestoreReceiver.kt   # Restores the timer service after reboot / app update
│   └── RotationScheduler.kt         # Unified orchestrator switching FGS vs WorkManager
└── ui/
    ├── FrameShiftViewModel.kt       # Unidirectional StateFlow + SharedFlow events
    ├── FrameShiftApp.kt             # Single-screen NavHost shell & ActivityResult launchers
    ├── screens/
    │   ├── HomeScreen.kt            # Main screen: Home & Lock cards with Next, Pause, first-run card
    │   ├── ScreenSettingsScreen.kt  # One screen's album, timing, fit & dimming (lock: same/own/off)
    │   ├── SettingsScreen.kt        # Grouped app-wide settings: keep running, photos, storage, battery, colors
    │   ├── AlbumsScreen.kt          # Add photos sheet; Home/Lock badges; ⋮ for view/sync/delete
    │   └── AlbumDetailScreen.kt     # Cached photo grid with quick-apply, selection & moving
    ├── components/                  # PhonePreview, shared settings controls, StorageSection (Settings → Storage), MovePhotosDialog
    ├── share/
    │   ├── ShareActivity.kt         # Exported SEND/SEND_MULTIPLE image/* target, translucent sheet host
    │   ├── ShareSheet.kt            # "Add N photos to…" album chooser & progress (Compose)
    │   ├── ShareViewModel.kt        # Album order, staging, enqueue, Direct Share shortcut skip
    │   ├── ShareIntents.kt          # Share intent parsing (content:// images only)
    │   ├── ShareStaging.kt          # noBackupFilesDir/share_staging/<uuid>/ batches
    │   └── ShareShortcuts.kt        # Direct Share targets for the top albums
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
  - `StorageBudget.enforce()` is serialized with a `Mutex`, so imports finishing together (picker, share, folder link) never remove photos twice.
- **Process-lifetime work:** `AppContainer.applicationScope` (`SupervisorJob` + logging `CoroutineExceptionHandler`) runs work that must outlive a component, e.g. persisting the notification's *Pause* action after the service is destroyed, or the boot receiver's `goAsync()` work.

---

## 3. Storage & Sync Architecture

### 3.1 Local Phone Folder Auto-Sync (Zero Broad Permissions)
FrameShift never declares `READ_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES`. Instead, it uses Android's **Storage Access Framework (`ActivityResultContracts.OpenDocumentTree`)**:
1. Persists read access via `contentResolver.takePersistableUriPermission(treeUri, FLAG_GRANT_READ_URI_PERMISSION)`.
2. Scans root and immediate non-hidden subfolders via `DocumentsContract.buildChildDocumentsUriUsingTree`.
3. Incrementally diffs discovered `documentId`s against `PhotoEntity.remoteMediaId`:
   - Newly added images are **not copied**: each becomes a `REFERENCE` row whose `sourceUri` is the document URI (`DocumentsContract.buildDocumentUriUsingTree`), read in place through the persisted tree grant. A linked folder uses no app storage (see §3.7).
   - Images removed from the source folder are removed from Room.
4. **4-Layer Automatic Sync Triggers:**
   - **Real-time:** `ContentObserver` attached to the active folder's children URI inside `WallpaperRotationService` (debounced by 2.5s to coalesce bursts).
   - **Foreground resume:** Silent `syncAllLocalFoldersSilently()` on `Lifecycle.Event.ON_RESUME`.
   - **Periodic background:** `LocalFolderSyncWorker` scheduled every 30 minutes with `RequiresBatteryNotLow(true)`.
   - **Rotation fallback:** Throttled check inside `WallpaperRotator.rotateOnce()` (at most once every 10 minutes).

### 3.2 Google Photos Integration
- **Android Cloud Photo Picker (`PickMultipleVisualMedia`):** Zero-permission system UI that natively surfaces Google Photos albums via Android's Cloud Media Provider.
- Picked photos are copied into `filesDir/albums/album_<id>/` through `PhotoStore` when they are added (stored screen-sized, see §3.7), so rotation works offline: a picker grant can lapse and cloud photos may not be on the phone. There is no Google sign-in: the Google Photos Picker API option was removed in 2.2.0, since it needed a Google Cloud OAuth client for each signing key.

### 3.3 Background Imports (WorkManager)
User-initiated imports can take minutes (a large pick copies hundreds of photos; a folder link scans hundreds), so their long-running part runs in WorkManager instead of `viewModelScope` and survives the app being backgrounded, the ViewModel being cleared or the process being killed:

| Import | Unique work name / policy | ViewModel does first | Worker (`data/work/`) |
|---|---|---|---|
| Local folder link | `import_local_folder` / `APPEND_OR_REPLACE` | `takePersistableUriPermission` on the tree (fails fast if refused) | `LocalFolderLinkWorker` → `linkAndSyncLocalFolder()`, then records the sync time and ensures the periodic sync |
| Photo picker selection | `import_system_picker` / `APPEND_OR_REPLACE` | Persist read access to *every* URI, write the URI list to `noBackupFilesDir/pending_imports/` (input `Data` is capped at 10 KB) | `SystemPickerImportWorker` → `importFromSystemPhotoPicker()`, then releases the grants and deletes the list |

- Workers are thin: `AlbumRepository` does the work, and every worker sets the new album active if none is (as the ViewModel used to).
- Requests are expedited (`RUN_AS_NON_EXPEDITED_WORK_REQUEST` when out of quota) and promote themselves with `setForeground()` to a `dataSync` foreground service (`SystemForegroundService` is merged into the manifest with `foregroundServiceType="dataSync"`), showing a silent, low-importance progress notification on the *Photo Imports* channel.
- Progress is published with `setProgress()` (text, done/total). `FrameShiftViewModel` observes `getWorkInfosForUniqueWorkFlow()` and maps it to the `isImportingLocal` and `localImportProgressText` state, emitting the completion/failure snackbar once per work it saw running (finished work from an earlier app session is not replayed).
- Photo-picker grants belong to the receiving activity, so if any selected URI cannot be persisted (e.g. a provider without persistable grants) that selection is copied in-process as before rather than risking unreadable URIs in the worker.

### 3.3a Previous and Next
Each screen keeps its last 50 photo ids (`past_photos`) and the photos stepped back from (`upcoming_photos`) in DataStore, next to its deck. `showPrevious` moves the current photo to the front of `upcoming_photos`; `rotateOnce` (Next, the timer, WorkManager) plays those before drawing from the deck, which *Previous* never touches. Photos that are gone or unreadable are skipped.

### 3.4 On This Day
On a photo's anniversary (same month and day, earlier year), `WallpaperRotator` shows each of that day's memories once (judged by `lastShownAt`, so once across both screens), then goes on with the shuffle deck. A memory never repeats ahead of the deck, so an album with a single one does not get stuck on it. At most three memories are tried per rotation, so unreadable ones cannot block it.
- **Capture dates** are read from EXIF (`DateTimeOriginal`, then `DateTimeDigitized`, then `DateTime`), falling back to a date in the file name (`IMG_20231213_…`, `PXL_…`, `Screenshot_2023-12-13…`). `PhotoStore` reads them from the source bytes *before* a photo is transcoded (WebP keeps no EXIF) and stores them with the new row; linked-folder photos are scanned once by `AlbumRepository.ensureCaptureDates()` through the content resolver.
- They are stored in `photos.captureDate` as a `yyyyMMdd` integer, not an instant: EXIF has no reliable time zone and only the calendar day matters. `NULL` means not yet scanned, `0` means no date found.
- 29 February photos appear on 28 February in common years. Dates in the future are ignored.
- Schema version 2 adds the column through a Room `AutoMigration`; `OnThisDayTest` verifies it with `MigrationTestHelper` against the exported schemas.

### 3.5 Albums with several folders
An album's phone folders live in the `album_folders` table (`albumId`, `treeUri`, unique together; cascades when the album is deleted). An album can have any number of them and still hold picked photos.
- `AlbumRepository.movePhotos()` moves stored photos to another album under its own `Mutex`: each file is renamed into the target's `album_<id>` folder (so deleting the old album cannot take it along) and the row's `albumId` and path updated, keeping `addedAt`, the star and the capture date. A photo whose `contentHash` the target already has is merged instead (row dropped, star carried over). `REFERENCE` rows are skipped, since the folder's next sync would bring them back. Covers that left fall back to the album's first remaining photo.
- `AlbumRepository.syncLocalFolderAlbum()` scans every folder of the album and merges the documents by ID. Photos with a `remoteMediaId` that no folder lists any more are removed, but only when every folder could be read, so a folder whose access lapsed never empties the album. Picked photos (no `remoteMediaId`) are never touched.
- `unlinkFolder()` deletes the row, releases the persisted tree grant when no other album uses that folder, and re-syncs, which removes that folder's photos.
- `WallpaperRotationService` keeps one `ContentObserver` per (album, folder).
- Schema version 3 (`AppDatabase.MIGRATION_2_3`) creates the table and copies each pre-3 `albums.localTreeUri`. The old column stays but is no longer read. `AlbumFoldersTest` verifies the migration.

### 3.6 Several albums per screen
Each screen stores a list of albums: `home_album_ids` and `lock_album_ids` (comma-separated) in DataStore, exposed as `RotationSettings.homeAlbumIds` / `lockAlbumIds` and `ScreenSettings.albumIds`. `active_album_id` / `lock_album_id` still hold the first album, so settings read by an older build keep one album; when a list key is missing (pre-2.3 settings) the single album is used. `WallpaperRotator` merges the photos of every album of a screen into one deck. Changing the albums resets that screen's deck. Deleting an album removes it from each screen; a screen left with none moves to another album.

### 3.7 Photo storage
Every photo row is either `OWNED` (a file in `filesDir/albums/album_<id>/`, counted toward the storage limit) or `REFERENCE` (read in place from `sourceUri`, a linked folder's document URI; `localFilePath` is empty and `byteSize` 0). `PhotoEntity.imageModel()` / `pixelLocation` give loaders a `Uri` or a `File`; album covers (`coverFilePath`) hold either a path or a content URI, and the UI loads them through `imageModelOf()`.

**Owned photos are stored small but crisp.** `PhotoStore.storeOwned()` is the only way into app storage:
1. Streams the source to the album folder while computing its SHA-256. The hash is of the *source* bytes, so sharing the same photo again is detected as a duplicate even after the stored copy was transcoded.
2. Reads the capture date from the source (before transcoding).
3. Unless *Keep original photos* (`RotationSettings.keepOriginalPhotos`) is on, `PhotoOptimizer` sizes the upright (EXIF-oriented) photo to the smallest size that still **covers** the portrait screen when cropped to fill it: `scale = max(screenShort / w, screenLong / h)` (`PhotoSizing.coverSize`). A 4000×3000 landscape on a 1080×2400 phone becomes 3200×2400, a 3000×4000 portrait 1800×2400, a 200 MP photo about 7.7 MP. The screen is the larger of the window bounds and the panel's highest display mode, so switching the phone to a higher resolution later does not leave photos short.
4. Photos at or below that size are **never upscaled or re-encoded**; their original bytes are kept. Larger ones are decoded straight to the target size (`ImageDecoder.setTargetSize` on API 28+, `BitmapFactory` `inSampleSize` + filtered scale on 24–27, EXIF orientation baked in) and encoded as WebP quality 90 (`WEBP_LOSSY` on API 30+). If the WebP is not smaller than the original, the original is kept.
5. `byteSize`, `width` and `height` describe the stored file.

Typical 12 MP camera photos shrink about 3–6× (a 200 MP photo about 20×) with no visible loss on the wallpaper: the wallpaper itself is rendered at screen size, so pixels beyond the covering size were never shown. Compression is lossy only once, at import; storing a lossless or encrypted copy would cost space without improving what is shown (app-private storage is already sandboxed and encrypted by the OS).

**Linked folders are read in place** (§3.1). Anything that reads pixels handles both kinds: `WallpaperApplier.applyPhoto()` decodes a `REFERENCE` with `ImageDecoder.createSource(contentResolver, uri)`; `WallpaperRotator` keeps references in the deck and, when one cannot be read at apply time (deleted, access revoked), raises `PhotoUnreadableException` and moves on to the next photo (up to 5 per rotation).

**One-time migration.** `FrameShiftApplication.onCreate()` enqueues `StorageOptimizationWorker` (unique work `storage_optimization`, `KEEP`, battery not low, not expedited) while `storageOptimized` is false. It runs `StorageMigration` over every `OWNED` row: fills in a missing content hash, capture date, size and dimensions; converts copies of linked-folder photos (album has folders, row has `remoteMediaId`) to `REFERENCE` using the first folder that can actually read the document, deleting the copy; and transcodes oversized files in place (new `.webp` written, row updated with `updatePhotoStorage`, then the old file deleted) unless *Keep original photos* is on. Already-optimized `.webp` files are never re-encoded. Album covers pointing at moved files follow them. Each photo's step is saved as it goes, so a stopped run resumes and a second run changes nothing; when complete it sets `storageOptimized` and logs the bytes freed. `PhotoStorageTest` covers storing, references, rotation skipping and the migration.

### 3.8 Share to FrameShift
Photos can be added from any app (Gallery, Google Photos, Camera, Files) with Android's share sheet, so there is no need to copy them into a phone folder first.

- **Share target.** `ui/share/ShareActivity` is exported with `ACTION_SEND` / `ACTION_SEND_MULTIPLE` filters for `image/*`. It uses a translucent theme (`Theme.FrameShift.Share`) so its Compose `ModalBottomSheet` opens over the sharing app, an empty `taskAffinity` and `excludeFromRecents` so it never joins the app's task or Recents, and the standard launch mode (each share is its own short-lived sheet). `ManifestPolicyTest` checks that it and `MainActivity` are the only exported app activities and that the share filter matches images only. No storage permission is involved: the sharing app grants read access to the URIs it shares.
- **Parsing.** `parseShareIntent()` reads `EXTRA_STREAM` (falling back to `ClipData`), keeps only `content://` URIs whose type (from `ContentResolver.getType`, else the intent type) is `image/*`, and drops repeats. Videos in a mixed share are ignored; `file://` URIs are refused so another app cannot make FrameShift copy one of its own private files.
- **Chooser.** "Add N photos to…" with a thumbnail strip, then *New album* (inline name field, default "Shared <date>"), then every album: those in `recentShareAlbumIds` first (most recent first), the rest newest first (`orderAlbumsForShare()`), each with cover, name and photo count.
- **Staging, then a worker.** Share grants last only while the receiving activity lives, so once an album is chosen the sheet shows a progress state while `ShareStaging` copies the raw bytes of every URI (on `Dispatchers.IO`) to `noBackupFilesDir/share_staging/<uuid>/` (`0000.img`, … plus `manifest.tsv` with each photo's `OpenableColumns.DISPLAY_NAME`). It then enqueues `ShareImportWorker` (unique work `import_share`, `APPEND_OR_REPLACE`, expedited), shows a toast ("Adding 3 photos to Beach") and finishes. Dismissing the sheet is blocked while copying.
- **Import.** `ShareImportWorker` (an `ImportWorker`, so it has the usual import notification) creates the album if it is new or was deleted meanwhile (`CLOUD_PHOTO_PICKER`; a new album's id is written into the batch so a retried run does not create it twice), stores each staged file with `PhotoStore.storeOwned()`, counts duplicates (bytes the album already has, or the same photo twice in one share), inserts the stored rows with `AlbumRepository.addStoredPhotos()` (also updates cover and sync time), sets the album active if none is, records it with `SettingsRepository.recordShareAlbum()`, runs `StorageBudget.enforce()` and deletes the batch. Batches older than a day (an import that never ran) are deleted when the worker starts. Output: album id, imported, total and `duplicate_count`.
- **Direct Share.** `ShareShortcuts` (started from `FrameShiftApplication` in `applicationScope`) watches the album list and `recentShareAlbumIds` (debounced 1 s, only republishing when the selection changes) and publishes up to 4 albums — recent share albums first, then the most recently changed (`selectShortcutAlbums()`) — as long-lived sharing shortcuts (`album_<id>`, category `…category.SHARE_TO_ALBUM`, matching `<share-target>` in `res/xml/shortcuts.xml`, declared on `MainActivity`). Icons are a square crop of the album cover downscaled to an adaptive-icon bitmap (108 dp), else the app icon. Shortcuts of deleted albums are removed from the long-lived cache; on Android 13+ they are hidden from the launcher. Choosing an album reports shortcut usage for ranking. When the share arrives through a target (`EXTRA_SHORTCUT_ID`) and the album still exists, the chooser is skipped: the sheet goes straight to the progress state, then the toast. Direct Share targets need Android 10+; older versions show the plain FrameShift entry.

### 3.9 Storage limit and stars
`StorageBudget` (`data/storage`) keeps the photos FrameShift owns a copy of under the user's limit. It runs after every import (picker, share, linked-folder link via `LocalFolderLinkWorker`) and whenever the limit changes in Settings.
- **What counts:** only `PhotoStorage.OWNED` rows, by their `byteSize`. `REFERENCE` photos are read in place from a linked folder, use no app storage and are never removed. Sizes use SI units (1 MB = 1,000,000 bytes), as Android shows storage.
- **Custom limit** (`storageLimitMb` > 0, chosen from 200 MB to 5 GB): owned, unstarred photos are removed oldest *added* first (`AlbumDao.getEvictionCandidates`) until the owned bytes fit.
- **Auto** (`STORAGE_LIMIT_AUTO`, the default): no fixed limit. Only when the phone's free space (`StatFs` on `filesDir`) is below max(1 GB, 5% of total) are the oldest photos removed until it is back above that. If the volume size cannot be read, nothing is removed.
- **Never removed:** starred photos (`photos.isFavorite`) and the photos on the home and lock screen right now (`currentHomePhotoId` / `currentLockPhotoId`). If starred photos alone exceed a custom limit, nothing is removed and `EvictionReport.overLimitByFavorites` is set; Settings shows a warning.
- **Removing** a photo deletes its row, then `PhotoStore.deleteOwnedFile()` (kept while another row still uses the file), and moves an album cover that pointed at a deleted file to the album's first remaining photo. `PhotoDraw` already drops ids missing from a persisted shuffle deck, so removed photos are simply skipped.
- `enforce()` is serialized with a `Mutex`. `preview(limitMb)` runs the same plan without removing anything; Settings uses it to confirm a lower limit ("This removes your 84 oldest photos. Starred photos stay.").
- After a removal that the user did not just confirm, `StorageNotifications` posts one silent notification on the Photo Imports channel ("Made room: removed 12 oldest photos"), only when notifications are allowed.
- **Stars:** a star on every photo tile and in the photo dialog (`AlbumDetailScreen`), on each Home screen card for the photo shown there, and a *Keep* action on the rotation notification (stars the current home photo, or the lock photo when the home screen is not changed). `AlbumRepository.setFavorite()` writes `photos.isFavorite`.
- **Settings → Storage** shows usage ("412 MB of 500 MB", or "412 MB used" in Auto), photo and starred counts, Auto/Custom with a stepped slider and an "≈ N photos" estimate (average owned photo size, 1.2 MB before any photo is stored), and *Keep original photos* (`keepOriginalPhotos`, applies to photos added from then on). State comes from `FrameShiftViewModel.storageState`.
- `StorageBudgetTest` covers eviction order, protected photos, reference rows, the starred-over-limit case, Auto with a fake free-space provider, `preview()` = `enforce()`, shared files and covers; `StorageSettingsUiTest` covers the section and its confirmation dialog.

---

## 4. Wallpaper Composition & Target Isolation Pipeline

`WallpaperApplier` processes every wallpaper on `Dispatchers.IO`:

1. **Memory-Safe Decoding:** `PhotoDecoder` opens an owned `File` or a linked folder's content `Uri` and decodes it upright with `ImageDecoder` (API 28+), falling back to `BitmapFactory` (`inSampleSize`, filtered scale, EXIF orientation applied by hand) on API 24–27. The target size always **covers** the screen (`PhotoSizing.decodeSize`: `scale = max(reqW / srcW, reqH / srcH)`, never above 1), so a landscape photo cropped to fill a portrait screen is never upscaled; only very long panoramas are capped at 16 MP to bound memory.
2. **Smart Fit Classifier:**
   - `FitGeometry` computes the share of the photo a full-screen crop would keep (`keep = min(srcRatio, targetRatio) / max(...)`).
   - `DetailMap` measures where a photo's detail is on a 64-cell grid: local edges plus distance from the average colour, with faces weighing 1.5 times everything else. It gives the share of detail a crop keeps and the best place for a crop.
   - `SMART_FIT` fills the screen when `keep ≥ 0.88`. Otherwise the crop must keep at least 85% of the detail, and either there are no faces and `keep ≥ 0.5`, or `keep ≥ 0.4` and the crop contains every prominent face with room around it. Everything else is shown whole.
   - Photos shown whole (Smart Fit, *Fit Entire Photo*) are zoomed by the per-screen **fill amount** slider (`0` = whole photo, `1` = fills the screen, geometric so each step looks even). The zoom stops early rather than lose more than `fill^2.4` of the detail (about 6% at the default 0.3). The photo fades into the backdrop over ~7% of the screen on each banded edge. The backdrop mirrors the fifth of the photo next to each edge outward, at 48 px wide, 2-pass box-blurred, slightly saturated and lightly toned to the system theme (or a plain theme color for *Theme Canvas*).
   - Photos that fill the screen use a **face-aware crop** (`FaceAwareCrop`):
     - Faces are found on-device with ML Kit through Google Play services (`MlKitFaceLocator`), on a copy downscaled to 720 px, only when they can change the result (`FitGeometry.needsFaces`). The model is delivered by Play services (`com.google.mlkit.vision.DEPENDENCIES` = `face`), so the APK stays small and nothing leaves the phone.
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
| One-time storage optimization | `StorageOptimizationWorker` | Runs once after updating from 2.3 or earlier; `RequiresBatteryNotLow`, not expedited, resumable. |
| Share imports | `ShareImportWorker` | Expedited foreground (`dataSync`) work, only while a shared batch is being added. |
| Reboot / app update | `RotationRestoreReceiver` | `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` re-arm an active rotation (WorkManager re-arms itself; the timer service would otherwise stay stopped). `onAppResumed()` also idempotently restarts the service if the system killed it. |

---

## 6. Backup Policy

Auto Backup and device-to-device transfer are disabled (`allowBackup="false"` plus exclude-all `data_extraction_rules.xml`). The Room database stores absolute cache paths and Storage Access Framework grants that are meaningless after a restore, and the photo cache would routinely exceed the 25 MB Auto Backup quota, which causes the entire backup to be skipped.

Because nothing is backed up, the manifest sets `android:hasFragileUserData="true"`. On Android 10+ the system uninstall dialog then offers *Keep app data*; if the user ticks it, the database, settings and owned photos survive and a reinstall of the same package signed with the same key continues where it left off. Updates installed over the app always keep its data.
