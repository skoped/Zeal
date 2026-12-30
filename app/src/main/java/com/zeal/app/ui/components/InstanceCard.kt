package com.zeal.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeal.app.data.models.VMInstance
import com.zeal.app.data.models.VMStatus
import com.zeal.app.ui.theme.*

// Launcher-style row for an Android box instance: state, box name, RAM/disk and one
// clear primary action (Start when stopped, Open when running).
@Composable
fun InstanceCard(
    instance: VMInstance,
    onLaunchClick: (VMInstance) -> Unit,
    onConnectClick: (VMInstance) -> Unit,
    onStopClick: (VMInstance) -> Unit,
    onRestartClick: (VMInstance) -> Unit = {},
    onCardClick: (VMInstance) -> Unit,
    onDeleteClick: (VMInstance) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    val statusColor by animateColorAsState(
        targetValue = instance.status.toColor(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "statusColor",
    )
    val running = instance.status == VMStatus.RUNNING || instance.status == VMStatus.BOOTING

    Surface(
        onClick = { onCardClick(instance) },
        modifier = modifier.fillMaxWidth(),
        shape = ZealCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = instance.iconEmoji, fontSize = 27.sp)
                }
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(2.dp),
                ) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(statusColor))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = instance.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (instance.isRooted) SuChip()
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(instance.status, statusColor)
                    Text(
                        text = "Box ${instance.androidVersionDisplay}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "RAM ${instance.ramMb} MB · Disk ${instance.storageMb} MB",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when (instance.status) {
                    VMStatus.STOPPED, VMStatus.ERROR -> {
                        FilledTonalButton(
                            onClick = { onLaunchClick(instance) },
                            shape = ZealButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Start ${instance.name}", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Start", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    VMStatus.RUNNING, VMStatus.BOOTING -> {
                        Button(
                            onClick = { onConnectClick(instance) },
                            shape = ZealButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(44.dp),
                        ) {
                            Icon(Icons.Filled.Cast, contentDescription = "Open ${instance.name}", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    VMStatus.PAUSED -> {
                        FilledTonalButton(
                            onClick = { onConnectClick(instance) },
                            shape = ZealButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            modifier = Modifier.height(44.dp),
                        ) { Text("Open", style = MaterialTheme.typography.labelLarge) }
                    }
                }
                Box {
                    IconButton(onClick = { showMenu = true }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "More options",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        if (running) {
                            DropdownMenuItem(
                                text = { Text("Open display") },
                                onClick = { showMenu = false; onConnectClick(instance) },
                            )
                            DropdownMenuItem(
                                text = { Text("Stop") },
                                onClick = { showMenu = false; onStopClick(instance) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Restart") },
                            onClick = { showMenu = false; onRestartClick(instance) },
                        )
                        DropdownMenuItem(
                            text = { Text("View Details") },
                            onClick = { showMenu = false; onCardClick(instance) },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onDeleteClick(instance) },
                            enabled = instance.status == VMStatus.STOPPED,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: VMStatus, color: Color) {
    Surface(color = color.copy(alpha = 0.16f), shape = ZealPillShape) {
        Text(
            text = status.displayName(),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun SuChip() {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = ZealPillShape) {
        Text(
            text = "SU",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

fun VMStatus.toColor(): Color = when (this) {
    VMStatus.RUNNING -> VineStatusRunning
    VMStatus.STOPPED -> VineStatusStopped
    VMStatus.BOOTING -> VineStatusBooting
    VMStatus.ERROR   -> VineStatusError
    VMStatus.PAUSED  -> VineStatusPaused
}

fun VMStatus.displayName(): String = when (this) {
    VMStatus.RUNNING -> "Running"
    VMStatus.STOPPED -> "Stopped"
    VMStatus.BOOTING -> "Starting…"
    VMStatus.ERROR   -> "Failed"
    VMStatus.PAUSED  -> "Paused"
}
