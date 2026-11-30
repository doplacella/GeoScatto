package com.example

import android.app.Application
import com.example.data.drive.GoogleDriveBackupManager
import com.example.data.local.LocationPreferencesRepository
import com.example.data.location.DeviceLocationTracker
import com.example.data.network.GeocodingRepository
import com.example.data.repository.PhotoRepository
import org.maplibre.android.MapLibre

class AppContainer(val application: Application) {
    val photoRepository = PhotoRepository(application)
    val geocodingRepository = GeocodingRepository()
    val locationPreferencesRepository = LocationPreferencesRepository(application)
    val deviceLocationTracker = DeviceLocationTracker(application, locationPreferencesRepository)
    val googleDriveBackupManager = GoogleDriveBackupManager(application, photoRepository)
}

class GeoScattoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        container = AppContainer(this)
    }
}
