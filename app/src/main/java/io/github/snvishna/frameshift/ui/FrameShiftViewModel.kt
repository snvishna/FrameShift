package io.github.snvishna.frameshift.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import io.github.snvishna.frameshift.AppContainer
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.GoogleAuthOutcome
import io.github.snvishna.frameshift.data.photos.GooglePhotosAuthManager
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.repository.PickerSessionProgress
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.work.ImportWork
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.data.work.ImportWorkScheduler
import io.github.snvishna.frameshift.wallpaper.RotationScheduler
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
    data class LaunchGoogleConsent(val intentSenderRequest: IntentSenderRequest) : UiEvent()
    data class OpenPickerUri(val pickerUri: String) : UiEvent()
    data class ShowSnackbar(val message: UiText) : UiEvent()
}

data class FrameShiftUiState(
    val settings: RotationSettings = RotationSettings(),
    val albums: List<AlbumWithCount> = emptyList(),
    val activeAlbum: AlbumWithCount? = null,
    val currentHomePhoto: PhotoEntity? = null,
    val currentLockPhoto: PhotoEntity? = null,
    val pickerProgress: PickerSessionProgress = PickerSessionProgress.Idle,
    val isImportingLocal: Boolean = false,
    val localImportProgressText: UiText? = null,
    val syncingAlbumId: Long? = null,
    val isRotatingNow: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class FrameShiftViewModel(
    private val albumRepository: AlbumRepository,
    private val settingsRepository: SettingsRepository,
    private val googlePhotosAuthManager: GooglePhotosAuthManager,
    private val wallpaperRotator: WallpaperRotator,
    private val rotationScheduler: RotationScheduler,
    private val importWorkScheduler: ImportWorkScheduler
) : ViewModel() {

    private val _pickerProgress = MutableStateFlow<PickerSessionProgress>(PickerSessionProgress.Idle)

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

    private var pendingGoogleAlbumId: Long? = null
    private var pendingGoogleAlbumName: String = "Google Photos Album"
    private var pickerSessionJob: Job? = null
    private var pickerWorkId: UUID? = null

    /**
     * Import work observed in a non-finished state by this ViewModel (or enqueued by it). Completion
     * snackbars are only shown for these, so finished work from an earlier session is not replayed.
     */
    private val seenActiveWorkIds = mutableSetOf<UUID>()
    private val handledFinishedWorkIds = mutableSetOf<UUID>()
    private val cancelledWorkIds = mutableSetOf<UUID>()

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
        val pickerProgress: PickerSessionProgress,
        val isImportingLocal: Boolean,
        val localImportText: UiText?,
        val syncingAlbumId: Long?,
        val isRotatingNow: Boolean
    )

    private val busyStateFlow: Flow<BusyState> = combine(
        _pickerProgress,
        localImportTextFlow,
        _syncingAlbumId,
        _isRotatingNow
    ) { picker, importText, syncingId, rotating ->
        BusyState(picker, importText != null, importText, syncingId, rotating)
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
            pickerProgress = busy.pickerProgress,
            isImportingLocal = busy.isImportingLocal,
            localImportProgressText = busy.localImportText,
            syncingAlbumId = busy.syncingAlbumId,
            isRotatingNow = busy.isRotatingNow
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FrameShiftUiState()
    )

    init {
        observeImportWork(ImportWork.GOOGLE_PHOTOS_PICKER, ::onPickerWorkActive, ::onPickerWorkFinished)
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
                val active = infos.filter { !it.state.isFinished && it.id !in cancelledWorkIds }
                onActive(active.firstOrNull { it.state == WorkInfo.State.RUNNING } ?: active.firstOrNull())
            }
        }
    }

    // Workers localize their own progress text (they have a Context), so it is shown verbatim.
    private fun WorkInfo.progressText(): UiText? =
        progress.getString(ImportWork.KEY_PROGRESS_TEXT)?.takeIf { it.isNotBlank() }?.let { UiText.Dynamic(it) }

    private fun onPickerWorkActive(info: WorkInfo?) {
        if (info == null) return
        pickerWorkId = info.id
        val progress = info.progress
        if (progress.getString(ImportWork.KEY_PHASE) == ImportWork.PHASE_DOWNLOADING) {
            _pickerProgress.value = PickerSessionProgress.DownloadingPhotos(
                completed = progress.getInt(ImportWork.KEY_PROGRESS_DONE, 0),
                total = progress.getInt(ImportWork.KEY_PROGRESS_TOTAL, 0)
            )
        } else if (_pickerProgress.value !is PickerSessionProgress.AwaitingUserSelection) {
            // E.g. the app was restarted while the user was still picking.
            _pickerProgress.value = PickerSessionProgress.AwaitingUserSelection(
                sessionId = progress.getString(ImportWork.KEY_SESSION_ID).orEmpty(),
                pickerUri = progress.getString(ImportWork.KEY_PICKER_URI).orEmpty()
            )
        }
    }

    private fun onPickerWorkFinished(info: WorkInfo) {
        when (info.state) {
            WorkInfo.State.SUCCEEDED -> {
                val albumId = info.outputData.getLong(ImportWork.KEY_ALBUM_ID, ImportWork.NO_ALBUM)
                val count = info.outputData.getInt(ImportWork.KEY_IMPORTED_COUNT, 0)
                _pickerProgress.value = PickerSessionProgress.Completed(albumId, count)
                val message = if (count > 0) {
                    UiText.Plural(R.plurals.snackbar_google_synced, count, count)
                } else {
                    UiText.Resource(R.string.snackbar_google_up_to_date)
                }
                _events.tryEmit(UiEvent.ShowSnackbar(message))
                startFirstRotationIfNeeded()
            }
            WorkInfo.State.FAILED -> {
                val msg = info.outputData.getString(ImportWork.KEY_ERROR)?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.snackbar_google_import_failed)
                _pickerProgress.value = PickerSessionProgress.Failed(msg)
                _events.tryEmit(UiEvent.ShowSnackbar(msg))
            }
            // Cancelled by the user (state already reset) or replaced by a newer session.
            else -> Unit
        }
    }

    fun observePhotosForAlbum(albumId: Long): Flow<List<PhotoEntity>> =
        albumRepository.observePhotosInAlbum(albumId)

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

    // --- Online Google Photos Picker API Flow ---

    fun startGooglePhotosApiFlow(
        activity: Activity,
        targetAlbumId: Long? = null,
        newAlbumName: String = "Google Photos Album"
    ) {
        pendingGoogleAlbumId = targetAlbumId
        pendingGoogleAlbumName = newAlbumName.trim().ifBlank { "Google Photos Album" }
        _pickerProgress.value = PickerSessionProgress.CreatingSession

        googlePhotosAuthManager.requestPickerAuthorization(activity) { outcome ->
            when (outcome) {
                is GoogleAuthOutcome.TokenReady -> launchPickerSessionWithToken(outcome.accessToken)
                is GoogleAuthOutcome.NeedsConsent -> {
                    _pickerProgress.value = PickerSessionProgress.Idle
                    _events.tryEmit(UiEvent.LaunchGoogleConsent(outcome.intentSenderRequest))
                }
                is GoogleAuthOutcome.Error -> {
                    val message = UiText.Dynamic(outcome.message)
                    _pickerProgress.value = PickerSessionProgress.Failed(message)
                    _events.tryEmit(UiEvent.ShowSnackbar(message))
                }
            }
        }
    }

    fun handleGoogleAuthActivityResult(activity: Activity, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) {
            _pickerProgress.value = PickerSessionProgress.Idle
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_google_sign_in_cancelled)))
            return
        }
        when (val outcome = googlePhotosAuthManager.parseAuthorizationIntent(activity, data)) {
            is GoogleAuthOutcome.TokenReady -> launchPickerSessionWithToken(outcome.accessToken)
            is GoogleAuthOutcome.Error -> {
                val message = UiText.Dynamic(outcome.message)
                _pickerProgress.value = PickerSessionProgress.Failed(message)
                _events.tryEmit(UiEvent.ShowSnackbar(message))
            }
            is GoogleAuthOutcome.NeedsConsent -> Unit
        }
    }

    private fun launchPickerSessionWithToken(accessToken: String) {
        pickerSessionJob?.cancel()
        pickerSessionJob = viewModelScope.launch {
            _pickerProgress.value = PickerSessionProgress.CreatingSession
            val sessionResult = albumRepository.createGooglePhotosPickerSession(accessToken)
            if (sessionResult.isFailure) {
                val msg = sessionResult.exceptionOrNull()?.localizedMessage?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.snackbar_google_picker_start_failed)
                _pickerProgress.value = PickerSessionProgress.Failed(msg)
                _events.tryEmit(UiEvent.ShowSnackbar(msg))
                return@launch
            }

            val session = sessionResult.getOrThrow()
            val pickerUri = session.pickerUri.orEmpty()
            // Polling (up to 5 minutes while the user is in the Custom Tab) and downloading run in
            // WorkManager so they survive FrameShift being backgrounded or killed meanwhile.
            val workId = importWorkScheduler.enqueueGooglePhotosImport(
                accessToken = accessToken,
                session = session,
                targetAlbumId = pendingGoogleAlbumId,
                newAlbumName = pendingGoogleAlbumName
            )
            seenActiveWorkIds += workId
            pickerWorkId = workId
            _pickerProgress.value = PickerSessionProgress.AwaitingUserSelection(session.id, pickerUri)
            _events.tryEmit(UiEvent.OpenPickerUri(pickerUri))
        }
    }

    fun cancelPickerSession() {
        pickerSessionJob?.cancel()
        pickerWorkId?.let { cancelledWorkIds += it }
        pickerWorkId = null
        importWorkScheduler.cancelGooglePhotosImport()
        _pickerProgress.value = PickerSessionProgress.Idle
    }

    fun dismissPickerStatus() {
        _pickerProgress.value = PickerSessionProgress.Idle
    }

    // --- Android Cloud Photo Picker (Google Photos & Device) ---

    fun importFromSystemPicker(
        uris: List<Uri>,
        targetAlbumId: Long? = null,
        newAlbumName: String = "Google Photos Selection"
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            // Picker URIs are only guaranteed readable while the receiving activity holds its
            // temporary grant. Hand the copy to WorkManager only if every URI could be persisted;
            // otherwise copy in-process as before.
            val workId = withContext(Dispatchers.IO) {
                if (!albumRepository.takePersistableReadAccess(uris)) return@withContext null
                runCatching {
                    importWorkScheduler.enqueueSystemPickerImport(uris, targetAlbumId, newAlbumName)
                }.getOrElse {
                    albumRepository.releasePersistableReadAccess(uris)
                    null
                }
            }
            if (workId != null) {
                seenActiveWorkIds += workId
                _systemPickerWorkText.value = UiText.Resource(R.string.progress_importing, 0, uris.size)
            } else {
                importFromSystemPickerInProcess(uris, targetAlbumId, newAlbumName)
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
            if (albumId > 0L && settingsRepository.getCurrentSettings().activeAlbumId == null) {
                settingsRepository.setActiveAlbum(albumId)
            }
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

    fun setScreenInterval(screen: Screen, value: Int, unit: IntervalUnit) {
        viewModelScope.launch {
            settingsRepository.setScreenInterval(screen, value, unit)
            rotationScheduler.rescheduleIfActive()
        }
    }

    fun setScreenScaleMode(screen: Screen, mode: WallpaperScaleMode) {
        viewModelScope.launch { settingsRepository.setScreenScaleMode(screen, mode) }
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
            if (settings.activeAlbumId == albumId) {
                settingsRepository.setScreenAlbum(Screen.HOME, nextAlbum?.id)
                changed = true
            }
            if (settings.lockAlbumId == albumId) {
                settingsRepository.setScreenAlbum(Screen.LOCK, nextAlbum?.id)
                changed = true
            }
            if (changed) rotationScheduler.rescheduleIfActive()
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_album_removed)))
        }
    }

    fun removePhoto(photo: PhotoEntity) {
        viewModelScope.launch {
            albumRepository.removePhoto(photo)
            _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_photo_removed)))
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
            val albumId = state.settings.screen(screen).albumId
            (state.albums.firstOrNull { it.id == albumId }?.photoCount ?: 0) > 0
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

    fun applyPhotoNow(photo: PhotoEntity) {
        viewModelScope.launch {
            _isRotatingNow.value = true
            val outcome = wallpaperRotator.applySpecificPhoto(photo)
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

    fun dismissKeepRunningTip() {
        viewModelScope.launch {
            settingsRepository.setKeepRunningTipDismissed(true)
        }
    }

    companion object {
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
                        googlePhotosAuthManager = container.googlePhotosAuthManager,
                        wallpaperRotator = container.wallpaperRotator,
                        rotationScheduler = container.rotationScheduler,
                        importWorkScheduler = container.importWorkScheduler
                    ) as T
                }
            }
        }
    }
}
