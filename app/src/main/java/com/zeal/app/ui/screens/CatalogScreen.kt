package com.zeal.app.ui.screens

import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeal.app.domain.WaydroidRelease
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealCardShape
import com.zeal.app.ui.theme.ZealHeroShape
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealSectionHeading
import com.zeal.app.ui.theme.ZealTonalButton
import com.zeal.app.ui.theme.ZealTopBar
import com.zeal.app.ui.viewmodel.CatalogRunState
import com.zeal.app.ui.viewmodel.CatalogUiState

private data class UiCatalogEntry(
    val name: String,
    val android: String,
    val note: String,
)

private val uiCatalog = listOf(
    UiCatalogEntry(
        name = "crDroid 9.38 (microG GSI)",
        android = "Android 13 · Needs Waydroid-patched build",
        note = "Raw crDroid GSI was tested on Xiaomi 15 and guest init segfaulted; an adapted crDroid .vrom built with Waydroid patches is required.",
    ),
    UiCatalogEntry(
        name = "ColorOS 17 (OPPO)",
        android = "Android 16 · Needs adapted .vrom",
        note = "Official image is not container-ready. Import a skin-ROM .vrom packaged from a Waydroid/Lineage base.",
    ),
    UiCatalogEntry(
        name = "One UI 8 (Samsung)",
        android = "Android 16 · Needs adapted .vrom",
        note = "Official image is tied to Samsung vendor services; use an adapted .vrom if one is available.",
    ),
    UiCatalogEntry(
        name = "HyperOS 3 (Xiaomi)",
        android = "Android 16 · Needs adapted .vrom",
        note = "Official image needs Xiaomi vendor HALs; run an adapted .vrom instead of a stock package.",
    ),
    UiCatalogEntry(
        name = "OxygenOS 11 (OnePlus)",
        android = "Android 11 · Needs adapted .vrom",
        note = "Official OxygenOS 11 is device-bound (dynamic partitions + OnePlus vendor HALs). Use an adapted .vrom box built from a device dump.",
    ),
    UiCatalogEntry(
        name = "OriginOS 6 (vivo)",
        android = "Android 16 · Needs adapted .vrom",
        note = "Stock image is not container-ready. Import an adapted .vrom.",
    ),
    UiCatalogEntry(
        name = "Pixel · Material 3",
        android = "AOSP / GSI · Build your own .vrom",
        note = "Closest to pure AOSP UX. Package an AOSP/GSI image as a .vrom, then import it here.",
    ),
    UiCatalogEntry(
        name = "Nothing OS",
        android = "Android 15 · Needs adapted .vrom",
        note = "Monochrome launcher experience; requires a ported container-ready .vrom.",
    ),
)

