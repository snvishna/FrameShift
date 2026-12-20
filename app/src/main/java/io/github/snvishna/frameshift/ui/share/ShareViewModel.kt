package io.github.snvishna.frameshift.ui.share

import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.work.ShareImportWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

/** Where the share sheet is. */
sealed interface ShareStep {
    /** Checking a Direct Share album before deciding whether to show the chooser. */
    data object Loading : ShareStep
    data object Choosing : ShareStep
    /** Copying the shared photos before the activity (and its read access) goes away. */
    data class Preparing(val albumName: String, val done: Int, val total: Int) : ShareStep
    data object Done : ShareStep
}

data class ShareUiState(
    val images: List<Uri> = emptyList(),
    val albums: List<AlbumWithCount> = emptyList(),
    val step: ShareStep = ShareStep.Loading,
    val defaultNewAlbumName: String = ""
)

class ShareViewModel(
    private val app: FrameShiftApplication,
    shared: SharedImages
) : ViewModel() {

    private val container = app.container
    private val _state = MutableStateFlow(
        ShareUiState(images = shared.uris, defaultNewAlbumName = defaultAlbumName())
    )
    val state: StateFlow<ShareUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                container.albumRepository.observeAlbumsWithCount(),
                container.settingsRepository.settingsFlow.map { it.recentShareAlbumIds }
            ) { albums, recent -> orderAlbumsForShare(albums, recent) }
                .collect { ordered -> _state.update { it.copy(albums = ordered) } }
        }
        viewModelScope.launch {
            // A Direct Share target skips the chooser when its album still exists.
            val album = shared.shortcutAlbumId?.let { container.albumRepository.getAlbumById(it) }
            if (album != null && shared.uris.isNotEmpty()) {
                addTo(album.id, album.name)
            } else {
                _state.update { if (it.step == ShareStep.Loading) it.copy(step = ShareStep.Choosing) else it }
            }
        }
    }

    fun chooseAlbum(album: AlbumWithCount) = addTo(album.id, album.name)

    fun createAlbum(name: String) {
        addTo(null, name.trim().ifBlank { _state.value.defaultNewAlbumName })
    }

    private fun addTo(albumId: Long?, albumName: String) {
        val images = _state.value.images
        if (images.isEmpty() || _state.value.step is ShareStep.Preparing || _state.value.step == ShareStep.Done) return
        _state.update { it.copy(step = ShareStep.Preparing(albumName, 0, images.size)) }
        viewModelScope.launch {
            val batch = withContext(Dispatchers.IO) {
                ShareStaging.stage(app, images) { done, total ->
                    _state.update { it.copy(step = ShareStep.Preparing(albumName, done, total)) }
                }
            }
            if (batch == null) {
                toast(app.getString(R.string.share_failed))
            } else {
                val count = ShareStaging.read(batch).size
                ShareImportWorker.enqueue(app, batch, albumId, albumName)
                albumId?.let { ShareShortcuts.reportUsed(app, it) }
                toast(app.resources.getQuantityString(R.plurals.share_adding_toast, count, count, albumName))
            }
            _state.update { it.copy(step = ShareStep.Done) }
        }
    }

    private fun toast(text: String) {
        Toast.makeText(app, text, Toast.LENGTH_SHORT).show()
    }

    private fun defaultAlbumName(): String {
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
        val date = java.text.SimpleDateFormat(pattern, Locale.getDefault()).format(Date())
        return app.getString(R.string.share_new_album_default_name, date)
    }

    companion object {
        fun factory(app: FrameShiftApplication, shared: SharedImages): ViewModelProvider.Factory =
            viewModelFactory { initializer { ShareViewModel(app, shared) } }
    }
}
