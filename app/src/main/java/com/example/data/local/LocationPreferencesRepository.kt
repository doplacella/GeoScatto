package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.BannerStyle
import com.example.data.model.DriveBackupFrequency
import com.example.data.model.GeoPoint
import com.example.data.model.ShortbreadStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.geoPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "geoscatto_prefs"
)

data class GeoLocationPreferences(
    val useMockLocation: Boolean = false,
    val mockPoint: GeoPoint? = null,
    val mockLabel: String? = null,
    val mapStyle: ShortbreadStyle = ShortbreadStyle.COLORFUL,
    val photoBannerEnabled: Boolean = true,
    val bannerStyle: BannerStyle = BannerStyle.COMPLETE,
    val saveFolderName: String = "GeoScatto",
    val customTreeUri: String? = null,
    val customTreeLabel: String? = null,
    val lastRealPoint: GeoPoint? = null,
    val lastRealTimestampMillis: Long = 0L,
    val driveAutoBackupEnabled: Boolean = false,
    val driveWifiOnly: Boolean = true,
    val driveBackupFrequency: DriveBackupFrequency = DriveBackupFrequency.IMMEDIATE_AND_DAILY,
    val driveLastBackupMillis: Long = 0L,
    val driveLastBackupCount: Int = 0,
    val driveLastBackupStatus: String? = null
) {
    val activeFolderDisplay: String
        get() = customTreeLabel?.takeIf { it.isNotBlank() } ?: "Pictures/$saveFolderName"
}

class LocationPreferencesRepository(private val context: Context) {
    private object Keys {
        val USE_MOCK = booleanPreferencesKey("use_mock_location")
        val MOCK_LAT = doublePreferencesKey("mock_lat")
        val MOCK_LON = doublePreferencesKey("mock_lon")
        val MOCK_LABEL = stringPreferencesKey("mock_label")
        val MAP_STYLE = stringPreferencesKey("map_style")
        val PHOTO_BANNER_ENABLED = booleanPreferencesKey("photo_banner_enabled")
        val BANNER_STYLE = stringPreferencesKey("banner_style")
        val SAVE_FOLDER_NAME = stringPreferencesKey("save_folder_name")
        val CUSTOM_TREE_URI = stringPreferencesKey("custom_tree_uri")
        val CUSTOM_TREE_LABEL = stringPreferencesKey("custom_tree_label")
        val LAST_REAL_LAT = doublePreferencesKey("last_real_lat")
        val LAST_REAL_LON = doublePreferencesKey("last_real_lon")
        val LAST_REAL_TIME = longPreferencesKey("last_real_time")
        val DRIVE_AUTO_BACKUP = booleanPreferencesKey("drive_auto_backup")
        val DRIVE_WIFI_ONLY = booleanPreferencesKey("drive_wifi_only")
        val DRIVE_FREQUENCY = stringPreferencesKey("drive_frequency")
        val DRIVE_LAST_TIME = longPreferencesKey("drive_last_time")
        val DRIVE_LAST_COUNT = androidx.datastore.preferences.core.intPreferencesKey("drive_last_count")
        val DRIVE_LAST_STATUS = stringPreferencesKey("drive_last_status")
    }

