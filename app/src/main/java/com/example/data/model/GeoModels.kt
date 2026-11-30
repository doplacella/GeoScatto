package com.example.data.model

import android.net.Uri
import java.util.Locale

data class GeoPoint(
    val latitude: Double,
    val longitude: Double
) {
    fun formatCoordinates(): String = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
    fun formatLat(): String = String.format(Locale.US, "%.6f° %s", kotlin.math.abs(latitude), if (latitude >= 0) "N" else "S")
    fun formatLon(): String = String.format(Locale.US, "%.6f° %s", kotlin.math.abs(longitude), if (longitude >= 0) "E" else "W")
}

enum class ShortbreadStyle(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val styleUrl: String
) {
    COLORFUL(
        id = "colorful",
        displayName = "Shortbread Colorful",
        subtitle = "Cartografia OSM completa a colori",
        styleUrl = "https://tiles.versatiles.org/assets/styles/colorful/style.json"
    ),
    NEUTRINO(
        id = "neutrino",
        displayName = "Shortbread Neutrino",
        subtitle = "Mappa chiara minimalista",
        styleUrl = "https://tiles.versatiles.org/assets/styles/neutrino/style.json"
    ),
    GRAYBEARD(
        id = "graybeard",
        displayName = "Shortbread Graybeard",
        subtitle = "Toni neutri ad alto contrasto",
        styleUrl = "https://tiles.versatiles.org/assets/styles/graybeard/style.json"
    );

    companion object {
        fun fromId(id: String?): ShortbreadStyle = entries.firstOrNull { it.id == id } ?: COLORFUL
    }
}

data class SearchSuggestion(
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val isCoordinateMatch: Boolean = false
)

data class PhotoExifMetadata(
    val latitude: Double?,
    val longitude: Double?,
    val dateTimeOriginal: String?,
    val dateTimeDigitized: String?,
    val dateTime: String?,
    val gpsDateStamp: String?,
    val gpsTimeStamp: String?,
    val makeModel: String?,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val userComment: String?
)

data class DevicePhotoItem(
    val uriString: String,
    val fileName: String,
    val latitude: Double?,
    val longitude: Double?,
    val locationLabel: String?,
    val capturedAtMillis: Long,
    val notes: String,
    val cameraMakeModel: String,
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long
) {
    val uri: Uri get() = Uri.parse(uriString)
    val hasGps: Boolean get() = latitude != null && longitude != null
}

enum class GalleryFilter {
    ALL,
    WITH_GPS
}

enum class BannerStyle(
    val id: String,
    val displayName: String,
    val description: String
) {
    COMPLETE(
        id = "complete",
        displayName = "Banner completo",
        description = "Mappa, indirizzo, coordinate e data"
    ),
    SIMPLE(
        id = "simple",
        displayName = "Banner semplice",
        description = "Indirizzo, coordinate e data"
    ),
    MINIMAL(
        id = "minimal",
        displayName = "Banner minimale",
        description = "Coordinate e data"
    );

    companion object {
        fun fromId(id: String?): BannerStyle = entries.firstOrNull { it.id == id } ?: COMPLETE
    }
}

enum class DriveBackupFrequency(
    val id: String,
    val label: String,
    val intervalHours: Long
) {
    IMMEDIATE_AND_DAILY(
        id = "immediate_daily",
        label = "Automatico (subito + ogni giorno)",
        intervalHours = 24L
    ),
    EVERY_6_HOURS(
        id = "every_6h",
        label = "Ogni 6 ore",
        intervalHours = 6L
    ),
    DAILY(
        id = "daily",
        label = "Giornaliero",
        intervalHours = 24L
    );

    companion object {
        fun fromId(id: String?): DriveBackupFrequency =
            entries.firstOrNull { it.id == id } ?: IMMEDIATE_AND_DAILY
    }
}
