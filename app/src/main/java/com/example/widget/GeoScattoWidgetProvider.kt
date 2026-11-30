package com.example.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.GeoScattoApp
import com.example.MainActivity
import com.example.R
import com.example.data.local.GeoLocationPreferences
import com.example.data.model.GeoPoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

class GeoScattoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgetsAsync(context, appWidgetManager, appWidgetIds, fetchFreshLocation = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_COORDS) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, GeoScattoWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                updateWidgetsAsync(context, manager, ids, fetchFreshLocation = true)
            }
        }
    }

    private fun updateWidgetsAsync(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        fetchFreshLocation: Boolean
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? GeoScattoApp
                val prefsRepo = app?.container?.locationPreferencesRepository
                val trackerReading = app?.container?.deviceLocationTracker?.reading?.value

                if (fetchFreshLocation) {
                    val fresh = fetchCurrentLocationIfPermitted(context)
                    if (fresh != null && prefsRepo != null) {
                        prefsRepo.setLastRealLocation(
                            GeoPoint(fresh.latitude, fresh.longitude),
                            fresh.time.takeIf { it > 0L } ?: System.currentTimeMillis()
                        )
                    }
                }

                val prefs = prefsRepo?.preferencesFlow?.first() ?: GeoLocationPreferences()
                val realPoint = trackerReading?.point ?: prefs.lastRealPoint
                val realTime = trackerReading?.timestampMillis ?: prefs.lastRealTimestampMillis

                val isMockActive = prefs.useMockLocation && prefs.mockPoint != null
                val activePoint = if (isMockActive) prefs.mockPoint else realPoint

                val views = buildRemoteViews(
                    context = context,
                    activePoint = activePoint,
                    isMockActive = isMockActive,
                    mockLabel = prefs.mockLabel,
                    timestampMillis = if (isMockActive) System.currentTimeMillis() else realTime
                )

                appWidgetIds.forEach { widgetId ->
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocationIfPermitted(context: Context): Location? {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return null

        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
        return withTimeoutOrNull(4500L) {
            suspendCancellableCoroutine { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { location ->
                        if (location != null) {
                            if (cont.isActive) cont.resume(location)
                        } else {
                            client.lastLocation
                                .addOnSuccessListener { last ->
                                    if (cont.isActive) cont.resume(last)
                                }
                                .addOnFailureListener {
                                    if (cont.isActive) cont.resume(null)
                                }
                        }
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH_COORDS = "com.example.widget.ACTION_REFRESH_COORDS"
        const val EXTRA_START_DESTINATION = "extra_start_destination"
        const val DEST_CAMERA = "camera"
        const val DEST_MAP = "map"

        fun notifyWidgetsUpdated(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, GeoScattoWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return

            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                val app = appContext as? GeoScattoApp ?: return@launch
                val prefs = app.container.locationPreferencesRepository.preferencesFlow.first()
                val reading = app.container.deviceLocationTracker.reading.value

                val isMockActive = prefs.useMockLocation && prefs.mockPoint != null
                val activePoint = if (isMockActive) {
                    prefs.mockPoint
                } else {
                    reading?.point ?: prefs.lastRealPoint
                }
                val timestamp = if (isMockActive) {
                    System.currentTimeMillis()
                } else {
                    reading?.timestampMillis ?: prefs.lastRealTimestampMillis
                }

                val views = buildRemoteViews(
                    context = appContext,
                    activePoint = activePoint,
                    isMockActive = isMockActive,
                    mockLabel = prefs.mockLabel,
                    timestampMillis = timestamp
                )
                ids.forEach { widgetId ->
                    manager.updateAppWidget(widgetId, views)
                }
            }
        }

        private fun buildRemoteViews(
            context: Context,
            activePoint: GeoPoint?,
            isMockActive: Boolean,
            mockLabel: String?,
            timestampMillis: Long
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_geoscatto)

            if (isMockActive) {
                views.setTextViewText(R.id.widget_mode_badge, context.getString(R.string.widget_mode_mock))
                views.setInt(R.id.widget_mode_badge, "setBackgroundResource", R.drawable.widget_badge_mock)
                views.setInt(R.id.widget_quick_capture_button, "setBackgroundResource", R.drawable.widget_cta_amber)
            } else {
                views.setTextViewText(R.id.widget_mode_badge, context.getString(R.string.widget_mode_real))
                views.setInt(R.id.widget_mode_badge, "setBackgroundResource", R.drawable.widget_badge_real)
                views.setInt(R.id.widget_quick_capture_button, "setBackgroundResource", R.drawable.widget_cta_teal)
            }

            if (activePoint != null) {
                views.setTextViewText(
                    R.id.widget_coordinates_text,
                    "${activePoint.formatLat()}  •  ${activePoint.formatLon()}"
                )
                val timeStr = if (timestampMillis > 0L) {
                    SimpleDateFormat("HH:mm:ss", Locale.ITALIAN).format(Date(timestampMillis))
                } else {
                    null
                }
                val subtitle = when {
                    isMockActive && !mockLabel.isNullOrBlank() -> mockLabel
                    isMockActive -> "Posizione fittizia attiva"
                    timeStr != null -> "Aggiornato alle $timeStr • Tocca per mappa"
                    else -> "GPS rilevato • Tocca per aprire mappa"
                }
                views.setTextViewText(R.id.widget_location_subtitle, subtitle)
            } else {
                views.setTextViewText(
                    R.id.widget_coordinates_text,
                    context.getString(R.string.widget_coords_placeholder)
                )
                views.setTextViewText(
                    R.id.widget_location_subtitle,
                    context.getString(R.string.widget_waiting_gps)
                )
            }

            // Quick Capture button -> opens MainActivity directly on Camera screen
            val cameraIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_START_DESTINATION, DEST_CAMERA)
            }
            val cameraPendingIntent = PendingIntent.getActivity(
                context,
                1001,
                cameraIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_quick_capture_button, cameraPendingIntent)

            // Coordinates area -> opens MainActivity on Map screen
            val mapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_START_DESTINATION, DEST_MAP)
            }
            val mapPendingIntent = PendingIntent.getActivity(
                context,
                1002,
                mapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_coords_container, mapPendingIntent)

            // Refresh button -> refreshes live coordinates immediately
            val refreshIntent = Intent(context, GeoScattoWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_COORDS
            }
            val refreshPendingIntent = PendingIntent.getBroadcast(
                context,
                1003,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPendingIntent)

            return views
        }
    }
}
