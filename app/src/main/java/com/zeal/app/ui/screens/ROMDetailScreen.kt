package com.zeal.app.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeal.app.data.models.AbiCompat
import com.zeal.app.data.models.ROMDownloadState
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealHeroShape
import com.zeal.app.ui.theme.ZealOutlinedButton
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealTopBar
import com.zeal.app.ui.viewmodel.ROMDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ROMDetailScreen(
    romId: String,
    onBack: () -> Unit,
    onCreateInstance: (String) -> Unit,
    modifier: Modifier = Modifier,
    vm: ROMDetailViewModel = hiltViewModel(),
) {
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val hostAbis = remember { Build.SUPPORTED_ABIS.toList() }
    LaunchedEffect(romId) { vm.load(romId) }
    val deleteError by vm.deleteError.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(deleteError) {
        deleteError?.let {
            snackbarHost.showSnackbar(it)
            vm.clearDeleteError()
        }
    }

    Scaffold(
        topBar = {
            ZealTopBar(
                title = uiState.rom?.displayName ?: "Android image",
                subtitle = "Image details and actions",
                onBack = onBack,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHost) },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier,
    ) { padding ->
        val rom = uiState.rom
        if (rom == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ZealCard(
                shape = ZealHeroShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                border = false,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ZealPill(
                        text = "Android ${rom.androidVersion}",
                        container = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    ZealPill(
                        text = if (rom.isDownloaded) "Installed" else "Not installed",
                        container = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = rom.description,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            ZealCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DetailRow("Android version", rom.androidVersion)
                    DetailRow("API level", rom.apiLevel.toString())
                    DetailRow("Size", formatBytes(rom.sizeBytes))
                    DetailRow("32-bit app support", if (rom.has32BitSupport) "Yes" else "No")
                    DetailRow("Released", rom.releaseDate)
                }
            }

            ZealCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "GUEST ABIS ON THIS DEVICE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    rom.supportedAbis.forEach { abi ->
                        val runMode = AbiCompat.hostCanRun(abi, hostAbis)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(abi, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                runMode.name.lowercase().replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = when (runMode) {
                                    AbiCompat.RunMode.NATIVE -> MaterialTheme.colorScheme.primary
                                    AbiCompat.RunMode.QEMU -> MaterialTheme.colorScheme.tertiary
                                    AbiCompat.RunMode.UNAVAILABLE -> MaterialTheme.colorScheme.error
                                },
                            )
                        }
                    }
                }
            }

            val unavailable = uiState.runMode == AbiCompat.RunMode.UNAVAILABLE
            when {
                unavailable -> Text(
                    "This image is not compatible with your device's CPU architecture.",
                    color = MaterialTheme.colorScheme.error,
                )
                rom.isDownloaded -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ZealOutlinedButton(
                        text = "Delete",
                        onClick = vm::delete,
                        icon = Icons.Filled.Delete,
                        modifier = Modifier.weight(1f),
                    )
                    ZealPrimaryButton(
                        text = "Create box",
                        onClick = { onCreateInstance(rom.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                uiState.progress?.state == ROMDownloadState.DOWNLOADING -> {
                    val pct = uiState.progress?.progressPercent ?: 0
                    ZealCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(
                                progress = { (uiState.progress?.progressFraction ?: 0f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("Downloading, $pct%", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                else -> ZealPrimaryButton(
                    text = "Download (${formatBytes(rom.sizeBytes)})",
                    onClick = vm::download,
                    icon = Icons.Filled.Download,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.0f MB".format(bytes / 1_048_576.0)
    else -> "$bytes B"
}
