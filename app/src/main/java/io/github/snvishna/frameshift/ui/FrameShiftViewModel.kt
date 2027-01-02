package io.github.snvishna.frameshift.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import io.github.snvishna.frameshift.AppContainer
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.repository.MovePhotosResult
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.work.ImportWork
import io.github.snvishna.frameshift.data.storage.EvictionReport
import io.github.snvishna.frameshift.data.storage.StorageBudget
import io.github.snvishna.frameshift.ui.components.StorageUiState
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.data.work.ImportWorkScheduler
import io.github.snvishna.frameshift.wallpaper.RotationOutcome
import io.github.snvishna.frameshift.wallpaper.RotationScheduler
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed class UiEvent {
    data class ShowSnackbar(val message: UiText) : UiEvent()
}

data class FrameShiftUiState(
    val settings: RotationSettings = RotationSettings(),
    val albums: List<AlbumWithCount> = emptyList(),
    val activeAlbum: AlbumWithCount? = null,
    val currentHomePhoto: PhotoEntity? = null,
    val currentLockPhoto: PhotoEntity? = null,
    val isImportingLocal: Boolean = false,
    val localImportProgressText: UiText? = null,
    val syncingAlbumId: Long? = null,
    val isRotatingNow: Boolean = false,
    /** False until settings and albums have been read once; the first screen waits for this. */
    val isLoaded: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class FrameShiftViewModel(
    private val albumRepository: AlbumRepository,
    private val settingsRepository: SettingsRepository,
    private val wallpaperRotator: WallpaperRotator,
    private val rotationScheduler: RotationScheduler,
    private val importWorkScheduler: ImportWorkScheduler,
    /** Keeps owned photos under the storage limit; null in previews and tests that do not need it. */
    private val storageBudget: StorageBudget? = null
) : ViewModel() {

    /** Progress text of an in-process (non-WorkManager) local import, or null when idle. */
    private val _inlineImportText = MutableStateFlow<UiText?>(null)

    /** Progress text of the active background system-picker import, or null when idle. */
    private val _systemPickerWorkText = MutableStateFlow<UiText?>(null)

    /** Progress text of the active background folder link, or null when idle. */
    private val _folderWorkText = MutableStateFlow<UiText?>(null)

    private val localImportTextFlow: Flow<UiText?> = combine(
        _inlineImportText,
        _systemPickerWorkText,
        _folderWorkText
    ) { inline, picker, folder -> inline ?: picker ?: folder }

    private val _syncingAlbumId = MutableStateFlow<Long?>(null)
    private val _isRotatingNow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    /**
     * Import work observed in a non-finished state by this ViewModel (or enqueued by it). Completion
     * snackbars are only shown for these, so finished work from an earlier session is not replayed.
     */
    private val seenActiveWorkIds = mutableSetOf<UUID>()
    private val handledFinishedWorkIds = mutableSetOf<UUID>()

    private val currentHomePhotoFlow: Flow<PhotoEntity?> = settingsRepository.settingsFlow
        .flatMapLatest { settings ->
            val id = settings.currentHomePhotoId
            if (id != null) albumRepository.observePhoto(id) else flowOf(null)
        }

    private val currentLockPhotoFlow: Flow<PhotoEntity?> = settingsRepository.settingsFlow
        .flatMapLatest { settings ->
            val id = settings.currentLockPhotoId
            if (id != null) albumRepository.observePhoto(id) else flowOf(null)
        }

    private data class BusyState(
        val isImportingLocal: Boolean,
        val localImportText: UiText?,
        val syncingAlbumId: Long?,
        val isRotatingNow: Boolean
    )

    private val busyStateFlow: Flow<BusyState> = combine(
        localImportTextFlow,
        _syncingAlbumId,
        _isRotatingNow
    ) { importText, syncingId, rotating ->
        BusyState(importText != null, importText, syncingId, rotating)
    }

    val uiState: StateFlow<FrameShiftUiState> = combine(
        settingsRepository.settingsFlow,
        albumRepository.observeAlbumsWithCount(),
        currentHomePhotoFlow,
        currentLockPhotoFlow,
        busyStateFlow
    ) { settings, albums, homePhoto, lockPhoto, busy ->
        val activeAlbum = albums.firstOrNull { it.id == settings.activeAlbumId }
        FrameShiftUiState(
            settings = settings,
            albums = albums,
            activeAlbum = activeAlbum,
            currentHomePhoto = homePhoto,
            currentLockPhoto = lockPhoto,
            isImportingLocal = busy.isImportingLocal,
            localImportProgressText = busy.localImportText,
            syncingAlbumId = busy.syncingAlbumId,
            isRotatingNow = busy.isRotatingNow,
            isLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FrameShiftUiState()
    )

    init {
        observeImportWork(
            ImportWork.SYSTEM_PICKER,
            onActive = { info ->
                _systemPickerWorkText.value = info?.let { it.progressText() ?: UiText.Resource(R.string.progress_importing_photos) }
            },
            onFinished = { info ->
                val message = if (info.state == WorkInfo.State.SUCCEEDED) {
                    val count = info.outputData.getInt(ImportWork.KEY_IMPORTED_COUNT, 0)
                    UiText.Plural(R.plurals.snackbar_photos_added, count, count)
                } else {
                    info.outputData.getString(ImportWork.KEY_ERROR)?.let { UiText.Dynamic(it) }
                        ?: UiText.Resource(R.string.error_import_failed)
                }
                if (info.state != WorkInfo.State.CANCELLED) _events.tryEmit(UiEvent.ShowSnackbar(message))
                if (info.state == WorkInfo.State.SUCCEEDED) startFirstRotationIfNeeded()
            }
        )
        observeImportWork(
            ImportWork.LOCAL_FOLDER,
            onActive = { info ->
                _folderWorkText.value = info?.let { it.progressText() ?: UiText.Resource(R.string.progress_scanning_folder) }
            },
            onFinished = { info ->
                val message = when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        val total = info.outputData.getInt(ImportWork.KEY_TOTAL_COUNT, 0)
                        if (total > 0) {
                            UiText.Plural(R.plurals.snackbar_folder_linked_count, total, total)
                        } else {
                            UiText.Resource(R.string.snackbar_folder_linked_empty)
                        }
                    }
                    else -> info.outputData.getString(ImportWork.KEY_ERROR)?.let { UiText.Dynamic(it) }
                        ?: UiText.Resource(R.string.snackbar_folder_link_failed)
                }
                if (info.state != WorkInfo.State.CANCELLED) _events.tryEmit(UiEvent.ShowSnackbar(message))
                if (info.state == WorkInfo.State.SUCCEEDED) startFirstRotationIfNeeded()
            }
        )
    }

    /**
     * Mirrors a unique import work chain into UI state. [onFinished] runs once per finished work
     * that this ViewModel saw active; [onActive] then receives the running (or queued) work, or
     * null when nothing is in flight.
     */
    private fun observeImportWork(
        uniqueWorkName: String,
        onActive: (WorkInfo?) -> Unit,
        onFinished: (WorkInfo) -> Unit
    ) {
        viewModelScope.launch {
            importWorkScheduler.observe(uniqueWorkName).collect { infos ->
                infos.filterNot { it.state.isFinished }.forEach { seenActiveWorkIds += it.id }
                infos.filter { it.state.isFinished && it.id in seenActiveWorkIds && handledFinishedWorkIds.add(it.id) }
                    .forEach(onFinished)
                val active = infos.filter { !it.state.isFinished }
                onActive(active.firstOrNull { it.state == WorkInfo.State.RUNNING } ?: active.firstOrNull())
            }
        }
    }

    // Workers localize their own progress text (they have a Context), so it is shown verbatim.
    private fun WorkInfo.progressText(): UiText? =
        progress.getString(ImportWork.KEY_PROGRESS_TEXT)?.takeIf { it.isNotBlank() }?.let { UiText.Dynamic(it) }

    fun observePhotosForAlbum(albumId: Long): Flow<List<PhotoEntity>> =
        albumRepository.observePhotosInAlbum(albumId)

    fun observeFoldersForAlbum(albumId: Long): Flow<List<AlbumFolderEntity>> =
        albumRepository.observeFolders(albumId)

    /** Stops [treeUri] feeding [albumId]; its photos leave the album, everything else stays. */
    fun unlinkFolder(albumId: Long, treeUri: String) {
        viewModelScope.launch {
            _syncingAlbumId.value = albumId
            try {
                albumRepository.unlinkFolder(albumId, treeUri)
            } finally {
                _syncingAlbumId.value = null
            }
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_folder_unlinked)))
        }
    }

    // --- Silent Auto-Sync on App Resume ---

    /** Called on every app resume: restarts the timer service if the system stopped it. */
    fun onAppResumed() {
        viewModelScope.launch { rotationScheduler.ensureForegroundTimerRunning() }
        syncAllLocalFoldersSilently()
    }

    fun syncAllLocalFoldersSilently() {
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            if (!settings.autoSyncLocalFolders) return@launch
            val added = runCatching { albumRepository.syncAllLocalFolders() }.getOrDefault(0)
            settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
            if (added > 0) {
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Plural(R.plurals.snackbar_auto_synced_local, added, added)))
            }
        }
    }

    // --- Android Cloud Photo Picker (Google Photos & Device) ---

    fun importFromSystemPicker(
        uris: List<Uri>,
        targetAlbumId: Long? = null,
        newAlbumName: String = "Google Photos Selection"
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            // Copy in a worker, which keeps running (with a progress notification) when the user
            // leaves the app. In-process is only the fallback if the work cannot be enqueued.
            val workId = withContext(Dispatchers.IO) {
                albumRepository.keepReadAccess(uris)
                runCatching {
                    importWorkScheduler.enqueueSystemPickerImport(uris, targetAlbumId, newAlbumName)
                }.getOrElse {
                    null
                }
            }
            if (workId != null) {
                seenActiveWorkIds += workId
                _systemPickerWorkText.value = UiText.Resource(R.string.progress_importing, 0, uris.size)
            } else {
                importFromSystemPickerInProcess(uris, targetAlbumId, newAlbumName)
                withContext(Dispatchers.IO) { albumRepository.releaseReadAccess(uris) }
            }
        }
    }

    private suspend fun importFromSystemPickerInProcess(
        uris: List<Uri>,
        targetAlbumId: Long?,
        newAlbumName: String
    ) {
        _inlineImportText.value = UiText.Resource(R.string.progress_importing, 0, uris.size)
        try {
            val (albumId, count) = albumRepository.importFromSystemPhotoPicker(
                targetAlbumId = targetAlbumId,
                newAlbumName = newAlbumName,
                uris = uris,
                onProgress = { done, total ->
                    _inlineImportText.value = UiText.Plural(R.plurals.progress_caching_photos, total, done, total)
                }
            )
            settingsRepository.setAlbumWhereMissing(albumId)
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Plural(R.plurals.snackbar_photos_added, count, count)))
            startFirstRotationIfNeeded()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_import_failed, e.localizedMessage.orEmpty())))
        } finally {
            _inlineImportText.value = null
        }
    }

    // --- Local Phone Folder Auto-Sync (Storage Access Framework) ---

    fun linkLocalPhoneFolder(
        treeUri: Uri,
        customAlbumName: String?,
        existingAlbumId: Long? = null
    ) {
        viewModelScope.launch {
            // Persist the tree grant up front: the link and initial sync run in WorkManager, which
            // may outlive the activity that received the temporary grant.
            val persisted = withContext(Dispatchers.IO) {
                albumRepository.takePersistableReadAccess(listOf(treeUri))
            }
            if (!persisted) {
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.error_folder_access_not_kept)))
                return@launch
            }
            val workId = importWorkScheduler.enqueueLocalFolderLink(treeUri, customAlbumName, existingAlbumId)
            seenActiveWorkIds += workId
            _folderWorkText.value = UiText.Resource(R.string.progress_scanning_folder)
        }
    }

    fun syncLocalFolderAlbum(albumId: Long) {
        viewModelScope.launch {
            _syncingAlbumId.value = albumId
            val result = albumRepository.syncLocalFolderAlbum(albumId)
            settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
            _syncingAlbumId.value = null
            result.onSuccess { sync ->
                val summary = UiText.Plural(
                    R.plurals.snackbar_local_sync_summary,
                    sync.totalCount,
                    sync.totalCount,
                    if (sync.addedCount > 0) UiText.Plural(R.plurals.snackbar_local_sync_added, sync.addedCount, sync.addedCount) else "",
                    if (sync.removedCount > 0) UiText.Plural(R.plurals.snackbar_local_sync_removed, sync.removedCount, sync.removedCount) else ""
                )
                _events.tryEmit(UiEvent.ShowSnackbar(summary))
            }.onFailure { err ->
                _events.tryEmit(UiEvent.ShowSnackbar(
                    err.localizedMessage?.let { UiText.Dynamic(it) }
                        ?: UiText.Resource(R.string.snackbar_sync_failed)
                ))
            }
        }
    }

    // --- Album Management ---

    fun setActiveAlbum(albumId: Long) {
        viewModelScope.launch {
            settingsRepository.setActiveAlbum(albumId)
            rotationScheduler.rescheduleIfActive()
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_active_album_updated)))
        }
    }

    /** Chooses the album [screen] rotates through. */
    fun setScreenAlbum(screen: Screen, albumId: Long) {
        viewModelScope.launch {
            settingsRepository.setScreenAlbum(screen, albumId)
            rotationScheduler.rescheduleIfActive()
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_active_album_updated)))
        }
    }

    /**
     * Adds [albumId] to the albums [screen] mixes together, or takes it out. The last album
     * stays: a screen FrameShift changes always has at least one.
     */
    fun toggleScreenAlbum(screen: Screen, albumId: Long) {
        viewModelScope.launch {
            val current = settingsRepository.getCurrentSettings().screen(screen).albumIds
            val updated = toggledAlbums(current, albumId) ?: return@launch
            settingsRepository.setScreenAlbums(screen, updated)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setScreenInterval(screen: Screen, value: Int, unit: IntervalUnit) {
        viewModelScope.launch {
            settingsRepository.setScreenInterval(screen, value, unit)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setScreenScaleMode(screen: Screen, mode: WallpaperScaleMode) {
        viewModelScope.launch { settingsRepository.setScreenScaleMode(screen, mode) }
    }

    fun setScreenFillAmount(screen: Screen, amount: Float) {
        viewModelScope.launch { settingsRepository.setScreenFillAmount(screen, amount) }
    }

    fun setScreenDimAmount(screen: Screen, amount: Float) {
        viewModelScope.launch { settingsRepository.setScreenDimAmount(screen, amount) }
    }

    fun setHomeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHomeEnabled(enabled)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setLockMode(mode: LockMode) {
        viewModelScope.launch {
            settingsRepository.setLockMode(mode)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun renameAlbum(albumId: Long, newName: String) {
        viewModelScope.launch {
            albumRepository.renameAlbum(albumId, newName)
        }
    }

    fun deleteAlbum(albumId: Long) {
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            albumRepository.deleteAlbum(albumId)
            val nextAlbum = uiState.value.albums.firstOrNull { it.id != albumId }
            var changed = false
            for (screen in Screen.entries) {
                val ids = settings.screen(screen).albumIds
                if (albumId !in ids) continue
                // A screen keeps its other albums; one left with none moves to another album.
                val remaining = (ids - albumId).ifEmpty { listOfNotNull(nextAlbum?.id) }
                settingsRepository.setScreenAlbums(screen, remaining)
                changed = true
            }
            if (changed) rotationScheduler.rescheduleIfActive()
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_album_removed)))
        }
    }

    /** Finds out when the album's photos were taken, for the photo dialog (each photo is read once). */
    fun loadCaptureDates(albumId: Long) {
        viewModelScope.launch { runCatching { albumRepository.ensureCaptureDates(albumId) } }
    }

    fun removePhoto(photo: PhotoEntity) {
        viewModelScope.launch {
            albumRepository.removePhoto(photo)
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_photo_removed)))
        }
    }

    /** Moves [photoIds] into [targetAlbumId] and says what happened. */
    fun movePhotos(photoIds: Collection<Long>, targetAlbumId: Long) {
        viewModelScope.launch {
            val albumName = uiState.value.albums.firstOrNull { it.id == targetAlbumId }?.name.orEmpty()
            val result = albumRepository.movePhotos(photoIds, targetAlbumId)
            _events.tryEmit(UiEvent.ShowSnackbar(moveSummary(result, albumName)))
        }
    }

    /** Creates an album called [name] (or the default name) and moves [photoIds] into it. */
    fun movePhotosToNewAlbum(photoIds: Collection<Long>, name: String) {
        viewModelScope.launch {
            val albumId = albumRepository.createAlbum(name, AlbumSourceType.CLOUD_PHOTO_PICKER)
            val albumName = albumRepository.getAlbumById(albumId)?.name.orEmpty()
            val result = albumRepository.movePhotos(photoIds, albumId)
            _events.tryEmit(UiEvent.ShowSnackbar(moveSummary(result, albumName)))
        }
    }

    /** A photo from a linked folder was long-pressed: say why it cannot be moved. */
    fun explainFolderPhotosStay() {
        _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_folder_photos_stay)))
    }

    private fun moveSummary(result: MovePhotosResult, albumName: String): UiText {
        val count = result.movedCount + result.mergedCount
        return when {
            count > 0 -> UiText.Plural(R.plurals.snackbar_photos_moved, count, count, albumName)
            result.folderPhotoCount > 0 -> UiText.Resource(R.string.snackbar_folder_photos_stay)
            else -> UiText.Resource(R.string.snackbar_move_failed)
        }
    }

    // --- Wallpaper Rotation Controls ---

    /**
     * First run: as soon as the first album has photos, start changing the wallpaper without
     * asking for another tap. Never overrides a choice: once rotation has run (or been paused),
     * adding albums leaves it alone.
     */
    private fun startFirstRotationIfNeeded() {
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            val albumId = settings.activeAlbumId ?: return@launch
            val photoCount = albumRepository.getPhotosInAlbum(albumId).size
            if (!shouldAutoStartFirstRotation(settings, photoCount)) return@launch
            _isRotatingNow.value = true
            val outcome = try {
                rotationScheduler.startOrUpdateRotation(applyImmediately = true)
            } finally {
                _isRotatingNow.value = false
            }
            if (outcome == null || outcome.success) {
                _events.tryEmit(
                    UiEvent.ShowSnackbar(
                        UiText.Resource(
                            R.string.snackbar_first_rotation_started,
                            intervalText(settings.intervalValue, settings.intervalUnit)
                        )
                    )
                )
            } else {
                _events.tryEmit(UiEvent.ShowSnackbar(outcome.message))
            }
        }
    }

    /** At least one scheduled screen has an album with photos in it. */
    private fun hasPhotosToShow(): Boolean {
        val state = uiState.value
        return state.settings.scheduledScreens.any { screen ->
            val albumIds = state.settings.screen(screen).albumIds
            state.albums.any { it.id in albumIds && it.photoCount > 0 }
        }
    }

    fun toggleRotation() {
        viewModelScope.launch {
            val current = uiState.value.settings
            if (current.isRotationEnabled) {
                rotationScheduler.stopRotation()
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_rotation_paused)))
            } else {
                if (!hasPhotosToShow()) {
                    _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_need_album_with_photos)))
                    return@launch
                }
                _isRotatingNow.value = true
                val outcome = rotationScheduler.startOrUpdateRotation(applyImmediately = true)
                _isRotatingNow.value = false
                if (outcome != null && !outcome.success) {
                    _events.tryEmit(UiEvent.ShowSnackbar(outcome.message))
                } else {
                    _events.tryEmit(
                        UiEvent.ShowSnackbar(
                            UiText.Resource(
                                R.string.snackbar_shuffling_every,
                                intervalText(current.intervalValue, current.intervalUnit)
                            )
                        )
                    )
                }
            }
        }
    }

    fun shuffleNow() {
        viewModelScope.launch {
            if (!hasPhotosToShow()) {
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_add_photos_to_shuffle)))
                return@launch
            }
            _isRotatingNow.value = true
            val outcome = wallpaperRotator.rotateOnce(scheduleNext = uiState.value.settings.isRotationEnabled)
            _isRotatingNow.value = false
            _events.tryEmit(UiEvent.ShowSnackbar(outcome.message))
        }
    }

    /**
     * Shows the next photo on [screen] now. A lock screen that follows the home screen changes
     * with it, so asking for it changes the home screen.
     */
    fun changeNow(screen: Screen) = step(screen) { target, scheduleNext ->
        wallpaperRotator.rotateOnce(scheduleNext = scheduleNext, screens = setOf(target))
    }

    /** Goes back to the photo [screen] showed before, like *Previous* in a music player. */
    fun showPrevious(screen: Screen) = step(screen) { target, scheduleNext ->
        wallpaperRotator.showPrevious(target, scheduleNext = scheduleNext)
    }

    private fun step(screen: Screen, change: suspend (target: Screen, scheduleNext: Boolean) -> RotationOutcome) {
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            val target = if (screen == Screen.LOCK && settings.lockFollowsHome) Screen.HOME else screen
            _isRotatingNow.value = true
            val outcome = try {
                change(target, settings.isRotationEnabled)
            } finally {
                _isRotatingNow.value = false
            }
            _events.tryEmit(UiEvent.ShowSnackbar(outcome.message))
        }
    }

    /** Puts [photo] on exactly the [screens] the user chose. */
    fun applyPhotoNow(photo: PhotoEntity, screens: Set<Screen>) {
        viewModelScope.launch {
            _isRotatingNow.value = true
            val outcome = wallpaperRotator.applySpecificPhoto(photo, screens)
            _isRotatingNow.value = false
            _events.tryEmit(UiEvent.ShowSnackbar(outcome.message))
        }
    }

    // --- Timer, Framing, Theming & Battery Settings ---

    fun updateInterval(value: Int, unit: IntervalUnit) {
        viewModelScope.launch {
            settingsRepository.setInterval(value, unit)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun updateWallpaperTarget(target: WallpaperTarget) {
        viewModelScope.launch {
            settingsRepository.setWallpaperTarget(target)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun updateScaleMode(mode: WallpaperScaleMode) {
        viewModelScope.launch {
            settingsRepository.setScaleMode(mode)
        }
    }

    fun updateSystemThemeMode(mode: SystemThemeMode) {
        viewModelScope.launch {
            settingsRepository.setSystemThemeMode(mode)
        }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShuffleEnabled(enabled)
        }
    }

    fun setDimAmount(amount: Float) {
        viewModelScope.launch {
            settingsRepository.setDimAmount(amount)
        }
    }

    fun setPauseWhenScreenOff(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPauseWhenScreenOff(enabled)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setRespectBatterySaver(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setRespectBatterySaver(enabled)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setAutoSyncLocalFolders(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoSyncLocalFolders(enabled)
            if (enabled) {
                rotationScheduler.ensurePeriodicLocalFolderSync()
            } else {
                rotationScheduler.cancelPeriodicLocalFolderSync()
            }
        }
    }

    fun setOnThisDayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setOnThisDayEnabled(enabled)
        }
    }

    /** Ends the setup wizard and makes sure the wallpaper is changing if there are photos. */
    fun finishOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingDone(true)
            if (!uiState.value.settings.isRotationEnabled && hasPhotosToShow()) toggleRotation()
        }
    }

    /** The user answered the review request, either way. */
    fun markReviewAsked() {
        viewModelScope.launch { settingsRepository.setReviewAsked() }
    }

    fun dismissKeepRunningTip() {
        viewModelScope.launch {
            settingsRepository.setKeepRunningTipDismissed(true)
        }
    }

    // --- Storage limit and stars ---

    /** What the Storage section of Settings shows. */
    val storageState: StateFlow<StorageUiState> = combine(
        albumRepository.observeOwnedBytes(),
        albumRepository.observeOwnedCount(),
        albumRepository.observeFavoriteCount(),
        albumRepository.observeFavoriteBytes(),
        settingsRepository.settingsFlow
    ) { ownedBytes, ownedCount, favoriteCount, favoriteBytes, settings ->
        StorageUiState(
            ownedBytes = ownedBytes,
            ownedCount = ownedCount,
            favoriteCount = favoriteCount,
            favoriteBytes = favoriteBytes,
            limitMb = settings.storageLimitMb,
            keepOriginalPhotos = settings.keepOriginalPhotos
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StorageUiState()
    )

    /** Stars or unstars a photo; starred photos are never removed to make room. */
    fun setFavorite(photoId: Long, favorite: Boolean) {
        viewModelScope.launch { albumRepository.setFavorite(photoId, favorite) }
    }

    /** Store photos added from now on exactly as received (true) or optimized for the screen. */
    fun setKeepOriginalPhotos(keep: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepOriginalPhotos(keep) }
    }

    /** What [limitMb] would remove right now, without removing anything. */
    suspend fun previewStorageLimit(limitMb: Int): EvictionReport =
        storageBudget?.preview(limitMb) ?: EvictionReport()

    /**
     * Sets the storage limit ([io.github.snvishna.frameshift.data.preferences.STORAGE_LIMIT_AUTO]
     * for Auto) and applies it right away. The Settings screen confirms first when this removes photos.
     */
    fun setStorageLimit(limitMb: Int) {
        viewModelScope.launch {
            settingsRepository.setStorageLimitMb(limitMb)
            val report = storageBudget?.enforce(notify = false) ?: return@launch
            if (report.removedCount > 0) {
                _events.tryEmit(
                    UiEvent.ShowSnackbar(UiText.Plural(R.plurals.storage_made_room, report.removedCount, report.removedCount))
                )
            }
        }
    }

    companion object {
        /** [current] with [albumId] added or removed, or null when that would leave no album. */
        internal fun toggledAlbums(current: List<Long>, albumId: Long): List<Long>? = when {
            albumId !in current -> current + albumId
            current.size > 1 -> current - albumId
            else -> null
        }

        /** See [startFirstRotationIfNeeded]: only before the wallpaper has ever been changed. */
        internal fun shouldAutoStartFirstRotation(settings: RotationSettings, activeAlbumPhotoCount: Int): Boolean =
            !settings.isRotationEnabled &&
                settings.totalSwitchesCount == 0 &&
                settings.activeAlbumId != null &&
                activeAlbumPhotoCount > 0

        fun factory(container: AppContainer): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return FrameShiftViewModel(
                        albumRepository = container.albumRepository,
                        settingsRepository = container.settingsRepository,
                        wallpaperRotator = container.wallpaperRotator,
                        rotationScheduler = container.rotationScheduler,
                        importWorkScheduler = container.importWorkScheduler,
                        storageBudget = container.storageBudget
                    ) as T
                }
            }
        }
    }
}