    val preferencesFlow: Flow<GeoLocationPreferences> = context.geoPreferencesDataStore.data.map { prefs ->
        val mockLat = prefs[Keys.MOCK_LAT]
        val mockLon = prefs[Keys.MOCK_LON]
        val mockPoint = if (mockLat != null && mockLon != null) GeoPoint(mockLat, mockLon) else null

        val realLat = prefs[Keys.LAST_REAL_LAT]
        val realLon = prefs[Keys.LAST_REAL_LON]
        val realPoint = if (realLat != null && realLon != null) GeoPoint(realLat, realLon) else null

        val rawFolder = prefs[Keys.SAVE_FOLDER_NAME]?.trim().orEmpty().ifEmpty { "GeoScatto" }

        GeoLocationPreferences(
            useMockLocation = prefs[Keys.USE_MOCK] ?: false,
            mockPoint = mockPoint,
            mockLabel = prefs[Keys.MOCK_LABEL],
            mapStyle = ShortbreadStyle.fromId(prefs[Keys.MAP_STYLE]),
            photoBannerEnabled = prefs[Keys.PHOTO_BANNER_ENABLED] ?: true,
            bannerStyle = BannerStyle.fromId(prefs[Keys.BANNER_STYLE]),
            saveFolderName = rawFolder,
            customTreeUri = prefs[Keys.CUSTOM_TREE_URI],
            customTreeLabel = prefs[Keys.CUSTOM_TREE_LABEL],
            lastRealPoint = realPoint,
            lastRealTimestampMillis = prefs[Keys.LAST_REAL_TIME] ?: 0L,
            driveAutoBackupEnabled = prefs[Keys.DRIVE_AUTO_BACKUP] ?: false,
            driveWifiOnly = prefs[Keys.DRIVE_WIFI_ONLY] ?: true,
            driveBackupFrequency = DriveBackupFrequency.fromId(prefs[Keys.DRIVE_FREQUENCY]),
            driveLastBackupMillis = prefs[Keys.DRIVE_LAST_TIME] ?: 0L,
            driveLastBackupCount = prefs[Keys.DRIVE_LAST_COUNT] ?: 0,
            driveLastBackupStatus = prefs[Keys.DRIVE_LAST_STATUS]
        )
    }

    suspend fun setMockLocation(point: GeoPoint, label: String?, enableImmediately: Boolean = true) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.MOCK_LAT] = point.latitude
            prefs[Keys.MOCK_LON] = point.longitude
            if (label != null) {
                prefs[Keys.MOCK_LABEL] = label
            } else {
                prefs.remove(Keys.MOCK_LABEL)
            }
            if (enableImmediately) {
                prefs[Keys.USE_MOCK] = true
            }
        }
    }

    suspend fun setLastRealLocation(point: GeoPoint, timestampMillis: Long) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.LAST_REAL_LAT] = point.latitude
            prefs[Keys.LAST_REAL_LON] = point.longitude
            prefs[Keys.LAST_REAL_TIME] = timestampMillis
        }
    }

    suspend fun setUseMockLocation(enabled: Boolean) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.USE_MOCK] = enabled
        }
    }

    suspend fun setMapStyle(style: ShortbreadStyle) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.MAP_STYLE] = style.id
        }
    }

    suspend fun setPhotoBannerEnabled(enabled: Boolean) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.PHOTO_BANNER_ENABLED] = enabled
        }
    }

    suspend fun setBannerStyle(style: BannerStyle) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.BANNER_STYLE] = style.id
        }
    }

    suspend fun setSaveFolderName(folderName: String) {
        val sanitized = folderName.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "")
            .ifBlank { "GeoScatto" }
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.SAVE_FOLDER_NAME] = sanitized
            prefs.remove(Keys.CUSTOM_TREE_URI)
            prefs.remove(Keys.CUSTOM_TREE_LABEL)
        }
    }

    suspend fun setCustomFolderTree(treeUri: String, displayLabel: String) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_TREE_URI] = treeUri
            prefs[Keys.CUSTOM_TREE_LABEL] = displayLabel
        }
    }

    suspend fun setDriveAutoBackupEnabled(enabled: Boolean) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.DRIVE_AUTO_BACKUP] = enabled
        }
    }

    suspend fun setDriveWifiOnly(wifiOnly: Boolean) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.DRIVE_WIFI_ONLY] = wifiOnly
        }
    }

    suspend fun setDriveBackupFrequency(frequency: DriveBackupFrequency) {
        context.geoPreferencesDataStore.edit { prefs ->
            prefs[Keys.DRIVE_FREQUENCY] = frequency.id
        }
    }

    suspend fun recordDriveBackupResult(
        timestampMillis: Long?,
        uploadedCount: Int?,
        statusMessage: String
    ) {
        context.geoPreferencesDataStore.edit { prefs ->
            if (timestampMillis != null) {
                prefs[Keys.DRIVE_LAST_TIME] = timestampMillis
            }
            if (uploadedCount != null) {
                prefs[Keys.DRIVE_LAST_COUNT] = uploadedCount
            }
            prefs[Keys.DRIVE_LAST_STATUS] = statusMessage
        }
    }
}
