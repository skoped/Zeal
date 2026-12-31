package com.zeal.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeal.app.data.models.VMInstance
import com.zeal.app.ui.components.InstanceCard
import com.zeal.app.ui.theme.ZealButtonShape
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealHeroShape
import com.zeal.app.ui.theme.ZealLimitChip
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealSectionHeading
import com.zeal.app.ui.theme.ZealTonalButton
import com.zeal.app.ui.theme.ZealTopBar

@Composable
fun HomeScreen(
    instances: List<VMInstance>,
    onLaunchInstance: (VMInstance) -> Unit,
    onConnectInstance: (VMInstance) -> Unit,
    onStopInstance: (VMInstance) -> Unit,
    onRestartInstance: (VMInstance) -> Unit,
    notice: String? = null,
    onNoticeShown: () -> Unit = {},
    onInstanceDetail: (VMInstance) -> Unit,
    onDeleteInstance: (VMInstance) -> Unit,
    onGetAndroid: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHost = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        val text = notice ?: return@LaunchedEffect
        snackbarHost.showSnackbar(text)
        onNoticeShown()
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ZealTopBar(
                title = "Zeal",
                subtitle = when {
                    instances.isEmpty() -> "Android in a box"
                    instances.size == 1 -> "1 box ready"
                    else -> "${instances.size} boxes ready"
                },
            )
        },
        floatingActionButton = {
            if (instances.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onGetAndroid,
                    shape = ZealButtonShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Get Android", fontWeight = FontWeight.Bold) },
                )
            }
        },
        modifier = modifier,
    ) { innerPadding ->
        AnimatedContent(
            targetState = instances.isEmpty(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "homeContent",
        ) { isEmpty ->
            if (isEmpty) {
                HomeStartScreen(
                    onGetAndroid = onGetAndroid,
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "start-strip") {
                        ZealCard(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "Another Android?",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        text = "Open the ROM browser or install official Waydroid.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                                ZealTonalButton(
                                    text = "Browse",
                                    onClick = onGetAndroid,
                                    icon = Icons.Filled.Download,
                                )
                            }
                        }
                    }
                    items(items = instances, key = { it.id }) { instance ->
                        InstanceCard(
                            instance = instance,
                            onLaunchClick = onLaunchInstance,
                            onConnectClick = onConnectInstance,
                            onStopClick = onStopInstance,
                            onRestartClick = onRestartInstance,
                            onCardClick = onInstanceDetail,
                            onDeleteClick = onDeleteInstance,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeStartScreen(onGetAndroid: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Bold expressive hero with a two-tone colour sweep and one clear action.
        val heroBrush = Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.secondaryContainer,
                MaterialTheme.colorScheme.tertiaryContainer,
            ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ZealHeroShape)
                .background(heroBrush)
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ZealPill(
                    text = "ANDROID IN A BOX",
                    container = MaterialTheme.colorScheme.primary,
                    content = MaterialTheme.colorScheme.onPrimary,
                )
                ZealPill(
                    text = "M3 EXPRESSIVE",
                    container = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    content = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Another Android,\nright on your phone.",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "Zeal runs a virtual Android guest beside your phone. Pick a ROM image and start it when you want.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.84f),
            )
            Spacer(Modifier.height(4.dp))
            ZealPrimaryButton(
                text = "Browse Android ROMs",
                onClick = onGetAndroid,
                icon = Icons.Filled.Download,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ZealSectionHeading(title = "Good to know", eyebrow = "Quick limits")
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZealLimitChip("Root", "Not needed", Modifier.weight(1f))
            ZealLimitChip("Reboot", "Not needed", Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZealLimitChip("32-bit apps", "Not supported", Modifier.weight(1f))
            ZealLimitChip("GPU", "Experimental", Modifier.weight(1f))
        }

        ZealCard(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            onClick = onGetAndroid,
            contentPadding = PaddingValues(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(
                    Icons.Outlined.PhoneAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(30.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Get Android in one tap", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Official Waydroid LineageOS system + MAINLINE vendor pair, verified and ready.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f),
                    )
                }
            }
        }

        ZealCard(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentPadding = PaddingValues(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    Icons.Outlined.PhoneAndroid,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Have your own image?", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Import a .vrom, a system image, or make a GSI box from the ROMs tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
