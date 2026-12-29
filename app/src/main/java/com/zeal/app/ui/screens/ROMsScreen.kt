package com.zeal.app.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeal.app.data.models.AbiCompat
import com.zeal.app.data.models.DownloadProgress
import com.zeal.app.data.models.ROMDownloadState
import com.zeal.app.data.models.ROMImage
import com.zeal.app.data.repository.PickedFile
import com.zeal.app.ui.viewmodel.GsiImportUiState
import com.zeal.app.ui.viewmodel.RawImportUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ROMsScreen(
    roms: List<ROMImage>,
    downloadProgress: Map<String, DownloadProgress>,
    onDownloadROM: (ROMImage) -> Unit,
    onDeleteROM: (ROMImage) -> Unit,
    onROMDetail: (ROMImage) -> Unit,
    onImportRom: (Uri) -> Unit,
    onImportSystemImage: () -> Unit,
    onImportGsi: () -> Unit,
    importError: String?,
    onImportErrorShown: () -> Unit,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val hostAbis = remember { Build.SUPPORTED_ABIS.toList() }
    val snackbarHostState = remember { SnackbarHostState() }
    val pickRomLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImportRom)
    }

    LaunchedEffect(importError) {
        importError?.let {
            snackbarHostState.showSnackbar(it)
            onImportErrorShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ROMs") },
                actions = {
                    TextButton(onClick = onImportSystemImage) { Text("Import system.img") }
                    TextButton(onClick = onImportGsi) { Text("GSI box") }
                    IconButton(onClick = { pickRomLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = "Import a .vrom file from storage")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        if (isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (roms.isEmpty()) {
            ROMsEmptyState(modifier = Modifier.fillMaxSize().padding(innerPadding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "Available ROMs",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            items(roms, key = { it.id }) { rom ->
                ROMCard(
                    rom = rom,
                    hostAbis = hostAbis,
                    progress = downloadProgress[rom.id],
                    onDownload = { onDownloadROM(rom) },
                    onDelete = { onDeleteROM(rom) },
                    onClick = { onROMDetail(rom) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ROMCard(
    rom: ROMImage,
    hostAbis: List<String>,
    progress: DownloadProgress?,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit,
) {
    val runMode = remember(rom.id, hostAbis) { AbiCompat.romRunMode(rom, hostAbis) }
    val unavailable = runMode == AbiCompat.RunMode.UNAVAILABLE

    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        enabled = !unavailable,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = if (unavailable) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = rom.apiLevel.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (unavailable) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rom.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (unavailable) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    Text(
                        text = "Android ${rom.androidVersion} · API ${rom.apiLevel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rom.supportedAbis.forEach { abi -> ROMFeatureChip(label = abi) }
                        ROMSizeChip(bytes = rom.sizeBytes)
                        if (rom.isLocal) ROMLocalChip()
                        when (runMode) {
                            AbiCompat.RunMode.QEMU        -> ROMQemuChip()
                            AbiCompat.RunMode.UNAVAILABLE -> ROMUnavailableChip()
                            else                          -> {}
                        }
                    }
                }

                when {
                    unavailable -> {}
                    rom.isDownloaded -> {
                        FilledTonalIconButton(onClick = {}) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = "Downloaded",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    progress?.state == ROMDownloadState.DOWNLOADING -> {}
                    else -> {
                        FilledTonalIconButton(onClick = onDownload) {
                            Icon(Icons.Filled.Download, contentDescription = "Download ${rom.displayName}")
                        }
                    }
                }
            }

            if (progress != null && progress.state == ROMDownloadState.DOWNLOADING) {
                Spacer(Modifier.height(10.dp))
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Downloading…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "${progress.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { progress.progressFraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ROMFeatureChip(label: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

@Composable
private fun ROMSizeChip(bytes: Long) {
    val label = when {
        bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
        bytes >= 1_048_576L     -> "%.0f MB".format(bytes / 1_048_576.0)
        else                    -> "$bytes B"
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ROMLocalChip() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = "Local",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun ROMQemuChip() {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = "QEMU",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun ROMUnavailableChip() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = "Incompatible",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun ROMsEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.Storage,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            "No ROMs available",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Check your internet connection, or import a .vrom file or a system.img from storage using the buttons above.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun RawImageImportDialog(
    state: RawImportUiState,
    onPickSystem: (Uri) -> Unit,
    onPickVendor: (Uri) -> Unit,
    onClearVendor: () -> Unit,
    onRemoveOriginals: (Boolean) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPickSystem) }
    val vendorPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPickVendor) }
    if (!state.open) return

    val progress = state.progress
    AlertDialog(
        // A tap outside must not throw away minutes of copying
        onDismissRequest = { if (progress == null) onClose() },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Import a system image") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${progress.step} (${(progress.fraction * 100).toInt()}%)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    PickedImageRow("system.img", state.system, "Required", onPick = { systemPicker.launch(arrayOf("*/*")) })
                    PickedImageRow(
                        "vendor.img",
                        state.vendor,
                        "Optional",
                        onPick = { vendorPicker.launch(arrayOf("*/*")) },
                        onClear = onClearVendor,
                    )
                    Text(
                        "The image is copied into Zeal, so both copies need space during the import. What happens to the originals after that?",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OriginalsChoice("Delete them once the copy is checked", "Uses the space once", state.removeOriginals == true) {
                        onRemoveOriginals(true)
                    }
                    OriginalsChoice("Keep them", "Uses the space twice", state.removeOriginals == false) { onRemoveOriginals(false) }
                    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (progress == null) TextButton(onClick = onStart, enabled = state.canStart) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
fun GsiImportDialog(
    state: GsiImportUiState,
    onPickSystem: (Uri) -> Unit,
    onPickVendor: (Uri) -> Unit,
    onClearVendor: () -> Unit,
    onPickManifest: (Uri) -> Unit,
    onName: (String) -> Unit,
    onAndroidVersion: (String) -> Unit,
    onApiLevel: (String) -> Unit,
    onAbis: (String) -> Unit,
    onDescription: (String) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    val systemPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPickSystem) }
    val vendorPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPickVendor) }
    val manifestPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(onPickManifest) }
    if (!state.open) return

    val progress = state.progress
    AlertDialog(
        onDismissRequest = { if (progress == null) onClose() },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Make a GSI box (.vrom)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${progress.step} (${(progress.fraction * 100).toInt()}%)",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    PickedImageRow("system.img", state.system, "Required", onPick = { systemPicker.launch(arrayOf("*/*")) })
                    PickedImageRow(
                        "vendor image (Vendor pairing)",
                        state.vendor,
                        "Optional: Waydroid vendor .zip or vendor.img",
                        onPick = { vendorPicker.launch(arrayOf("*/*")) },
                        onClear = onClearVendor,
                    )
                    PickedImageRow(
                        "gsi-manifest.json",
                        state.manifestFile,
                        "Optional: load fields from a manifest file",
                        onPick = { manifestPicker.launch(arrayOf("*/*")) },
                    )
                    OutlinedTextField(
                        value = state.name,
                        onValueChange = onName,
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.androidVersion,
                        onValueChange = onAndroidVersion,
                        label = { Text("Android version (for example 13)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.apiLevel,
                        onValueChange = onApiLevel,
                        label = { Text("API level (for example 33)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.abis,
                        onValueChange = onAbis,
                        label = { Text("ABIs, comma separated") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = state.description,
                        onValueChange = onDescription,
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "The box is a .vrom with manifest.json, system.img and optional vendor.img. " +
                            "It stores the SHA-256 of each image. system.img must be ext4 or an Android sparse image of ext4. " +
                            "With a vendor image, Zeal reads the API levels and ABIs from both images and refuses the pair " +
                            "unless both are arm64-only, the vendor is Waydroid's MAINLINE vendor, and the GSI is the " +
                            "same API level or one level newer with the same major version.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (progress == null) TextButton(onClick = onStart, enabled = state.canStart) { Text("Make .vrom") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun PickedImageRow(label: String, file: PickedFile?, placeholder: String, onPick: () -> Unit, onClear: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                file?.let { f -> f.size?.let { "${f.name}, ${it / (1024 * 1024)} MB" } ?: f.name } ?: placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (file != null && onClear != null) TextButton(onClick = onClear) { Text("Remove") }
        TextButton(onClick = onPick) { Text(if (file == null) "Choose" else "Change") }
    }
}

@Composable
private fun OriginalsChoice(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(8.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
