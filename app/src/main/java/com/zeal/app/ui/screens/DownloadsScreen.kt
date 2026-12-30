package com.zeal.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeal.app.domain.DownloadItem
import com.zeal.app.domain.DownloadJobState
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealTonalButton
import com.zeal.app.ui.theme.ZealTopBar

@Composable
fun DownloadsScreen(
    items: List<DownloadItem>,
    freeBytes: Long,
    onBack: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            ZealTopBar(
                title = "Downloads",
                subtitle = "Pause, resume and retry",
                onBack = onBack,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "summary") {
                ZealCard(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentPadding = PaddingValues(20.dp),
                    border = false,
                ) {
                    Text("Free space: ${formatBytes(freeBytes)}", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "One download runs at a time; the rest wait in order. Pausing keeps the partial file so Resume continues where it stopped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f),
                    )
                }
            }
            if (items.isEmpty()) {
                item(key = "empty") {
                    ZealCard(contentPadding = PaddingValues(28.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(42.dp),
                            )
                            Text("No downloads yet", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Waydroid images, system images and vendor images show up here when a download starts.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(items = items, key = { it.id }) { item ->
                    DownloadRow(item, onPause, onResume, onRetry, onRemove)
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val stateColor = when (item.state) {
        DownloadJobState.DONE -> MaterialTheme.colorScheme.primary
        DownloadJobState.DOWNLOADING -> MaterialTheme.colorScheme.tertiary
        DownloadJobState.PAUSED, DownloadJobState.QUEUED -> MaterialTheme.colorScheme.secondary
        DownloadJobState.FAILED -> MaterialTheme.colorScheme.error
    }
    ZealCard(contentPadding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${item.kind} · ${stateLabel(item.state)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ZealPill(text = stateLabel(item.state), container = stateColor.copy(alpha = 0.14f), content = stateColor)
        }
        val total = if (item.totalBytes > 0) item.totalBytes else item.expectedSize
        val fraction = if (total > 0) (item.bytesDone.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = if (item.state == DownloadJobState.PAUSED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        val line = buildString {
            append("${formatBytes(item.bytesDone)} / ${formatBytes(total)}")
            if (item.state == DownloadJobState.DOWNLOADING) {
                append(" · ${formatBytes(item.speedBytesPerSec)}/s")
            }
        }
        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (item.error.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(item.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            when (item.state) {
                DownloadJobState.DOWNLOADING, DownloadJobState.QUEUED -> {
                    ZealTonalButton(text = "Pause", onClick = { onPause(item.id) })
                }
                DownloadJobState.PAUSED -> {
                    ZealPrimaryButton(text = "Resume", onClick = { onResume(item.id) })
                }
                DownloadJobState.FAILED -> {
                    ZealPrimaryButton(text = "Retry", onClick = { onRetry(item.id) })
                }
                DownloadJobState.DONE -> {}
            }
            if (item.state == DownloadJobState.DONE || item.state == DownloadJobState.FAILED || item.state == DownloadJobState.PAUSED) {
                ZealTonalButton(text = "Remove", onClick = { onRemove(item.id) })
            }
        }
    }
}

private fun stateLabel(state: DownloadJobState): String = when (state) {
    DownloadJobState.QUEUED -> "Waiting"
    DownloadJobState.DOWNLOADING -> "Downloading"
    DownloadJobState.PAUSED -> "Paused"
    DownloadJobState.DONE -> "Done"
    DownloadJobState.FAILED -> "Failed"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> "%.1f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
