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
import android.location.LocationManager
import android.os.Bundle
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.example.GeoScattoApp
import com.example.MainActivity
import com.example.R
import com.example.data.local.GeoLocationPreferences
import com.example.data.local.LocationPreferencesRepository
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

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, GeoScattoWidgetProvider::class.java))
        if (ids.isNotEmpty()) {
            updateWidgetsAsync(context, manager, ids, fetchFreshLocation = true)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateWidgetsAsync(context, appWidgetManager, appWidgetIds, fetchFreshLocation = true)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        updateWidgetsAsync(context, appWidgetManager, intArrayOf(appWidgetId), fetchFreshLocation = false)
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
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = appContext as? GeoScattoApp
                val prefsRepo = app?.container?.locationPreferencesRepository
                    ?: LocationPreferencesRepository(appContext)
                val trackerReading = app?.container?.deviceLocationTracker?.reading?.value
                val hasPermission = hasLocationPermission(appContext)

                // Step 1: Render cached data & attach all click PendingIntents immediately
                val initialPrefs = runCatching { prefsRepo.preferencesFlow.first() }
                    .getOrDefault(GeoLocationPreferences())
                pushViews(
                    context = appContext,
                    appWidgetManager = appWidgetManager,
                    appWidgetIds = appWidgetIds,
                    prefs = initialPrefs,
                    trackerPoint = trackerReading?.point,
                    trackerTime = trackerReading?.timestampMillis ?: 0L,
                    hasLocationPermission = hasPermission,
                    isRefreshing = fetchFreshLocation && hasPermission
                )

                // Step 2: Try to fetch a fresh GPS fix and re-render
                if (fetchFreshLocation && hasPermission) {
                    val fresh = runCatching { fetchCurrentLocationIfPermitted(appContext) }.getOrNull()
                    if (fresh != null) {
                        val freshPoint = GeoPoint(fresh.latitude, fresh.longitude)
                        val freshTime = fresh.time.takeIf { it > 0L } ?: System.currentTimeMillis()
                        runCatching { prefsRepo.setLastRealLocation(freshPoint, freshTime) }
                        val updatedPrefs = runCatching { prefsRepo.preferencesFlow.first() }
                            .getOrDefault(initialPrefs.copy(lastRealPoint = freshPoint, lastRealTimestampMillis = freshTime))
                        pushViews(
                            context = appContext,
                            appWidgetManager = appWidgetManager,
                            appWidgetIds = appWidgetIds,
                            prefs = updatedPrefs,
                            trackerPoint = freshPoint,
                            trackerTime = freshTime,
                            hasLocationPermission = true,
                            isRefreshing = false
                        )
                    } else {
                        pushViews(
                            context = appContext,
                            appWidgetManager = appWidgetManager,
                            appWidgetIds = appWidgetIds,
                            prefs = initialPrefs,
                            trackerPoint = trackerReading?.point,
                            trackerTime = trackerReading?.timestampMillis ?: 0L,
                            hasLocationPermission = true,
                            isRefreshing = false
                        )
                    }
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private fun pushViews(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        prefs: GeoLocationPreferences,
        trackerPoint: GeoPoint?,
        trackerTime: Long,
        hasLocationPermission: Boolean,
        isRefreshing: Boolean
    ) {
        val realPoint = trackerPoint ?: prefs.lastRealPoint
        val realTime = if (trackerTime > 0L) trackerTime else prefs.lastRealTimestampMillis

        val isMockActive = prefs.useMockLocation && prefs.mockPoint != null
        val activePoint = if (isMockActive) prefs.mockPoint else realPoint
        val timestamp = if (isMockActive) System.currentTimeMillis() else realTime

        val views = buildRemoteViews(
            context = context,
            activePoint = activePoint,
            isMockActive = isMockActive,
            mockLabel = prefs.mockLabel,
            timestampMillis = timestamp,
            hasLocationPermission = hasLocationPermission,
            isRefreshing = isRefreshing
        )

        appWidgetIds.forEach { widgetId ->
            runCatching { appWidgetManager.updateAppWidget(widgetId, views) }
        }
    }

    private fun hasLocationPermission(context: Context): Boolean {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fineGranted || coarseGranted
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchCurrentLocationIfPermitted(context: Context): Location? {
        if (!hasLocationPermission(context)) return null

        val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)

        // 1. Try fresh current location with bounded timeout
        val current = withTimeoutOrNull(2500L) {
            suspendCancellableCoroutine { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                    .addOnSuccessListener { location ->
                        if (cont.isActive) cont.resume(location)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
        if (current != null) return current

        // 2. Fallback to FusedLocationProviderClient lastLocation
        val fusedLast = withTimeoutOrNull(1200L) {
            suspendCancellableCoroutine { cont ->
                client.lastLocation
                    .addOnSuccessListener { last ->
                        if (cont.isActive) cont.resume(last)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }
        if (fusedLast != null) return fusedLast

        // 3. Fallback to Android LocationManager last known fix
        return runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@runCatching null
            listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            ).mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }.maxByOrNull { it.time }
        }.getOrNull()
    }

    companion object {
        const val ACTION_REFRESH_COORDS = "com.example.widget.ACTION_REFRESH_COORDS"
        const val ACTION_WIDGET_OPEN_CAMERA = "com.example.widget.ACTION_OPEN_CAMERA"
        const val ACTION_WIDGET_OPEN_MAP = "com.example.widget.ACTION_OPEN_MAP"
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
                val prefs = runCatching {
                    app.container.locationPreferencesRepository.preferencesFlow.first()
                }.getOrDefault(GeoLocationPreferences())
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
                val fineGranted = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val coarseGranted = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                val views = buildRemoteViews(
                    context = appContext,
                    activePoint = activePoint,
                    isMockActive = isMockActive,
                    mockLabel = prefs.mockLabel,
                    timestampMillis = timestamp,
                    hasLocationPermission = fineGranted || coarseGranted,
                    isRefreshing = false
                )
                ids.forEach { widgetId ->
                    runCatching { manager.updateAppWidget(widgetId, views) }
                }
            }
        }

        private fun buildRemoteViews(
            context: Context,
            activePoint: GeoPoint?,
            isMockActive: Boolean,
            mockLabel: String?,
            timestampMillis: Long,
            hasLocationPermission: Boolean,
            isRefreshing: Boolean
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
                    isRefreshing -> "Aggiornamento GPS in corso…"
                    isMockActive && !mockLabel.isNullOrBlank() -> mockLabel
                    isMockActive -> "Posizione personalizzata attiva"
                    timeStr != null -> "Aggiornato alle $timeStr • Tocca per mappa"
                    else -> "GPS rilevato • Tocca per aprire mappa"
                }
                views.setTextViewText(R.id.widget_location_subtitle, subtitle)
            } else {
                views.setTextViewText(
                    R.id.widget_coordinates_text,
                    context.getString(R.string.widget_coords_placeholder)
                )
                val waitingText = when {
                    isRefreshing -> "Ricerca posizione GPS…"
                    !hasLocationPermission -> "Permesso GPS richiesto • Tocca per abilitare"
                    else -> context.getString(R.string.widget_waiting_gps)
                }
                views.setTextViewText(R.id.widget_location_subtitle, waitingText)
            }

            // Quick Capture button -> opens MainActivity directly on Camera screen
            val cameraIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_WIDGET_OPEN_CAMERA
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
                action = ACTION_WIDGET_OPEN_MAP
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
            views.setOnClickPendingIntent(R.id.widget_root, mapPendingIntent)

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
