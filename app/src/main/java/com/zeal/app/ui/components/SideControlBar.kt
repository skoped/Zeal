package com.zeal.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Square
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zeal.app.domain.SideBarState
import kotlin.math.roundToInt

// Floating side control bar over the guest display. The edge tab is draggable up/down,
// opens with a spring (Animatable + spring damping) and slides/fades the button panel out.
// Only the tab and the open panel take touches; the rest of the overlay is not clickable.
@Composable
fun SideControlBar(
    state: SideBarState,
    onExpandedChange: (Boolean) -> Unit,
    onPositionChange: (Float) -> Unit,
    onPower: () -> Unit,
    onVolumeUp: () -> Unit,
    onVolumeDown: () -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onRecents: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val progress = remember { Animatable(if (state.expanded) 1f else 0f) }

    LaunchedEffect(state.expanded) {
        progress.animateTo(
            targetValue = if (state.expanded) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxHeightPx = constraints.maxHeight.toFloat()
        val tabHeightPx = with(density) { 64.dp.toPx() }
        val barHeightPx = with(density) { 196.dp.toPx() }
        val hiddenShift = with(density) { 170.dp.toPx() }
        var localFraction by remember(state.positionFraction) { mutableFloatStateOf(state.positionFraction) }

        if (progress.value > 0.01f || state.expanded) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, ((maxHeightPx - barHeightPx).coerceAtLeast(0f) * localFraction.coerceIn(0f, 1f)).roundToInt()) }
                    .padding(end = 10.dp)
                    .graphicsLayer {
                        translationX = (1f - progress.value) * hiddenShift
                        alpha = progress.value.coerceIn(0f, 1f)
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row {
                        BarButton(Icons.Filled.PowerSettingsNew, "Power", onPower)
                        BarButton(Icons.Filled.VolumeUp, "Vol+", onVolumeUp)
                    }
                    Row {
                        BarButton(Icons.Filled.VolumeDown, "Vol-", onVolumeDown)
                        BarButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                    }
                    Row {
                        BarButton(Icons.Filled.Home, "Home", onHome)
                        BarButton(Icons.Filled.Square, "Recents", onRecents)
                    }
                    BarButton(Icons.Filled.Settings, "Zeal settings", onSettings)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(0, ((maxHeightPx - tabHeightPx).coerceAtLeast(0f) * localFraction.coerceIn(0f, 1f)).roundToInt()) }
                .width(24.dp)
                .height(64.dp)
                .pointerInput(state.expanded) {
                    detectTapGestures(onTap = { onExpandedChange(!state.expanded) })
                }
                .pointerInput(maxHeightPx, tabHeightPx) {
                    detectVerticalDragGestures(
                        onDragStart = {},
                        onDragEnd = { onPositionChange(localFraction) },
                        onDragCancel = { onPositionChange(localFraction) },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val range = (maxHeightPx - tabHeightPx).coerceAtLeast(1f)
                            localFraction = (localFraction + dragAmount / range).coerceIn(0f, 1f)
                        },
                    )
                },
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.65f))
                ) {}
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(52.dp).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.height(16.dp),
        )
    }
}
