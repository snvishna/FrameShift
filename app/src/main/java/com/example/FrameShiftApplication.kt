package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.photos.GooglePhotosApiFactory
import com.example.data.photos.GooglePhotosAuthManager
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.AlbumRepository
import com.example.wallpaper.RotationScheduler
import com.example.wallpaper.WallpaperApplier
import com.example.wallpaper.WallpaperRotator

class AppContainer(application: Application) {
    private val okHttpClient = GooglePhotosApiFactory.createOkHttpClient()
    private val pickerApi = GooglePhotosApiFactory.createPickerApi(okHttpClient)
    private val database = AppDatabase.getInstance(application)

    val settingsRepository = SettingsRepository(application)
    val albumRepository = AlbumRepository(
        context = application,
        albumDao = database.albumDao(),
        pickerApi = pickerApi,
        okHttpClient = okHttpClient
    )
    val googlePhotosAuthManager = GooglePhotosAuthManager()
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

class FrameShiftApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
