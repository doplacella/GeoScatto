package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.BannerStyle
import com.example.data.model.DriveBackupFrequency
import com.example.data.model.GeoPoint
import com.example.data.model.ShortbreadStyle
import com.example.findActivity
import com.example.ui.GeoScattoViewModel
import com.example.ui.theme.MonoCoordinateStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GpsStatusBadge(
    isMock: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val containerColor = if (isMock) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isMock) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        modifier = modifier,
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 3.dp else 5.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (isMock) Icons.Filled.EditLocationAlt else Icons.Filled.GpsFixed,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp)
            )
            Text(
                text = if (isMock) "FITTIZIA" else "GPS REALE",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationModeSegmentedControl(
    isMockActive: Boolean,
    onSelectMock: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        SegmentedButton(
            selected = !isMockActive,
            onClick = { onSelectMock(false) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            icon = {
                SegmentedButtonDefaults.Icon(active = !isMockActive) {
                    Icon(
                        imageVector = Icons.Filled.GpsFixed,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            },
            modifier = Modifier.testTag("mode_real_gps_segment")
        ) {
            Text("GPS Reale", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SegmentedButton(
            selected = isMockActive,
            onClick = { onSelectMock(true) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            icon = {
                SegmentedButtonDefaults.Icon(active = isMockActive) {
                    Icon(
                        imageVector = Icons.Filled.EditLocationAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            },
            modifier = Modifier.testTag("mode_mock_gps_segment")
        ) {
            Text("Fittizia", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ManualCoordinateDialog(
    initialPoint: GeoPoint?,
    title: String = "Imposta coordinate personalizzate",
    onDismiss: () -> Unit,
    onConfirm: (GeoPoint, String?) -> Unit
) {
    var latText by remember {
        mutableStateOf(initialPoint?.let { String.format(Locale.US, "%.6f", it.latitude) } ?: "41.902800")
    }
    var lonText by remember {
        mutableStateOf(initialPoint?.let { String.format(Locale.US, "%.6f", it.longitude) } ?: "12.496400")
    }
    var labelText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Inserisci latitudine e longitudine decimali (es. 41.9028, 12.4964).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it; errorMsg = null },
                    label = { Text("Latitudine (-90..90)") },
                    singleLine = true,
                    textStyle = MonoCoordinateStyle,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_lat_input")
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = { lonText = it; errorMsg = null },
                    label = { Text("Longitudine (-180..180)") },
                    singleLine = true,
                    textStyle = MonoCoordinateStyle,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_lon_input")
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Etichetta luogo (opzionale)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = latText.trim().replace(',', '.').toDoubleOrNull()
                    val lon = lonText.trim().replace(',', '.').toDoubleOrNull()
                    if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                        errorMsg = "Coordinate non valide"
                    } else {
                        onConfirm(
                            GeoPoint(lat, lon),
                            labelText.trim().takeIf { it.isNotEmpty() }
                        )
                    }
                },
                modifier = Modifier.testTag("confirm_manual_coords_button")
            ) {
                Text("Applica")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annulla")
            }
        }
    )
}

@Composable
fun ShortbreadStyleDialog(
    currentStyle: ShortbreadStyle,
    onSelect: (ShortbreadStyle) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Layers, contentDescription = null) },
        title = { Text("Cartografia OSM Shortbread", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShortbreadStyle.entries.forEach { style ->
                    Surface(
                        onClick = {
                            onSelect(style)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (style == currentStyle) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = style == currentStyle,
                                onClick = {
                                    onSelect(style)
                                    onDismiss()
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = style.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = style.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Chiudi")
            }
        }
    )
}

@Composable
fun GeoScattoSettingsHost(
    viewModel: GeoScattoViewModel,
    showDialog: Boolean,
    onDismiss: () -> Unit,
    onOpenStylePicker: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val locationState by viewModel.locationState.collectAsStateWithLifecycle()
    val isBackingUpDrive by viewModel.isBackingUpDrive.collectAsStateWithLifecycle()

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.setCustomFolderTree(treeUri)
        }
    }

    if (showDialog) {
        GeoScattoSettingsDialog(
            photoBannerEnabled = locationState.photoBannerEnabled,
            bannerStyle = locationState.bannerStyle,
            currentStyle = locationState.mapStyle,
            saveFolderName = locationState.saveFolderName,
            activeFolderDisplay = locationState.activeFolderDisplay,
            hasCustomTree = !locationState.customTreeUri.isNullOrBlank(),
            driveAutoBackupEnabled = locationState.driveAutoBackupEnabled,
            driveWifiOnly = locationState.driveWifiOnly,
            driveBackupFrequency = locationState.driveBackupFrequency,
            driveLastBackupMillis = locationState.driveLastBackupMillis,
            driveLastBackupStatus = locationState.driveLastBackupStatus,
            isBackingUpDrive = isBackingUpDrive,
            onTogglePhotoBanner = viewModel::setPhotoBannerEnabled,
            onSelectBannerStyle = viewModel::setBannerStyle,
            onSaveFolderName = viewModel::setSaveFolderName,
            onPickCustomFolder = { folderPickerLauncher.launch(null) },
            onToggleDriveAutoBackup = { enabled ->
                viewModel.onToggleDriveAutoBackup(enabled, activity)
            },
            onToggleDriveWifiOnly = viewModel::setDriveWifiOnly,
            onSelectDriveFrequency = viewModel::setDriveBackupFrequency,
            onRunDriveBackupNow = { viewModel.runDriveBackupNow(activity = activity) },
            onOpenStylePicker = onOpenStylePicker,
            onDismiss = onDismiss
        )
    }
}

@Composable
fun GeoScattoSettingsDialog(
    photoBannerEnabled: Boolean,
    bannerStyle: BannerStyle,
    currentStyle: ShortbreadStyle,
    saveFolderName: String,
    activeFolderDisplay: String,
    hasCustomTree: Boolean,
    driveAutoBackupEnabled: Boolean,
    driveWifiOnly: Boolean,
    driveBackupFrequency: DriveBackupFrequency,
    driveLastBackupMillis: Long,
    driveLastBackupStatus: String?,
    isBackingUpDrive: Boolean,
    onTogglePhotoBanner: (Boolean) -> Unit,
    onSelectBannerStyle: (BannerStyle) -> Unit,
    onSaveFolderName: (String) -> Unit,
    onPickCustomFolder: () -> Unit,
    onToggleDriveAutoBackup: (Boolean) -> Unit,
    onToggleDriveWifiOnly: (Boolean) -> Unit,
    onSelectDriveFrequency: (DriveBackupFrequency) -> Unit,
    onRunDriveBackupNow: () -> Unit,
    onOpenStylePicker: () -> Unit,
    onDismiss: () -> Unit
) {
    var folderInput by remember(saveFolderName) { mutableStateOf(saveFolderName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
        title = {
            Text(
                text = "Impostazioni GeoScatto",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Modifica Banner Section (Toggle + Style Options)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Modifica Banner",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Banner posizione + metadati GPS",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Stampa i dati geografici sulla foto salvata.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = photoBannerEnabled,
                                onCheckedChange = onTogglePhotoBanner,
                                modifier = Modifier.testTag("settings_banner_switch")
                            )
                        }

                        AnimatedVisibility(visible = photoBannerEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
                                BannerStyle.entries.forEach { option ->
                                    val isSelected = option == bannerStyle
                                    Surface(
                                        onClick = { onSelectBannerStyle(option) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                        } else {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("banner_style_${option.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { onSelectBannerStyle(option) }
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (option == BannerStyle.COMPLETE) {
                                                        "${option.displayName} (default)"
                                                    } else {
                                                        option.displayName
                                                    },
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Text(
                                                    text = option.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Device Save Folder Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Cartella di salvataggio",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Attuale: $activeFolderDisplay",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = folderInput,
                                onValueChange = { folderInput = it },
                                label = { Text("Nome in Pictures/") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_folder_input")
                            )
                            FilledTonalButton(
                                onClick = {
                                    onSaveFolderName(folderInput)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                                modifier = Modifier.testTag("settings_apply_folder_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Applica cartella",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onPickCustomFolder,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_pick_folder_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CreateNewFolder,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Scegli cartella sul dispositivo")
                        }

                        if (hasCustomTree || saveFolderName != "GeoScatto") {
                            TextButton(
                                onClick = {
                                    folderInput = "GeoScatto"
                                    onSaveFolderName("GeoScatto")
                                },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text("Ripristina predefinita (Pictures/GeoScatto)")
                            }
                        }

                        Text(
                            text = "Le foto vengono salvate esclusivamente sul dispositivo con suffisso _GS_.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Automatic Google Drive Backup Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (driveAutoBackupEnabled) {
                                        Icons.Filled.CloudDone
                                    } else {
                                        Icons.Filled.CloudUpload
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Backup su Google Drive",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Cartella: GeoScatto Backup",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = driveAutoBackupEnabled,
                                onCheckedChange = onToggleDriveAutoBackup,
                                enabled = !isBackingUpDrive,
                                modifier = Modifier.testTag("settings_drive_backup_switch")
                            )
                        }

                        if (driveLastBackupMillis > 0L || !driveLastBackupStatus.isNullOrBlank()) {
                            val timePrefix = if (driveLastBackupMillis > 0L) {
                                "${formatReadableDateTime(driveLastBackupMillis)} • "
                            } else {
                                ""
                            }
                            val statusText = driveLastBackupStatus.orEmpty()
                            val isErrorStatus = statusText.contains("errore", ignoreCase = true) ||
                                statusText.contains("non ", ignoreCase = true) ||
                                statusText.contains("negato", ignoreCase = true) ||
                                statusText.contains("annullat", ignoreCase = true) ||
                                statusText.contains("richiesta", ignoreCase = true) ||
                                statusText.contains("richiesto", ignoreCase = true) ||
                                statusText.contains("codice", ignoreCase = true)
                            Text(
                                text = "$timePrefix$statusText",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isErrorStatus) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }

                        AnimatedVisibility(visible = driveAutoBackupEnabled) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Wifi,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Solo sotto Wi-Fi",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    Switch(
                                        checked = driveWifiOnly,
                                        onCheckedChange = onToggleDriveWifiOnly,
                                        modifier = Modifier.testTag("settings_drive_wifi_switch")
                                    )
                                }

                                Text(
                                    text = "Frequenza backup",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                DriveBackupFrequency.entries.forEach { freq ->
                                    val selected = freq == driveBackupFrequency
                                    Surface(
                                        onClick = { onSelectDriveFrequency(freq) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("drive_freq_${freq.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = selected,
                                                onClick = { onSelectDriveFrequency(freq) }
                                            )
                                            Text(
                                                text = freq.label,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }

                                FilledTonalButton(
                                    onClick = onRunDriveBackupNow,
                                    enabled = !isBackingUpDrive,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_drive_backup_now_button")
                                ) {
                                    if (isBackingUpDrive) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Backup in corso…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.CloudUpload,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Esegui backup ora")
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                // Shortbread Map Style Row
                Surface(
                    onClick = {
                        onDismiss()
                        onOpenStylePicker()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Map,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Stile mappa Shortbread",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = currentStyle.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("settings_close_button")
            ) {
                Text("Chiudi")
            }
        }
    )
}

fun formatReadableDateTime(millis: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.ITALIAN)
    return sdf.format(Date(millis))
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "—"
    val kb = bytes / 1024.0
    return if (kb < 1024.0) {
        String.format(Locale.US, "%.0f KB", kb)
    } else {
        String.format(Locale.US, "%.2f MB", kb / 1024.0)
    }
}