@Composable
fun CatalogScreen(
    uiState: CatalogUiState,
    runState: CatalogRunState,
    autoVendor: Boolean,
    onAutoVendorChange: (Boolean) -> Unit,
    onQuickRun: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onReload: () -> Unit,
    onOpenRoms: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostIsArm64 = remember { Build.SUPPORTED_ABIS.any { it == "arm64-v8a" } }
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(runState) {
        if (runState is CatalogRunState.Error) {
            snackbarHostState.showSnackbar(runState.message)
            onClearError()
        }
    }
    val running = runState is CatalogRunState.Running

    Scaffold(
        topBar = {
            ZealTopBar(
                title = "Get Android",
                subtitle = "Official Waydroid arm64 images",
                actions = {
                    ZealTonalButton(text = "All images", onClick = onOpenRoms)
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
            item(key = "hero") {
                ZealCard(
                    shape = ZealHeroShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(26.dp),
                    border = false,
                ) {
                    ZealPill(
                        text = "ONE TAP",
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.height(18.dp))
                    Text("Android, ready to go.", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Zeal downloads the official Waydroid system and MAINLINE vendor images, checks both, and adds a ready box to ROMs.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
                    )
                    Spacer(Modifier.height(18.dp))

                    if (!hostIsArm64) {
                        Text(
                            text = "This phone is not arm64; the Waydroid arm64 image cannot run here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    val latest = uiState.latest
                    when {
                        uiState.isLoading -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                Text("Reading the official Waydroid manifests…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        uiState.loadError != null -> {
                            Text(
                                text = uiState.loadError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(12.dp))
                            ZealTonalButton("Try again", onReload, icon = Icons.Filled.Refresh)
                        }
                        latest != null -> {
                            LatestReleaseBlock(
                                release = latest,
                                autoVendor = autoVendor,
                                onAutoVendorChange = onAutoVendorChange,
                                runState = runState,
                                hostIsArm64 = hostIsArm64,
                                onQuickRun = onQuickRun,
                                onPause = onPause,
                                onResume = onResume,
                                onCancel = onCancel,
                            )
                        }
                    }
                }
            }

            item(key = "more-images") {
                ZealCard(contentPadding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("More LineageOS versions?", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (uiState.imageCount > 1) {
                                    "${uiState.imageCount} official system images are listed in the ROMs browser."
                                } else {
                                    "Every official system image and its paired vendor are in the ROMs browser."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ZealTonalButton("Open ROMs", onOpenRoms)
                    }
                }
            }

            item(key = "other-heading") {
                ZealSectionHeading(title = "Other Android skins", eyebrow = "Experimental")
            }

            items(uiCatalog, key = { it.name }) { entry ->
                ZealCard(contentPadding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        SurfaceBadge(entry.name.take(1))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(entry.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = entry.android,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = entry.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = onOpenRoms) {
                                Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Import your own .vrom")
                            }
                        }
                    }
                }
            }

            item(key = "note") {
                ZealCard(color = MaterialTheme.colorScheme.surfaceContainerLow, contentPadding = PaddingValues(18.dp)) {
                    Text(
                        text = "How to run any UI: obtain a container-ready .vrom (an Android image packaged in the Waydroid format), then open ROMs and import it. Stock OEM images need an adapted .vrom; no unofficial ROMs are bundled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SurfaceBadge(letter: String) {
    androidx.compose.material3.Surface(
        shape = ZealCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(44.dp),
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LatestReleaseBlock(
    release: WaydroidRelease,
    autoVendor: Boolean,
    onAutoVendorChange: (Boolean) -> Unit,
    runState: CatalogRunState,
    hostIsArm64: Boolean,
    onQuickRun: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(release.title, style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Version ${release.version} · Android ${release.androidVersion} (API ${release.apiLevel}) · ${release.releaseDate.ifBlank { "date unknown" }}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
        )
        Text(
            text = "System ${formatSize(release.system.sizeBytes)} + MAINLINE vendor ${formatSize(release.vendor.sizeBytes)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Also download the matching Waydroid vendor image", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "On by default. Uses the same MAINLINE arm64_only vendor source.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
            }
            Switch(checked = autoVendor, onCheckedChange = onAutoVendorChange, enabled = !runState.isRunning())
        }
        when (runState) {
            is CatalogRunState.Running -> {
                val fraction = runState.fraction
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = if (runState.retrying) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp))
                }
                Text(
                    text = runState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (runState.paused) {
                        ZealPrimaryButton("Resume", onResume, icon = Icons.Filled.PlayArrow, enabled = hostIsArm64)
                    } else {
                        ZealTonalButton("Pause", onPause, icon = Icons.Filled.Pause, enabled = hostIsArm64)
                    }
                    TextButton(onClick = onCancel) { Text("Cancel", color = MaterialTheme.colorScheme.onPrimaryContainer) }
                }
            }
            is CatalogRunState.Cancelled -> {
                Text(runState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                ZealPrimaryButton("Download & install", onQuickRun, icon = Icons.Filled.Download, enabled = hostIsArm64, modifier = Modifier.fillMaxWidth())
            }
            is CatalogRunState.Success -> {
                Text(runState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                ZealPrimaryButton("Install again", onQuickRun, icon = Icons.Filled.Download, enabled = hostIsArm64, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                ZealPrimaryButton(
                    text = "Download & install",
                    onClick = onQuickRun,
                    icon = Icons.Filled.Download,
                    enabled = hostIsArm64,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun CatalogRunState.isRunning(): Boolean = this is CatalogRunState.Running

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    else -> "$bytes B"
}
