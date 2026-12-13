package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.preferences.SystemThemeMode
import com.example.ui.FrameShiftApp
import com.example.ui.FrameShiftViewModel
import com.example.ui.theme.FrameShiftTheme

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
