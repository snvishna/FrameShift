package io.github.snvishna.frameshift.ui.share

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme

/**
 * Receives photos shared from any app (Gallery, Google Photos, Camera, Files) and asks which album
 * they go to, in a bottom sheet over the sharing app. Opened from a Direct Share target it adds
 * them to that album straight away. The photos are copied while this activity still has read
 * access, then imported in the background by
 * [ShareImportWorker][io.github.snvishna.frameshift.data.work.ShareImportWorker].
 */
class ShareActivity : ComponentActivity() {

    private val app: FrameShiftApplication get() = application as FrameShiftApplication

    private val viewModel: ShareViewModel by viewModels {
        ShareViewModel.factory(app, parseShareIntent(intent) { contentResolver.getType(it) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (viewModel.state.value.images.isEmpty()) {
            Toast.makeText(this, R.string.share_no_photos, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        setContent {
            val settings by app.container.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = RotationSettings())
            val state by viewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.step) {
                if (state.step == ShareStep.Done) finish()
            }
            FrameShiftTheme(
                useSystemDynamicColor = settings.systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY
            ) {
                ShareSheet(
                    state = state,
                    onChooseAlbum = viewModel::chooseAlbum,
                    onCreateAlbum = viewModel::createAlbum,
                    onCancel = { finish() }
                )
            }
        }
    }

    override fun finish() {
        super.finish()
        // The sheet animates itself away; no window animation on top of it.
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
