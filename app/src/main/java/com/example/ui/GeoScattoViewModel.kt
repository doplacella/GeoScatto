package com.example.ui

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.drive.DriveAuthOutcome
import com.example.data.drive.DriveBackupOutcome
import com.example.data.drive.DriveBackupScheduler
import com.example.data.local.GeoLocationPreferences
import com.example.data.location.DeviceLocationReading
import com.example.data.model.BannerStyle
import com.example.data.model.DevicePhotoItem
import com.example.data.model.DriveBackupFrequency
import com.example.data.model.GalleryFilter
import com.example.data.model.GeoPoint
import com.example.data.model.PhotoExifMetadata
import com.example.data.model.SearchSuggestion
import com.example.data.model.ShortbreadStyle
import com.example.widget.GeoScattoWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class LocationUiState(
    val hasLocationPermission: Boolean = false,
    val realPoint: GeoPoint? = null,
    val realAccuracyMeters: Float? = null,
    val mockPoint: GeoPoint? = null,
    val mockLabel: String? = null,
    val useMockLocation: Boolean = false,
    val mapStyle: ShortbreadStyle = ShortbreadStyle.COLORFUL,
    val photoBannerEnabled: Boolean = true,
    val bannerStyle: BannerStyle = BannerStyle.COMPLETE,
    val saveFolderName: String = "GeoScatto",
    val customTreeUri: String? = null,
    val activeFolderDisplay: String = "Pictures/GeoScatto",
    val driveAutoBackupEnabled: Boolean = false,
    val driveWifiOnly: Boolean = true,
    val driveBackupFrequency: DriveBackupFrequency = DriveBackupFrequency.IMMEDIATE_AND_DAILY,
    val driveLastBackupMillis: Long = 0L,
    val driveLastBackupStatus: String? = null
) {
    val isMockActive: Boolean
        get() = useMockLocation && mockPoint != null

    val activeCapturePoint: GeoPoint?
        get() = if (isMockActive) mockPoint else realPoint
}

data class SearchUiState(
    val query: String = "",
    val suggestions: List<SearchSuggestion> = emptyList(),
    val isSearching: Boolean = false,
    val errorMessage: String? = null
)

data class CameraTargetEvent(
    val point: GeoPoint,
    val zoom: Double = 15.5,
    val id: Long = System.nanoTime()
)

class GeoScattoViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val photoRepository = container.photoRepository
    private val geocodingRepository = container.geocodingRepository
    private val preferencesRepository = container.locationPreferencesRepository
    private val locationTracker = container.deviceLocationTracker
    private val driveBackupManager = container.googleDriveBackupManager

    private val _hasLocationPermission = MutableStateFlow(false)

    val locationState: StateFlow<LocationUiState> = combine(
        _hasLocationPermission,
        locationTracker.reading,
        preferencesRepository.preferencesFlow
    ) { hasPermission: Boolean, reading: DeviceLocationReading?, prefs: GeoLocationPreferences ->
        LocationUiState(
            hasLocationPermission = hasPermission,
            realPoint = reading?.point,
            realAccuracyMeters = reading?.accuracyMeters,
            mockPoint = prefs.mockPoint,
            mockLabel = prefs.mockLabel,
            useMockLocation = prefs.useMockLocation,
            mapStyle = prefs.mapStyle,
            photoBannerEnabled = prefs.photoBannerEnabled,
            bannerStyle = prefs.bannerStyle,
            saveFolderName = prefs.saveFolderName,
            customTreeUri = prefs.customTreeUri,
            activeFolderDisplay = prefs.activeFolderDisplay,
            driveAutoBackupEnabled = prefs.driveAutoBackupEnabled,
            driveWifiOnly = prefs.driveWifiOnly,
            driveBackupFrequency = prefs.driveBackupFrequency,
            driveLastBackupMillis = prefs.driveLastBackupMillis,
            driveLastBackupStatus = prefs.driveLastBackupStatus
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LocationUiState()
    )

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _cameraTarget = MutableStateFlow<CameraTargetEvent?>(null)
    val cameraTarget: StateFlow<CameraTargetEvent?> = _cameraTarget.asStateFlow()

    private val _devicePhotos = MutableStateFlow<List<DevicePhotoItem>>(emptyList())
    val allPhotos: StateFlow<List<DevicePhotoItem>> = _devicePhotos.asStateFlow()

    private val _isRefreshingPhotos = MutableStateFlow(false)
    val isRefreshingPhotos: StateFlow<Boolean> = _isRefreshingPhotos.asStateFlow()

    private val _isBackingUpDrive = MutableStateFlow(false)
    val isBackingUpDrive: StateFlow<Boolean> = _isBackingUpDrive.asStateFlow()

    private val _driveAuthConsentPending = MutableSharedFlow<PendingIntent>(extraBufferCapacity = 2)
    val driveAuthConsentPending: SharedFlow<PendingIntent> = _driveAuthConsentPending.asSharedFlow()

    private val _galleryFilter = MutableStateFlow(GalleryFilter.ALL)
    val galleryFilter: StateFlow<GalleryFilter> = _galleryFilter.asStateFlow()

    private val _galleryQuery = MutableStateFlow("")
    val galleryQuery: StateFlow<String> = _galleryQuery.asStateFlow()

    val filteredPhotos: StateFlow<List<DevicePhotoItem>> = combine(
        allPhotos,
        _galleryFilter,
        _galleryQuery
    ) { photos, filter, query ->
        val trimmed = query.trim().lowercase()
        photos.filter { photo ->
            val matchesFilter = when (filter) {
                GalleryFilter.ALL -> true
                GalleryFilter.WITH_GPS -> photo.hasGps
            }
            val matchesQuery = if (trimmed.isEmpty()) {
                true
            } else {
                val coordsMatch = if (photo.latitude != null && photo.longitude != null) {
                    GeoPoint(photo.latitude, photo.longitude).formatCoordinates().contains(trimmed)
                } else {
                    false
                }
                (photo.locationLabel?.lowercase()?.contains(trimmed) == true) ||
                    photo.notes.lowercase().contains(trimmed) ||
                    photo.fileName.lowercase().contains(trimmed) ||
                    coordsMatch
            }
            matchesFilter && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _liveExif = MutableStateFlow<PhotoExifMetadata?>(null)
    val liveExif: StateFlow<PhotoExifMetadata?> = _liveExif.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesRepository.preferencesFlow
                .map { it.saveFolderName to it.customTreeUri }
                .distinctUntilChanged()
                .collect { (folder, treeUri) ->
                    loadPhotosFor(folder, treeUri)
                }
        }
        viewModelScope.launch {
            var isFirstEmission = true
            preferencesRepository.preferencesFlow
                .map { Triple(it.driveAutoBackupEnabled, it.driveWifiOnly, it.driveBackupFrequency) }
                .distinctUntilChanged()
                .collect { (enabled, wifiOnly, freq) ->
                    DriveBackupScheduler.syncPeriodicSchedule(
                        context = container.application,
                        enabled = enabled,
                        wifiOnly = wifiOnly,
                        frequency = freq,
                        forceUpdate = !isFirstEmission
                    )
                    isFirstEmission = false
                }
        }
    }

    fun refreshDevicePhotos() {
        val state = locationState.value
        viewModelScope.launch {
            loadPhotosFor(state.saveFolderName, state.customTreeUri)
        }
    }

    private suspend fun loadPhotosFor(folderName: String, customTreeUri: String?) {
        _isRefreshingPhotos.value = true
        runCatching {
            photoRepository.loadPhotosFromDevice(folderName, customTreeUri)
        }.onSuccess { items ->
            _devicePhotos.value = items
        }
        _isRefreshingPhotos.value = false
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted
        if (granted) {
            locationTracker.startTracking()
        }
    }

    fun refreshRealLocation() {
        if (_hasLocationPermission.value) {
            locationTracker.refreshOnce()
        }
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchState.value = _searchState.value.copy(query = newQuery, errorMessage = null)
        searchJob?.cancel()
        if (newQuery.trim().length < 2) {
            _searchState.value = _searchState.value.copy(suggestions = emptyList(), isSearching = false)
            return
        }
        searchJob = viewModelScope.launch {
            delay(380)
            executeSearch(newQuery)
        }
    }

    fun submitSearch() {
        searchJob?.cancel()
        val query = _searchState.value.query
        if (query.isBlank()) return
        viewModelScope.launch {
            executeSearch(query)
        }
    }

    private suspend fun executeSearch(query: String) {
        _searchState.value = _searchState.value.copy(isSearching = true, errorMessage = null)
        geocodingRepository.searchAddressOrCoordinates(query)
            .onSuccess { list ->
                _searchState.value = _searchState.value.copy(
                    suggestions = list,
                    isSearching = false,
                    errorMessage = if (list.isEmpty()) "Nessun risultato trovato" else null
                )
            }
            .onFailure { err ->
                _searchState.value = _searchState.value.copy(
                    suggestions = emptyList(),
                    isSearching = false,
                    errorMessage = "Ricerca non riuscita: ${err.localizedMessage ?: "errore di rete"}"
                )
            }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _searchState.value = SearchUiState()
    }

    fun selectSearchSuggestion(suggestion: SearchSuggestion, setAsMock: Boolean = true) {
        val point = GeoPoint(suggestion.latitude, suggestion.longitude)
        _searchState.value = _searchState.value.copy(suggestions = emptyList(), isSearching = false)
        _cameraTarget.value = CameraTargetEvent(point, zoom = 16.0)
        if (setAsMock) {
            setMockLocation(point, suggestion.title, enableImmediately = true)
        }
    }

    fun setMockLocation(point: GeoPoint, customLabel: String? = null, enableImmediately: Boolean = true) {
        viewModelScope.launch {
            preferencesRepository.setMockLocation(point, customLabel, enableImmediately)
            GeoScattoWidgetProvider.notifyWidgetsUpdated(container.application)
            if (customLabel == null) {
                val resolved = geocodingRepository.reverseGeocode(point)
                if (!resolved.isNullOrBlank()) {
                    preferencesRepository.setMockLocation(point, resolved, enableImmediately)
                    GeoScattoWidgetProvider.notifyWidgetsUpdated(container.application)
                }
            }
            _messages.emit("Posizione personalizzata impostata: ${point.formatCoordinates()}")
        }
    }

    fun setUseMockLocation(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && locationState.value.mockPoint == null) {
                val seed = locationState.value.realPoint ?: GeoPoint(41.9028, 12.4964)
                preferencesRepository.setMockLocation(seed, "Posizione personalizzata", enableImmediately = true)
            } else {
                preferencesRepository.setUseMockLocation(enabled)
            }
            GeoScattoWidgetProvider.notifyWidgetsUpdated(container.application)
        }
    }

    fun setMapStyle(style: ShortbreadStyle) {
        viewModelScope.launch {
            preferencesRepository.setMapStyle(style)
        }
    }

    fun setPhotoBannerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPhotoBannerEnabled(enabled)
            _messages.emit(
                if (enabled) "Banner posizione + GPS sulle foto attivato"
                else "Banner posizione sulle foto disattivato"
            )
        }
    }

    fun setBannerStyle(style: BannerStyle) {
        viewModelScope.launch {
            preferencesRepository.setBannerStyle(style)
            _messages.emit("${style.displayName} selezionato")
        }
    }

    fun setSaveFolderName(folderName: String) {
        viewModelScope.launch {
            preferencesRepository.setSaveFolderName(folderName)
            val clean = folderName.trim().replace(Regex("""[\\/:*?"<>|]"""), "").ifBlank { "GeoScatto" }
            _messages.emit("Cartella di salvataggio impostata: Pictures/$clean")
        }
    }

    fun setCustomFolderTree(treeUri: Uri) {
        viewModelScope.launch {
            val resolver = container.application.contentResolver
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { resolver.takePersistableUriPermission(treeUri, flags) }

            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val friendlyName = docId
                ?.substringAfter(':', docId)
                ?.trim('/')
                ?.ifBlank { null }
                ?: treeUri.lastPathSegment?.substringAfter(':', "Cartella personalizzata")
                ?: "Cartella personalizzata"

            preferencesRepository.setCustomFolderTree(treeUri.toString(), friendlyName)
            _messages.emit("Cartella selezionata: $friendlyName")
        }
    }

    fun onToggleDriveAutoBackup(enabled: Boolean, activity: Activity? = null) {
        viewModelScope.launch {
            if (!enabled) {
                preferencesRepository.setDriveAutoBackupEnabled(false)
                _messages.emit("Backup automatico Google Drive disattivato")
                return@launch
            }

            when (val auth = driveBackupManager.authorizeDrive(activity)) {
                is DriveAuthOutcome.Authorized -> {
                    preferencesRepository.setDriveAutoBackupEnabled(true)
                    _messages.emit("Backup automatico su Google Drive attivato")
                    runDriveBackupNow(initialAccessToken = auth.accessToken, activity = activity)
                }
                is DriveAuthOutcome.NeedsUserConsent -> {
                    _driveAuthConsentPending.emit(auth.pendingIntent)
                }
                is DriveAuthOutcome.Error -> {
                    preferencesRepository.setDriveAutoBackupEnabled(false)
                    preferencesRepository.recordDriveBackupResult(
                        timestampMillis = null,
                        uploadedCount = null,
                        statusMessage = auth.message
                    )
                    _messages.emit(auth.message)
                }
            }
        }
    }

    fun onDriveAuthorizationResult(
        data: Intent?,
        resultCode: Int = Activity.RESULT_OK,
        activity: Activity? = null
    ) {
        viewModelScope.launch {
            when (val outcome = driveBackupManager.extractAuthorizationOutcome(data, resultCode, activity)) {
                is DriveAuthOutcome.Authorized -> {
                    preferencesRepository.setDriveAutoBackupEnabled(true)
                    _messages.emit("Google Drive collegato! Avvio del backup…")
                    runDriveBackupNow(initialAccessToken = outcome.accessToken, activity = activity)
                }
                is DriveAuthOutcome.NeedsUserConsent -> {
                    _driveAuthConsentPending.emit(outcome.pendingIntent)
                }
                is DriveAuthOutcome.Error -> {
                    preferencesRepository.setDriveAutoBackupEnabled(false)
                    preferencesRepository.recordDriveBackupResult(
                        timestampMillis = null,
                        uploadedCount = null,
                        statusMessage = outcome.message
                    )
                    _messages.emit(outcome.message)
                }
            }
        }
    }

    fun setDriveWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDriveWifiOnly(wifiOnly)
        }
    }

    fun setDriveBackupFrequency(frequency: DriveBackupFrequency) {
        viewModelScope.launch {
            preferencesRepository.setDriveBackupFrequency(frequency)
        }
    }

    fun runDriveBackupNow(initialAccessToken: String? = null, activity: Activity? = null) {
        if (_isBackingUpDrive.value) return
        viewModelScope.launch {
            _isBackingUpDrive.value = true
            try {
                val state = locationState.value
                when (
                    val outcome = driveBackupManager.backupDevicePhotos(
                        saveFolderName = state.saveFolderName,
                        customTreeUri = state.customTreeUri,
                        activity = activity,
                        preauthorizedAccessToken = initialAccessToken
                    )
                ) {
                    is DriveBackupOutcome.Success -> {
                        val status = when {
                            outcome.totalCount == 0 -> "Nessuna foto da salvare"
                            outcome.uploadedCount == 0 -> "Tutte le ${outcome.totalCount} foto già sincronizzate"
                            else -> "Caricate ${outcome.uploadedCount} foto su Drive (${outcome.totalCount} totali)"
                        }
                        preferencesRepository.recordDriveBackupResult(
                            timestampMillis = System.currentTimeMillis(),
                            uploadedCount = outcome.uploadedCount,
                            statusMessage = status
                        )
                        _messages.emit(status)
                    }
                    is DriveBackupOutcome.AuthRequired -> {
                        preferencesRepository.recordDriveBackupResult(
                            timestampMillis = null,
                            uploadedCount = null,
                            statusMessage = "Autorizzazione Google Drive richiesta"
                        )
                        when (val auth = driveBackupManager.authorizeDrive(activity)) {
                            is DriveAuthOutcome.NeedsUserConsent -> _driveAuthConsentPending.emit(auth.pendingIntent)
                            is DriveAuthOutcome.Error -> {
                                preferencesRepository.recordDriveBackupResult(
                                    timestampMillis = null,
                                    uploadedCount = null,
                                    statusMessage = auth.message
                                )
                                _messages.emit(auth.message)
                            }
                            is DriveAuthOutcome.Authorized -> {
                                val retry = driveBackupManager.backupDevicePhotos(
                                    saveFolderName = state.saveFolderName,
                                    customTreeUri = state.customTreeUri,
                                    activity = activity,
                                    preauthorizedAccessToken = auth.accessToken
                                )
                                if (retry is DriveBackupOutcome.Success) {
                                    val status = when {
                                        retry.totalCount == 0 -> "Nessuna foto da salvare"
                                        retry.uploadedCount == 0 -> "Tutte le ${retry.totalCount} foto già sincronizzate"
                                        else -> "Caricate ${retry.uploadedCount} foto su Drive (${retry.totalCount} totali)"
                                    }
                                    preferencesRepository.recordDriveBackupResult(
                                        timestampMillis = System.currentTimeMillis(),
                                        uploadedCount = retry.uploadedCount,
                                        statusMessage = status
                                    )
                                    _messages.emit(status)
                                } else if (retry is DriveBackupOutcome.Failed) {
                                    preferencesRepository.recordDriveBackupResult(null, null, retry.message)
                                    _messages.emit(retry.message)
                                }
                            }
                        }
                    }
                    is DriveBackupOutcome.Failed -> {
                        preferencesRepository.recordDriveBackupResult(
                            timestampMillis = null,
                            uploadedCount = null,
                            statusMessage = outcome.message
                        )
                        _messages.emit(outcome.message)
                    }
                }
            } finally {
                _isBackingUpDrive.value = false
            }
        }
    }

    private fun triggerImmediateDriveBackupIfEligible() {
        val state = locationState.value
        if (state.driveAutoBackupEnabled &&
            state.driveBackupFrequency == DriveBackupFrequency.IMMEDIATE_AND_DAILY
        ) {
            DriveBackupScheduler.enqueueImmediateBackup(
                context = container.application,
                wifiOnly = state.driveWifiOnly
            )
        }
    }

    fun centerCameraOn(point: GeoPoint, zoom: Double = 15.5) {
        _cameraTarget.value = CameraTargetEvent(point, zoom)
    }

    fun consumeCameraTarget() {
        _cameraTarget.value = null
    }

    fun createCaptureTempFile(): File = photoRepository.createTempCacheFile()

    fun saveCapturedPhoto(
        file: File,
        onSaved: (DevicePhotoItem) -> Unit = {}
    ) {
        viewModelScope.launch {
            val state = locationState.value
            val isMock = state.isMockActive
            val targetPoint = state.activeCapturePoint ?: GeoPoint(41.9028, 12.4964)
            val label = if (isMock) {
                state.mockLabel
            } else {
                geocodingRepository.reverseGeocode(targetPoint)
            }

            runCatching {
                photoRepository.saveCapturedPhotoToDevice(
                    tempFile = file,
                    latitude = targetPoint.latitude,
                    longitude = targetPoint.longitude,
                    locationLabel = label,
                    capturedAtMillis = System.currentTimeMillis(),
                    applyBanner = state.photoBannerEnabled,
                    bannerStyle = state.bannerStyle,
                    saveFolderName = state.saveFolderName,
                    customTreeUri = state.customTreeUri
                )
            }.onSuccess { saved ->
                _devicePhotos.value = listOf(saved) + _devicePhotos.value.filterNot { it.uriString == saved.uriString }
                triggerImmediateDriveBackupIfEligible()
                _messages.emit("Scatto salvato in ${state.activeFolderDisplay}")
                onSaved(saved)
            }.onFailure { err ->
                _messages.emit("Errore salvataggio: ${err.localizedMessage ?: "permesso negato"}")
            }
        }
    }

    fun importPhotoFromPicker(uri: Uri, onImported: (DevicePhotoItem) -> Unit = {}) {
        viewModelScope.launch {
            val state = locationState.value
            val active = state.activeCapturePoint
            val isMock = state.isMockActive
            val label = if (isMock) state.mockLabel else active?.let { geocodingRepository.reverseGeocode(it) }

            runCatching {
                photoRepository.importPhotoToDeviceFolder(
                    sourceUri = uri,
                    activeLatitude = active?.latitude,
                    activeLongitude = active?.longitude,
                    locationLabel = label,
                    applyBanner = state.photoBannerEnabled,
                    bannerStyle = state.bannerStyle,
                    saveFolderName = state.saveFolderName,
                    customTreeUri = state.customTreeUri,
                    resolveAddress = { lat, lon ->
                        geocodingRepository.reverseGeocode(GeoPoint(lat, lon))
                    }
                )
            }.onSuccess { saved ->
                _devicePhotos.value = listOf(saved) + _devicePhotos.value.filterNot { it.uriString == saved.uriString }
                triggerImmediateDriveBackupIfEligible()
                _messages.emit("Foto copiata in ${state.activeFolderDisplay}")
                onImported(saved)
            }.onFailure { err ->
                _messages.emit("Errore importazione: ${err.localizedMessage ?: "sconosciuto"}")
            }
        }
    }

    fun setGalleryFilter(filter: GalleryFilter) {
        _galleryFilter.value = filter
    }

    fun setGalleryQuery(query: String) {
        _galleryQuery.value = query
    }

    fun loadLiveExif(photoUriString: String, fileSizeBytes: Long = 0L) {
        viewModelScope.launch {
            _liveExif.value = photoRepository.readLiveExif(Uri.parse(photoUriString), fileSizeBytes)
        }
    }

    fun updatePhotoMetadata(
        photoUriString: String,
        latitude: Double,
        longitude: Double,
        locationLabel: String?,
        capturedAtMillis: Long,
        notes: String
    ) {
        viewModelScope.launch {
            val resolvedNote = notes.ifBlank {
                locationLabel?.takeIf { it.isNotBlank() }
                    ?: geocodingRepository.reverseGeocode(GeoPoint(latitude, longitude)).orEmpty()
            }
            val uri = Uri.parse(photoUriString)
            val updatedExif = photoRepository.updatePhotoMetadata(
                photoUri = uri,
                newLatitude = latitude,
                newLongitude = longitude,
                newCapturedAtMillis = capturedAtMillis,
                newNotes = resolvedNote
            )
            _liveExif.value = updatedExif
            _devicePhotos.value = _devicePhotos.value.map { item ->
                if (item.uriString == photoUriString) {
                    item.copy(
                        latitude = latitude,
                        longitude = longitude,
                        locationLabel = resolvedNote.takeIf { it.isNotBlank() } ?: item.locationLabel,
                        capturedAtMillis = capturedAtMillis,
                        notes = resolvedNote
                    )
                } else {
                    item
                }
            }
            triggerImmediateDriveBackupIfEligible()
            _messages.emit("Metadati EXIF aggiornati sul file del dispositivo")
        }
    }

    fun deletePhoto(photo: DevicePhotoItem, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val isCustomTree = DocumentsContract.isDocumentUri(container.application, photo.uri)
            val deleted = photoRepository.deletePhoto(photo.uri, isCustomTree)
            if (deleted) {
                _devicePhotos.value = _devicePhotos.value.filterNot { it.uriString == photo.uriString }
                _messages.emit("Foto eliminata dal dispositivo")
                onDeleted()
            } else {
                _messages.emit("Impossibile eliminare il file dal dispositivo")
            }
        }
    }

    fun notifyMessage(msg: String) {
        viewModelScope.launch { _messages.emit(msg) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GeoScattoViewModel(container) as T
        }
    }
}
