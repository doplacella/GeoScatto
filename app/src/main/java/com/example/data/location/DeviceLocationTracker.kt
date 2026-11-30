package com.example.data.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.example.data.local.LocationPreferencesRepository
import com.example.data.model.GeoPoint
import com.example.widget.GeoScattoWidgetProvider
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DeviceLocationReading(
    val point: GeoPoint,
    val accuracyMeters: Float,
    val timestampMillis: Long
)

class DeviceLocationTracker(
    context: Context,
    private val preferencesRepository: LocationPreferencesRepository? = null
) {
    private val appContext = context.applicationContext
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _reading = MutableStateFlow<DeviceLocationReading?>(null)
    val reading: StateFlow<DeviceLocationReading?> = _reading.asStateFlow()

    private var isTracking = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { updateFromLocation(it) }
        }
    }

    @SuppressLint("MissingPermission")
    fun startTracking() {
        if (isTracking) return
        isTracking = true

        fusedClient.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) updateFromLocation(loc)
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4000L)
            .setMinUpdateIntervalMillis(2000L)
            .build()

        runCatching {
            fusedClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        }
    }

    fun stopTracking() {
        if (!isTracking) return
        isTracking = false
        fusedClient.removeLocationUpdates(locationCallback)
    }

    @SuppressLint("MissingPermission")
    fun refreshOnce() {
        fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) updateFromLocation(loc)
            }
    }

    private fun updateFromLocation(location: Location) {
        val point = GeoPoint(location.latitude, location.longitude)
        val ts = location.time.takeIf { it > 0L } ?: System.currentTimeMillis()
        _reading.value = DeviceLocationReading(
            point = point,
            accuracyMeters = location.accuracy,
            timestampMillis = ts
        )
        scope.launch {
            preferencesRepository?.setLastRealLocation(point, ts)
            GeoScattoWidgetProvider.notifyWidgetsUpdated(appContext)
        }
    }
}
