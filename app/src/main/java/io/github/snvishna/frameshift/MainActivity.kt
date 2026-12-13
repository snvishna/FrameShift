package io.github.snvishna.frameshift

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.ui.FrameShiftApp
import io.github.snvishna.frameshift.ui.FrameShiftViewModel
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FrameShiftApplication).container
        setContent {
            val vm: FrameShiftViewModel = viewModel(
                factory = FrameShiftViewModel.factory(container)
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            FrameShiftTheme(
                useSystemDynamicColor = uiState.settings.systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY
            ) {
                FrameShiftApp(viewModel = vm)
            }
        }
    }
}
