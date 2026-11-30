package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.GeoPoint
import com.example.ui.GeoScattoViewModel
import com.example.ui.components.formatFileSize
import com.example.ui.components.formatReadableDateTime
import com.example.ui.theme.MonoCoordinateStyle
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PhotoDetailScreen(
    photoUriString: String,
    viewModel: GeoScattoViewModel,
    onBack: () -> Unit,
    onShowOnMap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val photo = remember(allPhotos, photoUriString) {
        allPhotos.firstOrNull { it.uriString == photoUriString }
    }
    val liveExif by viewModel.liveExif.collectAsStateWithLifecycle()
    val locationState by viewModel.locationState.collectAsStateWithLifecycle()

    LaunchedEffect(photoUriString) {
        viewModel.loadLiveExif(photoUriString, photo?.fileSizeBytes ?: 0L)
    }

    var latText by remember { mutableStateOf("") }
    var lonText by remember { mutableStateOf("") }
    var locationLabelText by remember { mutableStateOf("") }
    var notesText by remember { mutableStateOf("") }
    var editedCapturedMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var initializedForUri by remember { mutableStateOf<String?>(null) }

    var isEditSectionExpanded by remember { mutableStateOf(false) }
    var isExifSectionExpanded by remember { mutableStateOf(false) }

    val editChevronRotation by animateFloatAsState(
        targetValue = if (isEditSectionExpanded) 180f else 0f,
        label = "edit_chevron_rotation"
    )
    val exifChevronRotation by animateFloatAsState(
        targetValue = if (isExifSectionExpanded) 180f else 0f,
        label = "exif_chevron_rotation"
    )

    LaunchedEffect(photo) {
        val current = photo ?: return@LaunchedEffect
        if (initializedForUri != current.uriString) {
            initializedForUri = current.uriString
            latText = current.latitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
            lonText = current.longitude?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()
            locationLabelText = current.locationLabel.orEmpty()
            notesText = current.notes
            editedCapturedMillis = current.capturedAtMillis
        }
    }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.detail_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    photo?.let { current ->
                        IconButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, current.uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Condividi foto"))
                            },
                            modifier = Modifier.testTag("share_photo_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share_photo))
                        }

                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("delete_photo_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.delete_photo),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        val current = photo
        if (current == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Foto non trovata sul dispositivo")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Full Uncropped Photo Preview
                val imgW = liveExif?.widthPx?.takeIf { it > 0 } ?: current.widthPx
                val imgH = liveExif?.heightPx?.takeIf { it > 0 } ?: current.heightPx
                val imageModifier = if (imgW > 0 && imgH > 0) {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(imgW.toFloat() / imgH.toFloat())
                } else {
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 560.dp)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    AsyncImage(
                        model = current.uri,
                        contentDescription = current.locationLabel ?: current.fileName,
                        contentScale = ContentScale.Fit,
                        modifier = imageModifier
                    )
                    if (current.latitude != null && current.longitude != null) {
                        FilledMapShortcutButton(
                            onClick = { onShowOnMap(GeoPoint(current.latitude, current.longitude)) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        )
                    }
                }

                // Collapsible Editable EXIF & GPS Card (collapsed by default)
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isEditSectionExpanded = !isEditSectionExpanded }
                                .padding(16.dp)
                                .testTag("toggle_edit_exif_section"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Modifica Data e Coordinate EXIF",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                if (!isEditSectionExpanded) {
                                    val coordSummary = current.latitude?.let { lat ->
                                        current.longitude?.let { lon ->
                                            GeoPoint(lat, lon).formatCoordinates()
                                        }
                                    } ?: "Nessun GPS"
                                    Text(
                                        text = "${formatReadableDateTime(editedCapturedMillis)} • $coordSummary",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = if (isEditSectionExpanded) "Comprimi" else "Espandi",
                                modifier = Modifier.rotate(editChevronRotation)
                            )
                        }

                        AnimatedVisibility(visible = isEditSectionExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Data e ora di scatto",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = formatReadableDateTime(editedCapturedMillis),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedButton(
                                                onClick = { showDatePicker = true },
                                                modifier = Modifier.testTag("edit_date_button")
                                            ) {
                                                Icon(
                                                    Icons.Filled.CalendarMonth,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Data")
                                            }
                                            OutlinedButton(
                                                onClick = { showTimePicker = true },
                                                modifier = Modifier.testTag("edit_time_button")
                                            ) {
                                                Icon(
                                                    Icons.Filled.Schedule,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Ora")
                                            }
                                        }
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    locationState.mockPoint?.let { mock ->
                                        AssistChip(
                                            onClick = {
                                                latText = String.format(Locale.US, "%.6f", mock.latitude)
                                                lonText = String.format(Locale.US, "%.6f", mock.longitude)
                                                if (!locationState.mockLabel.isNullOrBlank()) {
                                                    locationLabelText = locationState.mockLabel.orEmpty()
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.EditLocationAlt,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text(stringResource(R.string.apply_current_mock)) },
                                            modifier = Modifier.testTag("apply_current_mock_chip")
                                        )
                                    }

                                    locationState.realPoint?.let { real ->
                                        AssistChip(
                                            onClick = {
                                                latText = String.format(Locale.US, "%.6f", real.latitude)
                                                lonText = String.format(Locale.US, "%.6f", real.longitude)
                                                locationLabelText = ""
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Filled.GpsFixed,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text("Usa GPS reale attuale") },
                                            modifier = Modifier.testTag("apply_real_gps_chip")
                                        )
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedTextField(
                                        value = latText,
                                        onValueChange = { latText = it },
                                        label = { Text("Latitudine") },
                                        singleLine = true,
                                        textStyle = MonoCoordinateStyle,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_lat_input")
                                    )
                                    OutlinedTextField(
                                        value = lonText,
                                        onValueChange = { lonText = it },
                                        label = { Text("Longitudine") },
                                        singleLine = true,
                                        textStyle = MonoCoordinateStyle,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_lon_input")
                                    )
                                }

                                OutlinedTextField(
                                    value = locationLabelText,
                                    onValueChange = { locationLabelText = it },
                                    label = { Text("Luogo / Indirizzo") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                OutlinedTextField(
                                    value = notesText,
                                    onValueChange = { notesText = it },
                                    label = { Text("Note nello scatto (EXIF UserComment)") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Button(
                                    onClick = {
                                        val parsedLat = latText.trim().replace(',', '.').toDoubleOrNull()
                                        val parsedLon = lonText.trim().replace(',', '.').toDoubleOrNull()
                                        if (parsedLat == null || parsedLon == null ||
                                            parsedLat !in -90.0..90.0 || parsedLon !in -180.0..180.0
                                        ) {
                                            viewModel.notifyMessage("Coordinate non valide")
                                        } else {
                                            viewModel.updatePhotoMetadata(
                                                photoUriString = current.uriString,
                                                latitude = parsedLat,
                                                longitude = parsedLon,
                                                locationLabel = locationLabelText.trim().takeIf { it.isNotEmpty() },
                                                capturedAtMillis = editedCapturedMillis,
                                                notes = notesText.trim()
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("save_exif_button")
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.save_metadata))
                                }
                            }
                        }
                    }
                }

                // Collapsible Live File EXIF Inspector Card (collapsed by default)
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isExifSectionExpanded = !isExifSectionExpanded }
                                .padding(16.dp)
                                .testTag("toggle_exif_inspector_section"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Metadati EXIF Integrati nel File",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = if (isExifSectionExpanded) {
                                        "Letti direttamente dal file salvato sul dispositivo"
                                    } else {
                                        "${current.fileName} • ${formatFileSize(liveExif?.fileSizeBytes ?: current.fileSizeBytes)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = if (isExifSectionExpanded) "Comprimi" else "Espandi",
                                modifier = Modifier.rotate(exifChevronRotation)
                            )
                        }

                        AnimatedVisibility(visible = isExifSectionExpanded) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))

                                ExifRow("Nome file", current.fileName)
                                ExifRow(
                                    "EXIF GPS Lat / Lon",
                                    if (liveExif?.latitude != null && liveExif?.longitude != null) {
                                        GeoPoint(liveExif!!.latitude!!, liveExif!!.longitude!!).formatCoordinates()
                                    } else {
                                        "Non presente"
                                    },
                                    monospace = true
                                )
                                ExifRow("EXIF DateTimeOriginal", liveExif?.dateTimeOriginal ?: "—", monospace = true)
                                ExifRow("EXIF DateTimeDigitized", liveExif?.dateTimeDigitized ?: "—", monospace = true)
                                ExifRow("EXIF GPSDateStamp", liveExif?.gpsDateStamp ?: "—", monospace = true)
                                ExifRow("EXIF GPSTimeStamp", liveExif?.gpsTimeStamp ?: "—", monospace = true)
                                ExifRow("Dispositivo", liveExif?.makeModel ?: current.cameraMakeModel.ifBlank { "—" })
                                ExifRow(
                                    "Risoluzione",
                                    if ((liveExif?.widthPx ?: current.widthPx) > 0) {
                                        "${liveExif?.widthPx ?: current.widthPx} × ${liveExif?.heightPx ?: current.heightPx} px"
                                    } else {
                                        "—"
                                    }
                                )
                                ExifRow("Dimensione file", formatFileSize(liveExif?.fileSizeBytes ?: current.fileSizeBytes))
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = editedCapturedMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { pickedUtcMillis ->
                            val oldCal = Calendar.getInstance().apply { timeInMillis = editedCapturedMillis }
                            val pickedCal = Calendar.getInstance().apply { timeInMillis = pickedUtcMillis }
                            oldCal.set(
                                pickedCal.get(Calendar.YEAR),
                                pickedCal.get(Calendar.MONTH),
                                pickedCal.get(Calendar.DAY_OF_MONTH)
                            )
                            editedCapturedMillis = oldCal.timeInMillis
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val cal = remember(editedCapturedMillis) {
            Calendar.getInstance().apply { timeInMillis = editedCapturedMillis }
        }
        val timePickerState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Seleziona ora scatto") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated = Calendar.getInstance().apply {
                            timeInMillis = editedCapturedMillis
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                        }
                        editedCapturedMillis = updated.timeInMillis
                        showTimePicker = false
                    }
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showDeleteConfirm) {
        photo?.let { current ->
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.delete_confirm_title)) },
                text = { Text(stringResource(R.string.delete_confirm_msg)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            viewModel.deletePhoto(current) {
                                onBack()
                            }
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.delete_photo),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun FilledMapShortcutButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        tonalElevation = 4.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Map,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Mostra su mappa",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ExifRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.44f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = if (monospace) MonoCoordinateStyle else MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.weight(0.56f)
        )
    }
}
