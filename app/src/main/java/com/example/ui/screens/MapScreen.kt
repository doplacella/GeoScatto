package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.DevicePhotoItem
import com.example.data.model.GeoPoint
import com.example.ui.GeoScattoViewModel
import com.example.ui.components.GeoScattoSettingsHost
import com.example.ui.components.LocationModeSegmentedControl
import com.example.ui.components.ManualCoordinateDialog
import com.example.ui.components.ShortbreadStyleDialog
import com.example.ui.components.formatReadableDateTime
import com.example.ui.theme.MonoCoordinateStyle
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val SRC_REAL = "src-real-gps"
private const val SRC_MOCK = "src-mock-gps"
private const val SRC_PHOTOS = "src-captured-photos"

private const val LYR_REAL_HALO = "lyr-real-halo"
private const val LYR_REAL_DOT = "lyr-real-dot"
private const val LYR_MOCK_HALO = "lyr-mock-halo"
private const val LYR_MOCK_DOT = "lyr-mock-dot"
private const val LYR_PHOTOS_DOT = "lyr-photos-dot"

@Composable
fun MapScreen(
    viewModel: GeoScattoViewModel,
    onNavigateToCamera: () -> Unit,
    onOpenPhotoDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current

    val locationState by viewModel.locationState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val cameraTarget by viewModel.cameraTarget.collectAsStateWithLifecycle()
    val photos by viewModel.allPhotos.collectAsStateWithLifecycle()

    var showManualCoordDialog by remember { mutableStateOf(false) }
    var showStyleDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var selectedMapPhoto by remember { mutableStateOf<DevicePhotoItem?>(null) }
    var hasCenteredInitial by remember { mutableStateOf(false) }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var activeStyleId by remember { mutableStateOf<String?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (fineGranted || coarseGranted) {
            viewModel.onLocationPermissionResult(true)
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val mapView = remember {
        MapView(context).apply { onCreate(null) }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapLibreMap, locationState.mapStyle) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val targetStyle = locationState.mapStyle
        if (activeStyleId == targetStyle.id && loadedStyle?.isFullyLoaded == true) return@LaunchedEffect

        map.setStyle(Style.Builder().fromUri(targetStyle.styleUrl)) { style ->
            activeStyleId = targetStyle.id
            loadedStyle = style
            ensureMarkerLayers(style)
            syncMapSources(style, locationState.realPoint, locationState.mockPoint, photos)
        }
    }

    LaunchedEffect(loadedStyle, locationState.realPoint, locationState.mockPoint, photos) {
        val style = loadedStyle ?: return@LaunchedEffect
        if (style.isFullyLoaded) {
            syncMapSources(style, locationState.realPoint, locationState.mockPoint, photos)
        }
    }

    LaunchedEffect(mapLibreMap, locationState.realPoint, locationState.mockPoint) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!hasCenteredInitial) {
            val target = locationState.activeCapturePoint ?: locationState.realPoint
            if (target != null) {
                hasCenteredInitial = true
                map.animateCamera(
                    CameraUpdateFactory.newLatLngZoom(LatLng(target.latitude, target.longitude), 15.0),
                    700
                )
            }
        }
    }

    LaunchedEffect(mapLibreMap, cameraTarget) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val target = cameraTarget ?: return@LaunchedEffect
        map.animateCamera(
            CameraUpdateFactory.newLatLngZoom(
                LatLng(target.point.latitude, target.point.longitude),
                target.zoom
            ),
            850
        )
        viewModel.consumeCameraTarget()
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                mapView.apply {
                    getMapAsync { map ->
                        mapLibreMap = map
                        map.uiSettings.apply {
                            isCompassEnabled = true
                            isLogoEnabled = true
                            isAttributionEnabled = true
                            setCompassMargins(24, 240, 24, 24)
                        }
                        if (!hasCenteredInitial) {
                            val initial = locationState.activeCapturePoint ?: GeoPoint(41.9028, 12.4964)
                            map.cameraPosition = CameraPosition.Builder()
                                .target(LatLng(initial.latitude, initial.longitude))
                                .zoom(13.0)
                                .build()
                        }
                        map.addOnMapClickListener { latLng ->
                            focusManager.clearFocus()
                            val screenPoint = map.projection.toScreenLocation(latLng)
                            val hitPhotos = map.queryRenderedFeatures(screenPoint, LYR_PHOTOS_DOT)
                            val photoUri = hitPhotos.firstOrNull()
                                ?.takeIf { it.hasProperty("photoUri") }
                                ?.getStringProperty("photoUri")

                            if (photoUri != null) {
                                selectedMapPhoto = photos.firstOrNull { it.uriString == photoUri }
                            } else {
                                selectedMapPhoto = null
                                viewModel.setMockLocation(
                                    point = GeoPoint(latLng.latitude, latLng.longitude),
                                    customLabel = null,
                                    enableImmediately = true
                                )
                            }
                            true
                        }
                        map.addOnMapLongClickListener { latLng ->
                            selectedMapPhoto = null
                            viewModel.setMockLocation(
                                point = GeoPoint(latLng.latitude, latLng.longitude),
                                customLabel = null,
                                enableImmediately = true
                            )
                            true
                        }
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_shortbread_map")
        )

        // Top Search Bar + 3-dot Settings Button
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .widthIn(max = 600.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 6.dp,
                    tonalElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = searchState.query,
                        onValueChange = viewModel::onSearchQueryChanged,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.search_hint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = stringResource(R.string.search_submit),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            if (searchState.isSearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else if (searchState.query.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        viewModel.clearSearch()
                                        focusManager.clearFocus()
                                    },
                                    modifier = Modifier.testTag("clear_search_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_clear))
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                viewModel.submitSearch()
                                focusManager.clearFocus()
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("map_search_input")
                    )
                }

                Surface(
                    shape = CircleShape,
                    shadowElevation = 6.dp,
                    tonalElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                ) {
                    IconButton(
                        onClick = { showSettingsDialog = true },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("map_settings_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.settings_button_desc),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = searchState.suggestions.isNotEmpty() || searchState.errorMessage != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .heightIn(max = 260.dp),
                    shape = RoundedCornerShape(20.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)
                    )
                ) {
                    if (searchState.errorMessage != null && searchState.suggestions.isEmpty()) {
                        Text(
                            text = searchState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                            items(searchState.suggestions) { suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            focusManager.clearFocus()
                                            viewModel.selectSearchSuggestion(suggestion, setAsMock = true)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (suggestion.isCoordinateMatch) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (suggestion.isCoordinateMatch) {
                                                    Icons.Filled.PinDrop
                                                } else {
                                                    Icons.Filled.LocationOn
                                                },
                                                contentDescription = null,
                                                tint = if (suggestion.isCoordinateMatch) {
                                                    MaterialTheme.colorScheme.tertiary
                                                } else {
                                                    MaterialTheme.colorScheme.primary
                                                },
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = suggestion.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = suggestion.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Imposta",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                            }
                        }
                    }
                }
            }

            if (!locationState.hasLocationPermission) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f),
                    shadowElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.location_permission_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Attiva il GPS per mostrare la posizione reale.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.grant_permission))
                        }
                    }
                }
            }
        }

        // Grouped Right-side Map Tool Pill
        Surface(
            shape = RoundedCornerShape(22.dp),
            shadowElevation = 6.dp,
            tonalElevation = 4.dp,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(48.dp)
            ) {
                IconButton(
                    onClick = { showStyleDialog = true },
                    modifier = Modifier.testTag("map_style_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = stringResource(R.string.map_style_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                IconButton(
                    onClick = { showManualCoordDialog = true },
                    modifier = Modifier.testTag("manual_coords_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.EditLocationAlt,
                        contentDescription = "Inserisci coordinate manuali",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                IconButton(
                    onClick = {
                        viewModel.refreshRealLocation()
                        locationState.realPoint?.let {
                            viewModel.centerCameraOn(it, zoom = 16.0)
                        } ?: viewModel.notifyMessage("Attesa segnale GPS reale…")
                    },
                    modifier = Modifier.testTag("center_real_gps_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = stringResource(R.string.center_real_gps),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
                if (locationState.mockPoint != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    IconButton(
                        onClick = {
                            locationState.mockPoint?.let {
                                viewModel.centerCameraOn(it, zoom = 16.0)
                            }
                        },
                        modifier = Modifier.testTag("center_mock_gps_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PinDrop,
                            contentDescription = stringResource(R.string.center_mock_gps),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        }

        // Bottom HUD + Selected Photo Mini Preview
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = selectedMapPhoto != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 }
            ) {
                selectedMapPhoto?.let { photo ->
                    Card(
                        onClick = { onOpenPhotoDetail(photo.uriString) },
                        shape = RoundedCornerShape(22.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = photo.uri,
                                contentDescription = photo.locationLabel ?: photo.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatReadableDateTime(photo.capturedAtMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = photo.locationLabel ?: photo.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (photo.latitude != null && photo.longitude != null) {
                                    Text(
                                        text = GeoPoint(photo.latitude, photo.longitude).formatCoordinates(),
                                        style = MonoCoordinateStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            IconButton(onClick = { selectedMapPhoto = null }) {
                                Icon(Icons.Filled.Close, contentDescription = "Chiudi anteprima")
                            }
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(26.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LocationModeSegmentedControl(
                        isMockActive = locationState.isMockActive,
                        onSelectMock = { viewModel.setUseMockLocation(it) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    val activePoint = locationState.activeCapturePoint
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (locationState.isMockActive) {
                                    locationState.mockLabel ?: "Posizione fittizia selezionata"
                                } else if (locationState.realPoint != null) {
                                    "Posizione reale (±${locationState.realAccuracyMeters?.toInt() ?: 0} m)"
                                } else {
                                    "In attesa di fix GPS (tocca mappa per impostare)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activePoint?.formatCoordinates() ?: "— , —",
                                style = MonoCoordinateStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Button(
                            onClick = onNavigateToCamera,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (locationState.isMockActive) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            ),
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("map_snap_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scatta qui")
                        }
                    }

                    if (locationState.realPoint != null && locationState.isMockActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Reale: ${locationState.realPoint?.formatCoordinates()}",
                                style = MonoCoordinateStyle,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showManualCoordDialog) {
        ManualCoordinateDialog(
            initialPoint = locationState.mockPoint ?: locationState.realPoint,
            onDismiss = { showManualCoordDialog = false },
            onConfirm = { point, label ->
                showManualCoordDialog = false
                viewModel.setMockLocation(point, label, enableImmediately = true)
                viewModel.centerCameraOn(point, zoom = 16.0)
            }
        )
    }

    if (showStyleDialog) {
        ShortbreadStyleDialog(
            currentStyle = locationState.mapStyle,
            onSelect = viewModel::setMapStyle,
            onDismiss = { showStyleDialog = false }
        )
    }

    GeoScattoSettingsHost(
        viewModel = viewModel,
        showDialog = showSettingsDialog,
        onDismiss = { showSettingsDialog = false },
        onOpenStylePicker = { showStyleDialog = true }
    )
}

private fun ensureMarkerLayers(style: Style) {
    if (style.getSource(SRC_PHOTOS) == null) style.addSource(GeoJsonSource(SRC_PHOTOS))
    if (style.getSource(SRC_REAL) == null) style.addSource(GeoJsonSource(SRC_REAL))
    if (style.getSource(SRC_MOCK) == null) style.addSource(GeoJsonSource(SRC_MOCK))

    if (style.getLayer(LYR_PHOTOS_DOT) == null) {
        style.addLayer(
            CircleLayer(LYR_PHOTOS_DOT, SRC_PHOTOS).withProperties(
                circleRadius(7f),
                circleColor("#0F5257"),
                circleStrokeWidth(2.2f),
                circleStrokeColor("#FFFFFF")
            )
        )
    }

    if (style.getLayer(LYR_REAL_HALO) == null) {
        style.addLayer(
            CircleLayer(LYR_REAL_HALO, SRC_REAL).withProperties(
                circleRadius(18f),
                circleColor("#2563EB"),
                circleOpacity(0.22f)
            )
        )
    }
    if (style.getLayer(LYR_REAL_DOT) == null) {
        style.addLayer(
            CircleLayer(LYR_REAL_DOT, SRC_REAL).withProperties(
                circleRadius(8f),
                circleColor("#1D4ED8"),
                circleStrokeWidth(2.8f),
                circleStrokeColor("#FFFFFF")
            )
        )
    }

    if (style.getLayer(LYR_MOCK_HALO) == null) {
        style.addLayer(
            CircleLayer(LYR_MOCK_HALO, SRC_MOCK).withProperties(
                circleRadius(20f),
                circleColor("#EA580C"),
                circleOpacity(0.24f)
            )
        )
    }
    if (style.getLayer(LYR_MOCK_DOT) == null) {
        style.addLayer(
            CircleLayer(LYR_MOCK_DOT, SRC_MOCK).withProperties(
                circleRadius(9f),
                circleColor("#D95D16"),
                circleStrokeWidth(3f),
                circleStrokeColor("#FFFFFF")
            )
        )
    }
}

private fun syncMapSources(
    style: Style,
    realPoint: GeoPoint?,
    mockPoint: GeoPoint?,
    photos: List<DevicePhotoItem>
) {
    val realCollection = if (realPoint != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(realPoint.longitude, realPoint.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
    style.getSourceAs<GeoJsonSource>(SRC_REAL)?.setGeoJson(realCollection)

    val mockCollection = if (mockPoint != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(mockPoint.longitude, mockPoint.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
    style.getSourceAs<GeoJsonSource>(SRC_MOCK)?.setGeoJson(mockCollection)

    val photoFeatures = photos.mapNotNull { photo ->
        val lat = photo.latitude ?: return@mapNotNull null
        val lon = photo.longitude ?: return@mapNotNull null
        Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply {
            addStringProperty("photoUri", photo.uriString)
        }
    }
    style.getSourceAs<GeoJsonSource>(SRC_PHOTOS)?.setGeoJson(
        FeatureCollection.fromFeatures(photoFeatures)
    )
}
