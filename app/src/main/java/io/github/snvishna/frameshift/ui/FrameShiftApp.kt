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
import androidx.browser.customtabs.CustomTabsIntent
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
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.photos.GooglePhotosApiFactory
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.ScheduleScreen
import io.github.snvishna.frameshift.ui.screens.StudioScreen

object FrameShiftRoutes {
    const val STUDIO = "studio"
    const val ALBUMS = "albums"
    const val SCHEDULE = "schedule"
    const val ALBUM_DETAIL = "album_detail/{albumId}"

    fun albumDetail(albumId: Long): String = "album_detail/$albumId"
}

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelDestinations = listOf(
    TopLevelDestination(
        route = FrameShiftRoutes.STUDIO,
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Filled.Wallpaper,
        unselectedIcon = Icons.Outlined.Wallpaper,
        testTag = "nav_studio"
    ),
    TopLevelDestination(
        route = FrameShiftRoutes.ALBUMS,
        labelRes = R.string.nav_albums,
        selectedIcon = Icons.Filled.PhotoLibrary,
        unselectedIcon = Icons.Outlined.PhotoLibrary,
        testTag = "nav_albums"
    ),
    TopLevelDestination(
        route = FrameShiftRoutes.SCHEDULE,
        labelRes = R.string.nav_schedule,
        selectedIcon = Icons.Filled.Schedule,
        unselectedIcon = Icons.Outlined.Schedule,
        testTag = "nav_schedule"
    )
)

@Composable
fun FrameShiftApp(viewModel: FrameShiftViewModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()

    val defaultGoogleAlbumName = stringResource(R.string.default_album_name_google_photos)
    val defaultSelectionAlbumName = stringResource(R.string.default_album_name_google_selection)
    val keepRunning = rememberKeepRunningState()
    var pendingSystemPickerAlbumName by rememberSaveable { mutableStateOf(defaultGoogleAlbumName) }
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

    val googleConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (activity != null) {
            viewModel.handleGoogleAuthActivityResult(activity, result.resultCode, result.data)
        }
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
                is UiEvent.LaunchGoogleConsent -> {
                    googleConsentLauncher.launch(event.intentSenderRequest)
                }
                is UiEvent.OpenPickerUri -> {
                    if (GooglePhotosApiFactory.isTrustedPickerUri(event.pickerUri)) {
                        runCatching {
                            CustomTabsIntent.Builder()
                                .setShowTitle(true)
                                .build()
                                .launchUrl(context, Uri.parse(event.pickerUri))
                        }
                    }
                }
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

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in TopLevelDestinations.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopLevelDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = FrameShiftRoutes.STUDIO
                    ) {
                        composable(FrameShiftRoutes.STUDIO) {
                            StudioScreen(
                                uiState = uiState,
                                onToggleRotation = { requestToggleRotationWithPermissionCheck() },
                                onShuffleNow = { viewModel.shuffleNow() },
                                onNavigateToAlbums = { navigateTopLevel(FrameShiftRoutes.ALBUMS) },
                                onNavigateToSchedule = { navigateTopLevel(FrameShiftRoutes.SCHEDULE) },
                                onQuickConnectGoogle = { launchSystemPhotoPicker(defaultSelectionAlbumName, null) },
                                onQuickLinkLocalFolder = { launchLocalFolderSync(null, null) },
                                keepRunning = keepRunning.status,
                                onOpenBatterySettings = keepRunning.openBatterySettings,
                                onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings,
                                onDismissKeepRunning = { viewModel.dismissKeepRunningTip() }
                            )
                        }

                        composable(FrameShiftRoutes.ALBUMS) {
                            AlbumsScreen(
                                uiState = uiState,
                                onConnectGooglePhotosApi = { name, existingId ->
                                    if (activity != null) {
                                        viewModel.startGooglePhotosApiFlow(activity, existingId, name)
                                    }
                                },
                                onOpenSystemPhotoPicker = { name, existingId ->
                                    launchSystemPhotoPicker(name, existingId)
                                },
                                onLinkLocalFolder = { customName, existingId ->
                                    launchLocalFolderSync(customName, existingId)
                                },
                                onSyncLocalFolder = { albumId ->
                                    viewModel.syncLocalFolderAlbum(albumId)
                                },
                                onSetActiveAlbum = { albumId ->
                                    viewModel.setActiveAlbum(albumId)
                                },
                                onOpenAlbumDetail = { albumId ->
                                    navController.navigate(FrameShiftRoutes.albumDetail(albumId))
                                },
                                onDeleteAlbum = { albumId ->
                                    viewModel.deleteAlbum(albumId)
                                },
                                onCancelGoogleSession = { viewModel.cancelPickerSession() },
                                onDismissGoogleStatus = { viewModel.dismissPickerStatus() }
                            )
                        }

                        composable(FrameShiftRoutes.SCHEDULE) {
                            ScheduleScreen(
                                settings = uiState.settings,
                                onUpdateInterval = { value, unit -> viewModel.updateInterval(value, unit) },
                                onUpdateTarget = { target -> viewModel.updateWallpaperTarget(target) },
                                onUpdateScaleMode = { mode -> viewModel.updateScaleMode(mode) },
                                onUpdateSystemThemeMode = { mode -> viewModel.updateSystemThemeMode(mode) },
                                onToggleShuffle = { enabled -> viewModel.setShuffleEnabled(enabled) },
                                onUpdateDimAmount = { dim -> viewModel.setDimAmount(dim) },
                                onTogglePauseWhenScreenOff = { enabled -> viewModel.setPauseWhenScreenOff(enabled) },
                                onToggleRespectBatterySaver = { enabled -> viewModel.setRespectBatterySaver(enabled) },
                                onToggleAutoSyncLocalFolders = { enabled -> viewModel.setAutoSyncLocalFolders(enabled) },
                                onToggleOnThisDay = { enabled -> viewModel.setOnThisDayEnabled(enabled) },
                                keepRunning = keepRunning.status,
                                onOpenBatterySettings = keepRunning.openBatterySettings,
                                onOpenPauseIfUnusedSettings = keepRunning.openPauseIfUnusedSettings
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
                                        album.isOnlineGoogleAlbum && activity != null ->
                                            viewModel.startGooglePhotosApiFlow(activity, album.id, album.name)
                                        else -> launchSystemPhotoPicker(album.name, album.id)
                                    }
                                },
                                onRenameAlbum = { newName -> viewModel.renameAlbum(albumId, newName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
