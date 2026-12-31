package com.zeal.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeal.app.data.models.ROMImage
import com.zeal.app.data.repository.PickedFile
import com.zeal.app.domain.RomArtifact
import com.zeal.app.domain.RomBootState
import com.zeal.app.domain.RomGroup
import com.zeal.app.domain.GsiVendorChooser
import com.zeal.app.domain.RomSources
import com.zeal.app.domain.WaydroidRelease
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
import com.zeal.app.ui.viewmodel.GsiDownloadUi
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
    onMakeGsiBox: (RomArtifact) -> Unit,
    onDownloadGsi: (RomArtifact) -> Unit,
    onPauseGsi: (RomArtifact) -> Unit,
    onResumeGsi: (RomArtifact) -> Unit,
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
                title = "ROM browser",
                subtitle = "Android distributions · honest boot notes",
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "intro") {
                ZealCard(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(20.dp),
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ZealPill("10 ROM FAMILIES", container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary)
                            ZealPill("REAL SOURCES", container = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Android builds, not twenty Lineage rows.", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "Waydroid LineageOS pairs install in one tap: official LineageOS 20 with MAINLINE, and webOS-ports LineageOS 24.2 with its API 37 vendor. Android 17 GSIs now pair on paper with that API 37 vendor, but Zeal has not tested them. Android 16 GSIs (API 36) are older than that vendor, so they stay download-only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
                        )
                    },
                )
            }

            item(key = "waydroid-heading") {
                ZealSectionHeading(title = "Waydroid LineageOS", eyebrow = "One-tap pair · installs & boots")
            }
            item(key = "waydroid-group") {
                WaydroidGroupCard(
                    title = "Waydroid LineageOS",
                    badge = "READY",
                    subtitle = "Official OTA system + MAINLINE vendor · one tap, SHA-256 checked, pause/resume",
                    releases = uiState.releases,
                    isLoading = uiState.isLoading,
                    loadError = uiState.loadError,
                    emptyText = "No official Waydroid image is listed right now.",
                    autoVendor = uiState.autoVendor,
                    onRefresh = onRefresh,
                    onAutoVendorChange = onAutoVendorChange,
                    onDownload = onDownload,
                    onPause = onPause,
                    onResume = onResume,
                    onOpenInstalled = onOpenInstalled,
                )
            }

            item(key = "waydroid-newer-heading") {
                ZealSectionHeading(title = "Waydroid LineageOS 24.2", eyebrow = "webOS-ports pair · Android 17 · one-tap")
            }
            item(key = "waydroid-newer-group") {
                WaydroidGroupCard(
                    title = "Waydroid LineageOS 24.2",
                    badge = "NEW",
                    subtitle = "webOS-ports system + vendor · one tap, SHA-256 checked, pause/resume",
                    releases = uiState.webosReleases,
                    isLoading = false,
                    loadError = uiState.webosLoadError,
                    emptyText = "No webOS-ports Waydroid image is listed right now.",
                    autoVendor = uiState.autoVendor,
                    onRefresh = onRefresh,
                    onAutoVendorChange = onAutoVendorChange,
                    onDownload = onDownload,
                    onPause = onPause,
                    onResume = onResume,
                    onOpenInstalled = onOpenInstalled,
                )
            }

            item(key = "dist-heading") {
                ZealSectionHeading(title = "Android distributions", eyebrow = "GSI files · download only")
            }
            items(RomSources.groups, key = { it.id }) { group ->
                GsiGroupCard(
                    group = group,
                    downloads = uiState.gsiDownloads,
                    onDownload = onDownloadGsi,
                    onPause = onPauseGsi,
                    onResume = onResumeGsi,
                    onMakeGsiBox = onMakeGsiBox,
                )
            }

            if (uiState.yourImages.isNotEmpty()) {
                item(key = "your-images-heading") {
                    ZealSectionHeading(title = "Your images", eyebrow = "On this phone")
                }
                items(uiState.yourImages, key = { it.id }) { rom ->
                    LocalRomCard(rom = rom, onOpen = { onOpenInstalled(rom) }, onDelete = { onDeleteImage(rom) })
                }
            }

            item(key = "manual-heading") {
                ZealSectionHeading(title = "Manual import", eyebrow = "Bring your own image")
            }
            item(key = "manual-import") {
                ZealCard(contentPadding = PaddingValues(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text("Import a downloaded GSI or your own build", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Downloaded GSI files stay in Zeal's app storage. Tap Make GSI box and pick the saved file there, or use the button on a downloaded row. Zeal checks the downloaded SHA-256, unpacks .img.xz on the phone, and stages the .img. A GSI box still checks the Waydroid vendor pairing; a passing pair is shown as pairs on paper, boot not tested.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZealTonalButton(
                            text = "Make GSI box (manual GSI import)",
                            onClick = onImportGsi,
                            icon = Icons.Outlined.Storage,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ZealTonalButton(
                            text = "Import system + vendor images",
                            onClick = onImportSystemImage,
                            icon = Icons.Outlined.FileOpen,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        ZealOutlinedButton(
                            text = "Import .vrom file",
                            onClick = { pickRomLauncher.launch(arrayOf("*/*")) },
                            icon = Icons.Outlined.FileOpen,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WaydroidGroupCard(
    title: String,
    badge: String,
    subtitle: String,
    releases: List<BrowserReleaseUi>,
    isLoading: Boolean,
    loadError: String?,
    emptyText: String,
    autoVendor: Boolean,
    onRefresh: () -> Unit,
    onAutoVendorChange: (Boolean) -> Unit,
    onDownload: (WaydroidRelease) -> Unit,
    onPause: (WaydroidRelease) -> Unit,
    onResume: (WaydroidRelease) -> Unit,
    onOpenInstalled: (ROMImage) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ZealCard(contentPadding = PaddingValues(0.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    ZealPill(badge)
                }
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = autoVendor, onCheckedChange = onAutoVendorChange)
        }
        when {
            isLoading -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Reading the official Waydroid manifests…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            loadError != null -> {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(loadError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    ZealTonalButton("Try again", onRefresh, icon = Icons.Filled.Refresh)
                }
            }
            releases.isEmpty() -> {
                Text(emptyText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(18.dp))
            }
            else -> {
                val latest = releases.first()
                val older = releases.drop(1)
                WaydroidReleaseRow(
                    item = latest,
                    onDownload = onDownload,
                    onPause = onPause,
                    onResume = onResume,
                    onOpenInstalled = onOpenInstalled,
                )
                if (older.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    TextButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.padding(horizontal = 10.dp),
                    ) {
                        Text(if (expanded) "Hide ${older.size} older Waydroid builds" else "Show ${older.size} older Waydroid builds", fontWeight = FontWeight.Bold)
                    }
                    AnimatedVisibility(visible = expanded) {
                        Column {
                            older.forEach { item ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                                WaydroidReleaseRow(
                                    item = item,
                                    onDownload = onDownload,
                                    onPause = onPause,
                                    onResume = onResume,
                                    onOpenInstalled = onOpenInstalled,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaydroidReleaseRow(
    item: BrowserReleaseUi,
    onDownload: (WaydroidRelease) -> Unit,
    onPause: (WaydroidRelease) -> Unit,
    onResume: (WaydroidRelease) -> Unit,
    onOpenInstalled: (ROMImage) -> Unit,
) {
    val release = item.release
    val total = release.system.sizeBytes + release.vendor.sizeBytes
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ZealPill("PAIR", container = MaterialTheme.colorScheme.primaryContainer, content = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(release.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "${release.androidVersion} · API ${release.apiLevel} · ${release.releaseDate} · ${formatSize(total)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("System + ${release.vendorName} vendor · ONE TAP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            when (item.state) {
                BrowserDownloadState.INSTALLED -> item.installedRom?.let { rom ->
                    ZealTonalButton("Open", onClick = { onOpenInstalled(rom) }, icon = Icons.Filled.CheckCircle)
                }
                BrowserDownloadState.DOWNLOADING, BrowserDownloadState.INSTALLING -> IconButton(onClick = { onPause(release) }) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause")
                }
                BrowserDownloadState.PAUSED, BrowserDownloadState.FAILED -> ZealTonalButton("Resume", onClick = { onResume(release) }, icon = Icons.Filled.PlayArrow)
                BrowserDownloadState.NOT_DOWNLOADED -> ZealTonalButton("Install pair", onClick = { onDownload(release) }, icon = Icons.Filled.Download)
            }
        }
        Text(release.system.filename, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(release.vendor.filename, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (item.state != BrowserDownloadState.NOT_DOWNLOADED) {
            if (item.state == BrowserDownloadState.DOWNLOADING || item.state == BrowserDownloadState.PAUSED || item.state == BrowserDownloadState.INSTALLING) {
                LinearProgressIndicator(
                    progress = { item.fraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = if (item.state == BrowserDownloadState.PAUSED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = item.message.ifBlank {
                    if (item.state == BrowserDownloadState.INSTALLED) "SHA-256 verified for system and vendor." else ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (item.state == BrowserDownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.state == BrowserDownloadState.INSTALLED) {
                Text("SHA-256 check passed on both images.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

@Composable
private fun GsiGroupCard(
    group: RomGroup,
    downloads: Map<String, GsiDownloadUi>,
    onDownload: (RomArtifact) -> Unit,
    onPause: (RomArtifact) -> Unit,
    onResume: (RomArtifact) -> Unit,
    onMakeGsiBox: (RomArtifact) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ZealCard(
        contentPadding = PaddingValues(0.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.animateContentSize(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(group.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text("${group.latest.size + group.older.size} builds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(group.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        group.latest.forEachIndexed { index, artifact ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 18.dp))
            GsiArtifactRow(artifact, downloads[artifact.id], onDownload, onPause, onResume, onMakeGsiBox)
        }
        if (group.older.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.padding(horizontal = 10.dp),
            ) {
                Text(
                    if (expanded) "Hide ${group.older.size} older build${if (group.older.size == 1) "" else "s"}"
                    else "Show ${group.older.size} older build${if (group.older.size == 1) "" else "s"}",
                    fontWeight = FontWeight.Bold,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    group.older.forEach { artifact ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), modifier = Modifier.padding(horizontal = 18.dp))
                        GsiArtifactRow(artifact, downloads[artifact.id], onDownload, onPause, onResume, onMakeGsiBox)
                    }
                }
            }
        }
    }
}

@Composable
private fun GsiArtifactRow(
    artifact: RomArtifact,
    item: GsiDownloadUi?,
    onDownload: (RomArtifact) -> Unit,
    onPause: (RomArtifact) -> Unit,
    onResume: (RomArtifact) -> Unit,
    onMakeGsiBox: (RomArtifact) -> Unit,
) {
    val state = item?.state ?: BrowserDownloadState.NOT_DOWNLOADED
    val warning = artifact.bootState != RomBootState.PAIR_ON_PAPER
    val noteContainer = if (artifact.bootState == RomBootState.PAIR_ON_PAPER) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
    }
    val noteContent = if (artifact.bootState == RomBootState.PAIR_ON_PAPER) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    ZealPill(
                        artifact.variant,
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(artifact.version, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "${artifact.androidLabel} · API ${artifact.apiLevel} · ${artifact.releaseDate} · ${formatSize(artifact.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(artifact.sourceLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            when (state) {
                BrowserDownloadState.DOWNLOADING -> IconButton(onClick = { onPause(artifact) }) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause download")
                }
                BrowserDownloadState.PAUSED, BrowserDownloadState.FAILED ->
                    ZealTonalButton(if (state == BrowserDownloadState.FAILED) "Retry" else "Resume", onClick = { onResume(artifact) }, icon = Icons.Filled.PlayArrow)
                BrowserDownloadState.INSTALLED -> ZealTonalButton("Make GSI box", onClick = { onMakeGsiBox(artifact) }, icon = Icons.Outlined.Storage)
                else -> ZealTonalButton("Download", onClick = { onDownload(artifact) }, icon = Icons.Filled.Download)
            }
        }
        Text(
            artifact.filename,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(noteContainer).padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = noteContent,
                modifier = Modifier.size(16.dp).padding(top = 1.dp),
            )
            Text(
                artifact.bootNote,
                style = MaterialTheme.typography.bodySmall,
                color = noteContent,
            )
        }
        if (state != BrowserDownloadState.NOT_DOWNLOADED && state != BrowserDownloadState.INSTALLED) {
            LinearProgressIndicator(
                progress = { item?.fraction?.coerceIn(0f, 1f) ?: 0f },
                modifier = Modifier.fillMaxWidth().height(7.dp),
                color = if (state == BrowserDownloadState.PAUSED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
            )
        }
        item?.message?.takeIf { it.isNotBlank() }?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = if (state == BrowserDownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state == BrowserDownloadState.INSTALLED) {
            Text(
                "Ready. Tap Make GSI box; Zeal checks SHA-256 and unpacks .img.xz before packing.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        } else if (warning && state == BrowserDownloadState.NOT_DOWNLOADED) {
            Text("Download only · manual import", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun LocalRomCard(rom: ROMImage, onOpen: () -> Unit, onDelete: () -> Unit) {
    ZealCard(onClick = onOpen, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(rom.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(rom.androidVersion.ifBlank { "Android" } + " · API " + rom.apiLevel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete image") }
        }
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format("%.2f GB", mb / 1024.0) else String.format("%.0f MB", mb)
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
    onPickSaved: (RomArtifact) -> Unit,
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
    val api = state.apiLevel.trim().toIntOrNull()
    val autoNote = GsiVendorChooser.autoNote(api)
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
                    if (state.savedGsis.isNotEmpty()) {
                        Text("Saved GSI downloads (no file picker needed)", style = MaterialTheme.typography.labelLarge)
                        state.savedGsis.forEach { saved ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        "${saved.artifact.romName} ${saved.artifact.version} ${saved.artifact.variant}",
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                    Text(
                                        "${saved.file.name} · ${saved.sizeBytes / (1024 * 1024)} MB · API ${saved.artifact.apiLevel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                TextButton(onClick = { onPickSaved(saved.artifact) }) { Text("Use") }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                    PickedImageRow("system.img", state.system, "Required: saved GSI or .img / .img.xz", onPick = { systemPicker.launch(arrayOf("*/*")) })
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
                        autoNote = autoNote,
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
                            "For a saved download Zeal checks the file SHA-256 before packing and unpacks .img.xz " +
                            "on the phone into a staged system.img. The image must be an ext4 or Android sparse ext4 image; " +
                            "other formats get a clear error. With a vendor image, Zeal reads the API levels and ABIs from " +
                            "both images and refuses the pair unless both are arm64-v8a only, the vendor is a Waydroid vendor " +
                            "(brand and board platform waydroid), and the GSI API equals the vendor SDK or is one level newer " +
                            "in the same major version (for example 33/34 or 37/38). A passing pair is shown as " +
                            "\"pairs on paper, boot not tested\". Android 16 (API 36) cannot pair with the API 37 " +
                            "webOS-ports vendor because the GSI is older than the vendor.",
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
private fun VendorSwitchRow(
    checked: Boolean,
    hasPickedVendor: Boolean,
    onChange: (Boolean) -> Unit,
    autoNote: String = "On by default. Uses the MAINLINE arm64_only vendor from the Waydroid OTA.",
) {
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
                    autoNote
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
