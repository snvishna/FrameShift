package io.github.snvishna.frameshift

import android.app.Application
import android.util.Log
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.storage.PhotoStore
import io.github.snvishna.frameshift.data.storage.StorageBudget
import io.github.snvishna.frameshift.data.storage.StorageNotifications
import io.github.snvishna.frameshift.data.work.ImportWorkScheduler
import io.github.snvishna.frameshift.ui.share.ShareShortcuts
import io.github.snvishna.frameshift.data.work.StorageOptimizationWorker
import io.github.snvishna.frameshift.wallpaper.RotationScheduler
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Manual dependency container. One instance lives for the lifetime of the process.
 */
class AppContainer(application: Application) {
    /**
     * Process-lifetime scope for work that must outlive a single component (e.g. a notification
     * action that stops the service, or restoring rotation after boot). Failures are logged instead
     * of crashing the process.
     */
    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Unhandled error in application scope", error)
        }
    )

    private val database = AppDatabase.getInstance(application)

    val settingsRepository = SettingsRepository(application)
    val albumRepository = AlbumRepository(
        context = application,
        albumDao = database.albumDao(),
        photoStore = PhotoStore(
            context = application,
            albumDao = database.albumDao(),
            keepOriginals = { settingsRepository.getCurrentSettings().keepOriginalPhotos }
        )
    )
    /** Keeps owned photos under the storage limit; run after every import. */
    val storageBudget: StorageBudget = StorageBudget(
        context = application,
        albumDao = database.albumDao(),
        photoStore = albumRepository.photoStore,
        settingsRepository = settingsRepository,
        onEvicted = StorageNotifications(application)::showMadeRoom
    )
    val importWorkScheduler = ImportWorkScheduler(application)
    val wallpaperApplier = WallpaperApplier(application)
    val wallpaperRotator = WallpaperRotator(
        albumRepository = albumRepository,
        settingsRepository = settingsRepository,
        wallpaperApplier = wallpaperApplier
    )
    val rotationScheduler = RotationScheduler(
        context = application,
        settingsRepository = settingsRepository,
        wallpaperRotator = wallpaperRotator
    )
}

private const val TAG = "FrameShift"

class FrameShiftApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ShareShortcuts(this, container.albumRepository, container.settingsRepository).start(container.applicationScope)
        // One-time: shrink photos stored by earlier versions and drop linked-folder copies.
        container.applicationScope.launch {
            if (!container.settingsRepository.getCurrentSettings().storageOptimized) {
                runCatching { StorageOptimizationWorker.enqueue(this@FrameShiftApplication) }
                    .onFailure { Log.w(TAG, "Could not queue storage optimization", it) }
            }
        }
    }
}
