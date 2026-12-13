package io.github.snvishna.frameshift.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.snvishna.frameshift.AppContainer
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.GoogleAuthOutcome
import io.github.snvishna.frameshift.data.photos.GooglePhotosAuthManager
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.repository.PickerSessionProgress
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.wallpaper.RotationScheduler
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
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
    private val rotationScheduler: RotationScheduler
) : ViewModel() {

    private val _pickerProgress = MutableStateFlow<PickerSessionProgress>(PickerSessionProgress.Idle)
    private val _isImportingLocal = MutableStateFlow(false)
    private val _localImportText = MutableStateFlow<UiText?>(null)
    private val _syncingAlbumId = MutableStateFlow<Long?>(null)
    private val _isRotatingNow = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var pendingGoogleAlbumId: Long? = null
    private var pendingGoogleAlbumName: String = "Google Photos Album"
    private var pickerPollingJob: Job? = null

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
        _isImportingLocal,
        _localImportText,
        _syncingAlbumId,
        _isRotatingNow
    ) { picker, importing, importText, syncingId, rotating ->
        BusyState(picker, importing, importText, syncingId, rotating)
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
        pickerPollingJob?.cancel()
        pickerPollingJob = viewModelScope.launch {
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
            _pickerProgress.value = PickerSessionProgress.AwaitingUserSelection(session.id, pickerUri)
            _events.tryEmit(UiEvent.OpenPickerUri(pickerUri))

            val importResult = albumRepository.pollAndImportPickerSession(
                accessToken = accessToken,
                session = session,
                targetAlbumId = pendingGoogleAlbumId,
                newAlbumName = pendingGoogleAlbumName,
                onProgress = { progress -> _pickerProgress.value = progress }
            )

            importResult.onSuccess { (albumId, count) ->
                _pickerProgress.value = PickerSessionProgress.Completed(albumId, count)
                if (uiState.value.settings.activeAlbumId == null) {
                    settingsRepository.setActiveAlbum(albumId)
                }
                val message = if (count > 0) {
                    UiText.Plural(R.plurals.snackbar_google_synced, count, count)
                } else {
                    UiText.Resource(R.string.snackbar_google_up_to_date)
                }
                _events.tryEmit(UiEvent.ShowSnackbar(message))
            }.onFailure { err ->
                val msg = err.localizedMessage?.let { UiText.Dynamic(it) }
                    ?: UiText.Resource(R.string.snackbar_google_import_failed)
                _pickerProgress.value = PickerSessionProgress.Failed(msg)
                _events.tryEmit(UiEvent.ShowSnackbar(msg))
            }
        }
    }

    fun cancelPickerSession() {
        pickerPollingJob?.cancel()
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
            _isImportingLocal.value = true
            _localImportText.value = UiText.Resource(R.string.progress_importing, 0, uris.size)
            try {
                val (albumId, count) = albumRepository.importFromSystemPhotoPicker(
                    targetAlbumId = targetAlbumId,
                    newAlbumName = newAlbumName,
                    uris = uris,
                    onProgress = { done, total ->
                        _localImportText.value = UiText.Plural(R.plurals.progress_caching_photos, total, done, total)
                    }
                )
                if (albumId > 0L && uiState.value.settings.activeAlbumId == null) {
                    settingsRepository.setActiveAlbum(albumId)
                }
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Plural(R.plurals.snackbar_photos_added, count, count)))
            } catch (e: Exception) {
                _events.tryEmit(
                    UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_import_failed, e.localizedMessage.toString()))
                )
            } finally {
                _isImportingLocal.value = false
                _localImportText.value = null
            }
        }
    }

    // --- Local Phone Folder Auto-Sync (Storage Access Framework) ---

    fun linkLocalPhoneFolder(
        treeUri: Uri,
        customAlbumName: String?,
        existingAlbumId: Long? = null
    ) {
        viewModelScope.launch {
            _isImportingLocal.value = true
            _localImportText.value = UiText.Resource(R.string.progress_scanning_folder)
            val result = albumRepository.linkAndSyncLocalFolder(
                treeUri = treeUri,
                customAlbumName = customAlbumName,
                existingAlbumId = existingAlbumId,
                onProgress = { done, total ->
                    _localImportText.value = UiText.Plural(R.plurals.progress_syncing_local_photos, total, done, total)
                }
            )
            _isImportingLocal.value = false
            _localImportText.value = null

            result.onSuccess { sync ->
                settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
                if (uiState.value.settings.autoSyncLocalFolders) {
                    rotationScheduler.ensurePeriodicLocalFolderSync()
                }
                if (uiState.value.settings.activeAlbumId == null) {
                    settingsRepository.setActiveAlbum(sync.albumId)
                }
                val msg = if (sync.totalCount > 0) {
                    UiText.Plural(R.plurals.snackbar_folder_linked_count, sync.totalCount, sync.totalCount)
                } else {
                    UiText.Resource(R.string.snackbar_folder_linked_empty)
                }
                _events.tryEmit(UiEvent.ShowSnackbar(msg))
            }.onFailure { err ->
                _events.tryEmit(
                    UiEvent.ShowSnackbar(
                        err.localizedMessage?.let { UiText.Dynamic(it) }
                            ?: UiText.Resource(R.string.snackbar_folder_link_failed)
                    )
                )
            }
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
                _events.tryEmit(
                    UiEvent.ShowSnackbar(
                        err.localizedMessage?.let { UiText.Dynamic(it) }
                            ?: UiText.Resource(R.string.snackbar_sync_failed)
                    )
                )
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

    fun renameAlbum(albumId: Long, newName: String) {
        viewModelScope.launch {
            albumRepository.renameAlbum(albumId, newName)
        }
    }

    fun deleteAlbum(albumId: Long) {
        viewModelScope.launch {
            val wasActive = uiState.value.settings.activeAlbumId == albumId
            albumRepository.deleteAlbum(albumId)
            if (wasActive) {
                rotationScheduler.stopRotation()
                val nextAlbum = uiState.value.albums.firstOrNull { it.id != albumId }
                settingsRepository.setActiveAlbum(nextAlbum?.id)
            }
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

    fun toggleRotation() {
        viewModelScope.launch {
            val current = uiState.value.settings
            if (current.isRotationEnabled) {
                rotationScheduler.stopRotation()
                _events.tryEmit(UiEvent.ShowSnackbar(UiText.Resource(R.string.snackbar_rotation_paused)))
            } else {
                val active = uiState.value.activeAlbum
                if (active == null || active.photoCount == 0) {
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
            val active = uiState.value.activeAlbum
            if (active == null || active.photoCount == 0) {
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

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return FrameShiftViewModel(
                        albumRepository = container.albumRepository,
                        settingsRepository = container.settingsRepository,
                        googlePhotosAuthManager = container.googlePhotosAuthManager,
                        wallpaperRotator = container.wallpaperRotator,
                        rotationScheduler = container.rotationScheduler
                    ) as T
                }
            }
        }
    }
}
