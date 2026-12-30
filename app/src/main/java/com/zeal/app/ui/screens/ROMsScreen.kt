package com.zeal.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeal.app.data.models.ROMImage
import com.zeal.app.data.repository.PickedFile
import com.zeal.app.domain.WaydroidRelease
import com.zeal.app.ui.theme.ZealButtonShape
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealDialogShape
import com.zeal.app.ui.theme.ZealOutlinedButton
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealSectionHeading
import com.zeal.app.ui.theme.ZealTonalButton
import com.zeal.app.ui.theme.ZealTopBar
import com.zeal.app.ui.viewmodel.BrowserDownloadState
import com.zeal.app.ui.viewmodel.BrowserReleaseUi
import com.zeal.app.ui.viewmodel.GsiImportUiState
import com.zeal.app.ui.viewmodel.RawImportUiState
import com.zeal.app.ui.viewmodel.ROMsUiState

@Composable
fun ROMsScreen(
    uiState: ROMsUiState,
    onRefresh: () -> Unit,
    onAutoVendorChange: (Boolean) -> Unit,
    onDownload: (WaydroidRelease) -> Unit,
    onPause: (WaydroidRelease) -> Unit,
    onResume: (WaydroidRelease) -> Unit,
    onOpenInstalled: (ROMImage) -> Unit,
    onDeleteImage: (ROMImage) -> Unit,
    onImportRom: (Uri) -> Unit,
    onImportSystemImage: () -> Unit,
    onImportGsi: () -> Unit,
    importError: String?,
    onImportErrorShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            ZealTopBar(
                title = "ROMs",
                subtitle = "Official Waydroid images",
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh Waydroid images")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "intro") {
                ZealCard(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(22.dp),
                    border = false,
                ) {
                    ZealPill(
                        text = "WAYDROID OTA",
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("Pick an official LineageOS image.", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Each row is one system image paired with the newest MAINLINE vendor. Downloads come from the Waydroid OTA manifest, with SourceForge mirrors as fallback.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
                    )
                }
            }

            item(key = "auto-vendor") {
                ZealCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "Also download the matching Waydroid vendor image",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                "On by default. Uses the same MAINLINE arm64_only vendor source.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = uiState.autoVendor, onCheckedChange = onAutoVendorChange)
                    }
                }
            }

            when {
                uiState.isLoading -> item(key = "loading") {
                    ZealCard(contentPadding = PaddingValues(24.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Column {
                                Text("Reading the official Waydroid manifests…", style = MaterialTheme.typography.titleSmall)
                                Text("System VANILLA and vendor MAINLINE, arm64 only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                uiState.loadError != null -> item(key = "error") {
                    ZealCard(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        contentPadding = PaddingValues(20.dp),
                    ) {
                        Text("Could not load the Waydroid images", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            uiState.loadError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.height(12.dp))
                        ZealTonalButton("Try again", onRefresh, icon = Icons.Filled.Refresh)
                    }
                }
                uiState.releases.isEmpty() -> item(key = "empty") {
                    ZealCard(contentPadding = PaddingValues(24.dp)) {
                        Text("No system images in the manifest", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "The official Waydroid OTA manifest returned no usable image. Check your connection and tap refresh, or import your own image below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    item(key = "browser-heading") {
                        ZealSectionHeading(title = "LineageOS images", eyebrow = "Official arm64")
                    }
                    items(uiState.releases, key = { it.release.id }) { item ->
                        ReleaseCard(
                            item = item,
                            onDownload = { onDownload(item.release) },
                            onPause = { onPause(item.release) },
                            onResume = { onResume(item.release) },
                            onOpenInstalled = { item.installedRom?.let(onOpenInstalled) },
                        )
                    }
                }
            }

            if (uiState.yourImages.isNotEmpty()) {
                item(key = "your-images-heading") {
                    ZealSectionHeading(title = "Your images", eyebrow = "On this phone")
                }
                items(uiState.yourImages, key = { it.id }) { rom ->
                    LocalRomCard(
                        rom = rom,
                        onOpen = { onOpenInstalled(rom) },
                        onDelete = { onDeleteImage(rom) },
                    )
                }
            }

            item(key = "manual-heading") {
                ZealSectionHeading(title = "Bring your own image", eyebrow = "Manual import")
            }
            item(key = "manual-card") {
                ZealCard(contentPadding = PaddingValues(18.dp)) {
                    Text(
                        "Already have a system image or a .vrom? Import it here. You can add the matching Waydroid vendor automatically during the import.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZealOutlinedButton(
                            text = "Import a .vrom file",
                            onClick = { pickRomLauncher.launch(arrayOf("*/*")) },
                            icon = Icons.Outlined.FileOpen,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ZealOutlinedButton(
                            text = "Import system.img and vendor from phone",
                            onClick = onImportSystemImage,
                            icon = Icons.Outlined.Storage,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ZealOutlinedButton(
                            text = "Make a GSI box (.vrom)",
                            onClick = onImportGsi,
                            icon = Icons.Outlined.Add,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseCard(
    item: BrowserReleaseUi,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpenInstalled: () -> Unit,
) {
    val release = item.release
    val stateColor = when (item.state) {
        BrowserDownloadState.INSTALLED -> MaterialTheme.colorScheme.primary
        BrowserDownloadState.DOWNLOADING, BrowserDownloadState.INSTALLING -> MaterialTheme.colorScheme.tertiary
        BrowserDownloadState.PAUSED -> MaterialTheme.colorScheme.secondary
        BrowserDownloadState.FAILED -> MaterialTheme.colorScheme.error
        BrowserDownloadState.NOT_DOWNLOADED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val stateLabel = when (item.state) {
        BrowserDownloadState.INSTALLED -> "Installed"
        BrowserDownloadState.DOWNLOADING -> "Downloading"
        BrowserDownloadState.PAUSED -> "Paused"
        BrowserDownloadState.INSTALLING -> "Packing"
        BrowserDownloadState.FAILED -> "Failed"
        BrowserDownloadState.NOT_DOWNLOADED -> "Not downloaded"
    }
    ZealCard(contentPadding = PaddingValues(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(release.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    "Version ${release.version} · Android ${release.androidVersion} (API ${release.apiLevel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ZealPill(text = stateLabel, container = stateColor.copy(alpha = 0.14f), content = stateColor)
        }
        Spacer(Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PairStat(
                label = "Released",
                value = release.releaseDate.ifBlank { "Unknown date" },
                modifier = Modifier.weight(1f),
            )
            PairStat(
                label = "Download size",
                value = "${formatBytes(release.totalSizeBytes)} pair",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PairRow("System", release.system.filename, release.system.sizeBytes)
            PairRow("Vendor · MAINLINE", release.vendor.filename, release.vendor.sizeBytes)
        }

        if (item.state != BrowserDownloadState.NOT_DOWNLOADED) {
            Spacer(Modifier.height(14.dp))
            if (item.state == BrowserDownloadState.DOWNLOADING ||
                item.state == BrowserDownloadState.PAUSED ||
                item.state == BrowserDownloadState.INSTALLING
            ) {
                LinearProgressIndicator(
                    progress = { item.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = if (item.state == BrowserDownloadState.PAUSED) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = item.message.ifBlank { stateLabel },
                style = MaterialTheme.typography.bodySmall,
                color = if (item.state == BrowserDownloadState.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            item.error?.takeIf { item.state != BrowserDownloadState.FAILED }?.let { error ->
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(Modifier.height(14.dp))
        when (item.state) {
            BrowserDownloadState.INSTALLED -> {
                ZealPrimaryButton(
                    text = "Open",
                    onClick = onOpenInstalled,
                    icon = Icons.Filled.CheckCircle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BrowserDownloadState.DOWNLOADING -> {
                ZealTonalButton(
                    text = "Pause",
                    onClick = onPause,
                    icon = Icons.Filled.Pause,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BrowserDownloadState.PAUSED -> {
                ZealPrimaryButton(
                    text = "Resume",
                    onClick = onResume,
                    icon = Icons.Filled.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BrowserDownloadState.FAILED -> {
                ZealPrimaryButton(
                    text = "Retry",
                    onClick = onDownload,
                    icon = Icons.Filled.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            BrowserDownloadState.INSTALLING -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Checking and packing the .vrom…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            BrowserDownloadState.NOT_DOWNLOADED -> {
                ZealPrimaryButton(
                    text = "Download & install",
                    onClick = onDownload,
                    icon = Icons.Filled.Download,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PairStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PairRow(role: String, filename: String, sizeBytes: Long) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ZealPill(text = role)
        Text(
            text = filename.ifBlank { "image.zip" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(formatBytes(sizeBytes), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun LocalRomCard(rom: ROMImage, onOpen: () -> Unit, onDelete: () -> Unit) {
    ZealCard(onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(rom.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Android ${rom.androidVersion} · ${formatBytes(rom.sizeBytes)} · ready",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete ${rom.displayName}", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
fun RawImageImportDialog(
    state: RawImportUiState,
    onPickSystem: (Uri) -> Unit,
    onPickVendor: (Uri) -> Unit,
    onClearVendor: () -> Unit,
    onRemoveOriginals: (Boolean) -> Unit,
    onAutoVendor: (Boolean) -> Unit,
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
        shape = ZealDialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Import a system image", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        "vendor.img",
                        state.vendor,
                        "Optional when the vendor switch below is on",
                        onPick = { vendorPicker.launch(arrayOf("*/*")) },
                        onClear = onClearVendor,
                    )
                    VendorSwitchRow(
                        checked = state.autoVendor,
                        hasPickedVendor = state.vendor != null,
                        onChange = onAutoVendor,
                    )
                    Text(
                        "The image is copied into Zeal, so both copies need space during the import. What happens to the originals after that?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            if (progress == null) {
                ZealPrimaryButton("Import", onStart, enabled = state.canStart)
            }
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
    onAutoVendor: (Boolean) -> Unit,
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
        shape = ZealDialogShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Make a GSI box (.vrom)", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    VendorSwitchRow(
                        checked = state.autoVendor,
                        hasPickedVendor = state.vendor != null,
                        onChange = onAutoVendor,
                    )
                    PickedImageRow(
                        "gsi-manifest.json",
                        state.manifestFile,
                        "Optional: load fields from a manifest file",
                        onPick = { manifestPicker.launch(arrayOf("*/*")) },
                    )
                    OutlinedTextField(value = state.name, onValueChange = onName, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = state.androidVersion, onValueChange = onAndroidVersion, label = { Text("Android version (for example 13)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = state.apiLevel, onValueChange = onApiLevel, label = { Text("API level (for example 33)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = state.abis, onValueChange = onAbis, label = { Text("ABIs, comma separated") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = state.description, onValueChange = onDescription, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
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
            if (progress == null) {
                ZealPrimaryButton("Make .vrom", onStart, enabled = state.canStart)
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun VendorSwitchRow(checked: Boolean, hasPickedVendor: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Also download the matching Waydroid vendor image", style = MaterialTheme.typography.labelLarge)
            Text(
                if (hasPickedVendor) {
                    "A vendor image is picked, so Zeal uses that file."
                } else {
                    "On by default. Uses the MAINLINE arm64_only vendor from the Waydroid OTA."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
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
