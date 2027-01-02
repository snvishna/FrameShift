package io.github.snvishna.frameshift.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.snvishna.frameshift.BuildConfig
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.ScreenSettingsScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.screens.OnboardingScreen
import io.github.snvishna.frameshift.data.preferences.Screen

object FrameShiftRoutes {
    const val HOME = "home"
    const val ONBOARDING = "onboarding"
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
    val installedFromPlay = remember { isInstalledFromPlay(context) }
    val installedAt = remember { installedAtMillis(context) }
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
        contract = PickPhotosContract()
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

    fun notificationsGranted(): Boolean? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            null
        }
    var notificationsAllowed by remember { mutableStateOf(notificationsGranted()) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = notificationsGranted()
        onPauseOrDispose { }
    }
    val setupNotificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { notificationsAllowed = notificationsGranted() }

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
        systemPhotoPickerLauncher.launch(Unit)
        // Google Photos has no limit of its own, but freezes on about 190 photos from one folder:
        // the list is then too large to pass between its own screens. FrameShift cannot catch that.
        if (PickPhotosContract.googlePhotosIntent(context) != null) {
            val max = PickPhotosContract.SYSTEM_PICKER_MAX
            Toast.makeText(context, resources.getString(R.string.toast_pick_limit, max), Toast.LENGTH_LONG).show()
        }
    }

    fun launchLocalFolderSync(customName: String?, existingAlbumId: Long? = null) {
        pendingLocalFolderName = customName
        pendingLocalFolderExistingAlbumId = existingAlbumId
        localFolderPickerLauncher.launch(null)
    }

    val versionName = BuildConfig.VERSION_NAME

    // Wait for the first read of settings, so a returning user never sees setup flash by.
    if (!uiState.isLoaded) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val startDestination = rememberSaveable {
        if (uiState.settings.onboardingDone) FrameShiftRoutes.HOME else FrameShiftRoutes.ONBOARDING
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(FrameShiftRoutes.ONBOARDING) {
                OnboardingScreen(
                    uiState = uiState,
                    keepRunning = keepRunning.status,
                    notificationsAllowed = notificationsAllowed,
                    onChooseFolder = { launchLocalFolderSync(null, null) },
                    onPickPhotos = { launchSystemPhotoPicker(defaultSelectionAlbumName, null) },
                    onSetInterval = { value, unit -> viewModel.setScreenInterval(Screen.HOME, value, unit) },
                    onSetLockMode = { viewModel.setLockMode(it) },
                    onAllowNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            setupNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenBatterySettings = keepRunning.openBatterySettings,
                    onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings,
                    onFinish = {
                        viewModel.finishOnboarding()
                        navController.navigate(FrameShiftRoutes.HOME) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                    }
                )
            }

            composable(FrameShiftRoutes.HOME) {
                HomeScreen(
                    uiState = uiState,
                    onToggleRotation = { requestToggleRotationWithPermissionCheck() },
                    onChangeNow = { screen -> viewModel.changeNow(screen) },
                    onShowPrevious = { screen -> viewModel.showPrevious(screen) },
                    onOpenScreen = { screen -> navController.navigate(FrameShiftRoutes.screen(screen)) },
                    onOpenAlbums = { navController.navigate(FrameShiftRoutes.albums()) },
                    onOpenSettings = { navController.navigate(FrameShiftRoutes.SETTINGS) },
                    onPickPhotos = { launchSystemPhotoPicker(defaultSelectionAlbumName, null) },
                    onChooseFolder = { launchLocalFolderSync(null, null) },
                    keepRunning = keepRunning.status,
                    onOpenBatterySettings = keepRunning.openBatterySettings,
                    onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings,
                    onDismissKeepRunning = { viewModel.dismissKeepRunningTip() },
                    askForReview = shouldAskForReview(
                        uiState.settings, installedFromPlay, installedAt, System.currentTimeMillis()
                    ),
                    onReview = {
                        viewModel.markReviewAsked()
                        openPlayListing(context)
                    },
                    onDismissReview = { viewModel.markReviewAsked() },
                    onToggleFavorite = { photo -> viewModel.setFavorite(photo.id, !photo.isFavorite) }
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
                    onToggleAlbum = { albumId -> viewModel.toggleScreenAlbum(screen, albumId) },
                    onSetInterval = { value, unit -> viewModel.setScreenInterval(screen, value, unit) },
                    onSetScaleMode = { mode -> viewModel.setScreenScaleMode(screen, mode) },
                    onSetDimAmount = { dim -> viewModel.setScreenDimAmount(screen, dim) },
                    onSetFillAmount = { fill -> viewModel.setScreenFillAmount(screen, fill) },
                    onAddPhotos = { navController.navigate(FrameShiftRoutes.albums(openAddSheet = true)) },
                    onManageAlbums = { navController.navigate(FrameShiftRoutes.albums()) }
                )
            }

            composable(FrameShiftRoutes.SETTINGS) {
                val storageState by viewModel.storageState.collectAsStateWithLifecycle()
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
                    onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings,
                    onRunSetup = { navController.navigate(FrameShiftRoutes.ONBOARDING) },
                    onReview = if (installedFromPlay) ({ openPlayListing(context) }) else null,
                    storage = storageState,
                    onPreviewStorageLimit = { mb -> viewModel.previewStorageLimit(mb).removedCount },
                    onSetStorageLimit = { mb -> viewModel.setStorageLimit(mb) },
                    onToggleKeepOriginalPhotos = { viewModel.setKeepOriginalPhotos(it) }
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
                val foldersFlow = remember(albumId) { viewModel.observeFoldersForAlbum(albumId) }
                val folders by foldersFlow.collectAsStateWithLifecycle(initialValue = emptyList())

                AlbumDetailScreen(
                    album = album,
                    photos = photos,
                    currentHomePhotoId = uiState.settings.currentHomePhotoId,
                    currentLockPhotoId = uiState.settings.currentLockPhotoId,
                    onBack = { navController.popBackStack() },
                    onApplyPhotoNow = { photo, screens -> viewModel.applyPhotoNow(photo, screens) },
                    onInspectPhoto = { viewModel.loadCaptureDates(albumId) },
                    onRemovePhoto = { photo -> viewModel.removePhoto(photo) },
                    onAddPhotos = { launchSystemPhotoPicker(album?.name ?: defaultSelectionAlbumName, albumId) },
                    onSyncFolders = { viewModel.syncLocalFolderAlbum(albumId) },
                    onRenameAlbum = { newName -> viewModel.renameAlbum(albumId, newName) },
                    folders = folders,
                    onLinkFolder = { launchLocalFolderSync(album?.name, albumId) },
                    onUnlinkFolder = { treeUri -> viewModel.unlinkFolder(albumId, treeUri) },
                    onToggleFavorite = { photo -> viewModel.setFavorite(photo.id, !photo.isFavorite) },
                    otherAlbums = uiState.albums.filter { it.id != albumId },
                    onMovePhotos = { ids, target -> viewModel.movePhotos(ids, target) },
                    onMovePhotosToNewAlbum = { ids, name -> viewModel.movePhotosToNewAlbum(ids, name) },
                    onFolderPhotoLongPress = { viewModel.explainFolderPhotosStay() }
                )
            }
        }
    }
}
