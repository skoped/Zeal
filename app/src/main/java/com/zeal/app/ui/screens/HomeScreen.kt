package com.zeal.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zeal.app.data.models.VMInstance
import com.zeal.app.ui.components.InstanceCard
import com.zeal.app.ui.theme.ZealCard
import com.zeal.app.ui.theme.ZealCardShape
import com.zeal.app.ui.theme.ZealHeroShape
import com.zeal.app.ui.theme.ZealLimitTile
import com.zeal.app.ui.theme.ZealPill
import com.zeal.app.ui.theme.ZealPrimaryButton
import com.zeal.app.ui.theme.ZealSectionHeading
import com.zeal.app.ui.theme.ZealTopBar
import com.zeal.app.ui.theme.ZealTonalButton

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
                title = "Instances",
                subtitle = when {
                    instances.isEmpty() -> "Your Android boxes"
                    instances.size == 1 -> "1 box ready"
                    else -> "${instances.size} boxes ready"
                },
            )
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
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "start-strip") {
                        ZealCard(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Want another Android?",
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(
                                        text = "Add an official Waydroid image in one tap.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                                ZealTonalButton(
                                    text = "Get Android",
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
        modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ZealCard(
            shape = ZealHeroShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            contentPadding = PaddingValues(28.dp),
            border = false,
        ) {
            ZealPill(
                text = "ANDROID IN A BOX",
                container = MaterialTheme.colorScheme.primary,
                content = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = "Another Android,\nright on your phone.",
                style = MaterialTheme.typography.displaySmall,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Zeal runs a virtual Android guest beside your phone. Pick an image and start it when you want.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f),
            )
            Spacer(Modifier.height(24.dp))
            ZealPrimaryButton(
                text = "Get Android",
                onClick = onGetAndroid,
                icon = Icons.Filled.Download,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        ZealSectionHeading(title = "What to know", eyebrow = "Before you start")
        ZealCard(contentPadding = PaddingValues(18.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ZealLimitTile("Root", "Not needed", Modifier.weight(1f))
                ZealLimitTile("Reboot", "Not needed", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ZealLimitTile("32-bit apps", "Not supported", Modifier.weight(1f))
                ZealLimitTile("GPU", "Experimental", Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Works best on arm64 phones. A few phones block the guest; Zeal tells you clearly if that happens.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ZealCard(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                        text = "Import a .vrom or system image from the ROMs tab.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
