package io.github.snvishna.frameshift.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.snvishna.frameshift.BuildConfig
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.ScreenSettingsScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.data.preferences.Screen

object FrameShiftRoutes {
    const val HOME = "home"
    const val SCREEN = "screen/{screen}"
    const val SETTINGS = "settings"
    const val ALBUMS = "albums?add={add}"
    const val ALBUM_DETAIL = "album_detail/{albumId}"

    fun screen(screen: Screen): String = "screen/${screen.name}"
    fun albums(openAddSheet: Boolean = false): String = "albums?add=$openAddSheet"
    fun albumDetail(albumId: Long): String = "album_detail/$albumId"
}

@Composable
fun FrameShiftApp(viewModel: FrameShiftViewModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()

    val defaultSelectionAlbumName = stringResource(R.string.default_album_name_google_selection)
    val keepRunning = rememberKeepRunningState()
    var pendingSystemPickerAlbumName by rememberSaveable { mutableStateOf(defaultSelectionAlbumName) }
    var pendingSystemPickerAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingLocalFolderName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingLocalFolderExistingAlbumId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingStartRotationAfterNotifPerm by rememberSaveable { mutableStateOf(false) }

    // On every return to the app: restart a stopped timer service and auto-sync linked folders
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 100)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFromSystemPicker(
                uris = uris,
                targetAlbumId = pendingSystemPickerAlbumId,
                newAlbumName = pendingSystemPickerAlbumName
            )
        }
    }

    val localFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.linkLocalPhoneFolder(
                treeUri = treeUri,
                customAlbumName = pendingLocalFolderName,
                existingAlbumId = pendingLocalFolderExistingAlbumId
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        if (pendingStartRotationAfterNotifPerm) {
            pendingStartRotationAfterNotifPerm = false
            viewModel.toggleRotation()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowSnackbar -> {
                    snackbarHostState.showSnackbar(event.message.asString(resources))
                }
            }
        }
    }

    fun requestToggleRotationWithPermissionCheck() {
        val turningOn = !uiState.settings.isRotationEnabled
        if (turningOn && uiState.settings.usesForegroundTimer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingStartRotationAfterNotifPerm = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.toggleRotation()
    }

    fun launchSystemPhotoPicker(albumName: String, existingAlbumId: Long?) {
        pendingSystemPickerAlbumName = albumName
        pendingSystemPickerAlbumId = existingAlbumId
        systemPhotoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchLocalFolderSync(customName: String?, existingAlbumId: Long? = null) {
        pendingLocalFolderName = customName
        pendingLocalFolderExistingAlbumId = existingAlbumId
        localFolderPickerLauncher.launch(null)
    }

    val versionName = BuildConfig.VERSION_NAME

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = FrameShiftRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(FrameShiftRoutes.HOME) {
                HomeScreen(
                    uiState = uiState,
                    onToggleRotation = { requestToggleRotationWithPermissionCheck() },
                    onChangeNow = { screen -> viewModel.changeNow(screen) },
                    onOpenScreen = { screen -> navController.navigate(FrameShiftRoutes.screen(screen)) },
                    onOpenAlbums = { navController.navigate(FrameShiftRoutes.albums()) },
                    onOpenSettings = { navController.navigate(FrameShiftRoutes.SETTINGS) },
                    onPickPhotos = { launchSystemPhotoPicker(defaultSelectionAlbumName, null) },
                    onChooseFolder = { launchLocalFolderSync(null, null) },
                    keepRunning = keepRunning.status,
                    onOpenBatterySettings = keepRunning.openBatterySettings,
                    onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings,
                    onDismissKeepRunning = { viewModel.dismissKeepRunningTip() }
                )
            }

            composable(
                route = FrameShiftRoutes.SCREEN,
                arguments = listOf(navArgument("screen") { type = NavType.StringType })
            ) { entry ->
                val screen = Screen.entries.firstOrNull { it.name == entry.arguments?.getString("screen") } ?: Screen.HOME
                ScreenSettingsScreen(
                    screen = screen,
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onSetHomeEnabled = { viewModel.setHomeEnabled(it) },
                    onSetLockMode = { viewModel.setLockMode(it) },
                    onSelectAlbum = { albumId -> viewModel.setScreenAlbum(screen, albumId) },
                    onSetInterval = { value, unit -> viewModel.setScreenInterval(screen, value, unit) },
                    onSetScaleMode = { mode -> viewModel.setScreenScaleMode(screen, mode) },
                    onSetDimAmount = { dim -> viewModel.setScreenDimAmount(screen, dim) },
                    onAddPhotos = { navController.navigate(FrameShiftRoutes.albums(openAddSheet = true)) },
                    onManageAlbums = { navController.navigate(FrameShiftRoutes.albums()) }
                )
            }

            composable(FrameShiftRoutes.SETTINGS) {
                SettingsScreen(
                    settings = uiState.settings,
                    onBack = { navController.popBackStack() },
                    onToggleShuffle = { viewModel.setShuffleEnabled(it) },
                    onToggleOnThisDay = { viewModel.setOnThisDayEnabled(it) },
                    onToggleAutoSyncLocalFolders = { viewModel.setAutoSyncLocalFolders(it) },
                    onTogglePauseWhenScreenOff = { viewModel.setPauseWhenScreenOff(it) },
                    onToggleRespectBatterySaver = { viewModel.setRespectBatterySaver(it) },
                    onUpdateSystemThemeMode = { viewModel.updateSystemThemeMode(it) },
                    versionName = versionName,
                    keepRunning = keepRunning.status,
                    onOpenBatterySettings = keepRunning.openBatterySettings,
                    onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings
                )
            }

            composable(
                route = FrameShiftRoutes.ALBUMS,
                arguments = listOf(navArgument("add") { type = NavType.BoolType; defaultValue = false })
            ) { entry ->
                AlbumsScreen(
                    uiState = uiState,
                    onOpenSystemPhotoPicker = { name, existingId -> launchSystemPhotoPicker(name, existingId) },
                    onLinkLocalFolder = { customName, existingId -> launchLocalFolderSync(customName, existingId) },
                    onSyncLocalFolder = { albumId -> viewModel.syncLocalFolderAlbum(albumId) },
                    onOpenAlbumDetail = { albumId -> navController.navigate(FrameShiftRoutes.albumDetail(albumId)) },
                    onDeleteAlbum = { albumId -> viewModel.deleteAlbum(albumId) },
                    onBack = { navController.popBackStack() },
                    openAddSheet = entry.arguments?.getBoolean("add") == true
                )
            }

            composable(
                route = FrameShiftRoutes.ALBUM_DETAIL,
                arguments = listOf(navArgument("albumId") { type = NavType.LongType })
            ) { backStackEntry ->
                val albumId = backStackEntry.arguments?.getLong("albumId") ?: return@composable
                val album = uiState.albums.firstOrNull { it.id == albumId }
                val photosFlow = remember(albumId) { viewModel.observePhotosForAlbum(albumId) }
                val photos by photosFlow.collectAsStateWithLifecycle(initialValue = emptyList())

                AlbumDetailScreen(
                    album = album,
                    photos = photos,
                    currentHomePhotoId = uiState.settings.currentHomePhotoId,
                    currentLockPhotoId = uiState.settings.currentLockPhotoId,
                    onBack = { navController.popBackStack() },
                    onApplyPhotoNow = { photo -> viewModel.applyPhotoNow(photo) },
                    onRemovePhoto = { photo -> viewModel.removePhoto(photo) },
                    onSyncOrAddMore = {
                        if (album == null) return@AlbumDetailScreen
                        when {
                            album.isLocalFolderSynced -> viewModel.syncLocalFolderAlbum(album.id)
                            else -> launchSystemPhotoPicker(album.name, album.id)
                        }
                    },
                    onRenameAlbum = { newName -> viewModel.renameAlbum(albumId, newName) }
                )
            }
        }
    }
}
