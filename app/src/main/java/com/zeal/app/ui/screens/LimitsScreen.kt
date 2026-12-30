package com.zeal.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zeal.app.R
import com.zeal.app.ui.theme.ZealCardShape
import com.zeal.app.ui.theme.ZealTopBar

// Offline, read-only page: what Zeal cannot do yet. Every text comes from res/values/strings.xml.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimitsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        topBar = {
            ZealTopBar(
                title = stringResource(R.string.limits_title),
                subtitle = "What Zeal can and cannot do yet",
                onBack = onBack,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.limits_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            LimitSection(
                title = stringResource(R.string.limits_networking_title),
                body = stringResource(R.string.limits_networking_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_storage_title),
                body = stringResource(R.string.limits_storage_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_apps32_title),
                body = stringResource(R.string.limits_apps32_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_snapshots_title),
                body = stringResource(R.string.limits_snapshots_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_phantom_title),
                body = stringResource(R.string.limits_phantom_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_gpu_title),
                body = stringResource(R.string.limits_gpu_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_pagesize_title),
                body = stringResource(R.string.limits_pagesize_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_pairing_title),
                body = stringResource(R.string.limits_pairing_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_concurrency_title),
                body = stringResource(R.string.limits_concurrency_body),
            )
            LimitSection(
                title = stringResource(R.string.limits_untested_title),
                body = stringResource(R.string.limits_untested_body),
            )
        }
    }
}

@Composable
private fun LimitSection(title: String, body: String) {
    Surface(
        shape = ZealCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
