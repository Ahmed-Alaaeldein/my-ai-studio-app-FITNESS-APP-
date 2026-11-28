package com.example.healthconnect.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.healthconnect.domain.HEALTH_CONNECT_PLAY_STORE_URI
import com.example.healthconnect.domain.HealthConnectMetric
import com.example.healthconnect.domain.HealthConnectUiState
import com.example.healthconnect.domain.formatActiveCaloriesNumber
import com.example.healthconnect.domain.formatStepsCount
import com.example.healthconnect.domain.formatUpdatedTime
import com.example.healthconnect.domain.isLoadingState
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardElevation
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8
import kotlinx.coroutines.launch
import java.time.ZoneId

@Composable
fun HealthConnectScreen(
    viewModel: HealthConnectViewModel,
    onNavigateBack: () -> Unit,
    onShowMessage: suspend (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val permissionContract = remember(viewModel) {
        viewModel.createPermissionRequestContract()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = permissionContract
    ) { granted ->
        viewModel.onPermissionResult(granted)
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onScreenActive()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    HealthConnectScreenContent(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onConnectClick = {
            permissionLauncher.launch(viewModel.requiredPermissions())
        },
        onInstallOrUpdateClick = {
            openPlayStoreForHealthConnect(context) { msg ->
                coroutineScope.launch { onShowMessage(msg) }
            }
        },
        onOpenSettingsClick = {
            openHealthConnectSettings(
                context = context,
                intent = viewModel.createHealthConnectSettingsIntent()
            ) { msg ->
                coroutineScope.launch { onShowMessage(msg) }
            }
        },
        onRefreshClick = viewModel::refresh,
        modifier = modifier
    )
}

@Composable
fun HealthConnectScreenContent(
    uiState: HealthConnectUiState,
    onNavigateBack: () -> Unit,
    onConnectClick: () -> Unit,
    onInstallOrUpdateClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    onRefreshClick: () -> Unit,
    zoneId: ZoneId = ZoneId.systemDefault(),
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing16, vertical = Spacing8),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = ScreenMaxWidth)
                .testTag("health_connect_screen")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .size(MinTouchTarget)
                        .testTag("health_connect_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.width(Spacing8))

                Text(
                    text = stringResource(R.string.title_health_connect),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (uiState.isLoadingState()) {
                Spacer(modifier = Modifier.height(Spacing8))
                LinearProgressIndicator(
                    progress = { 0.5f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("health_connect_loading_indicator")
                )
            }

            Spacer(modifier = Modifier.height(Spacing16))

            when (uiState) {
                HealthConnectUiState.NotAvailableOnDevice -> {
                    StatusInfoCard(
                        title = stringResource(R.string.health_connect_unavailable_title),
                        body = stringResource(R.string.health_connect_unavailable_body),
                        testTag = "health_connect_not_available_card"
                    )
                }

                HealthConnectUiState.UpdateRequired -> {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_update_required_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.health_connect_update_required_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.health_connect_update_required_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onInstallOrUpdateClick,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_install_update_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_install_or_update))
                            }
                        }
                    }
                }

                is HealthConnectUiState.NeedsPermission -> {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_needs_permission_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.health_connect_rationale_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.health_connect_rationale_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onConnectClick,
                                enabled = !uiState.isLoading,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_connect_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_connect))
                            }
                        }
                    }
                }

                is HealthConnectUiState.PermissionDenied -> {
                    val missingNames = buildList {
                        if (HealthConnectMetric.STEPS in uiState.missingPermissions) {
                            add(stringResource(R.string.health_connect_permission_steps))
                        }
                        if (HealthConnectMetric.ACTIVE_CALORIES_BURNED in uiState.missingPermissions) {
                            add(stringResource(R.string.health_connect_permission_active_calories))
                        }
                    }.joinToString(", ")

                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_permission_denied_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing8)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = stringResource(R.string.health_connect_permission_denied_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            if (missingNames.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.health_connect_permission_denied_missing_label,
                                        missingNames
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("health_connect_missing_permissions_text")
                                )
                            }
                            Text(
                                text = stringResource(R.string.health_connect_permission_denied_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onConnectClick,
                                enabled = !uiState.isLoading,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_connect_again_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_connect_again))
                            }
                            OutlinedButton(
                                onClick = onOpenSettingsClick,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_open_settings_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_open_settings))
                            }
                        }
                    }
                }

                is HealthConnectUiState.LoadedWithData -> {
                    val stepsDisplay = uiState.totals.steps?.let { formatStepsCount(it) }
                        ?: stringResource(R.string.health_connect_metric_not_available)
                    val caloriesDisplay = uiState.totals.activeCaloriesKcal?.let { kcal ->
                        stringResource(
                            R.string.health_connect_active_calories_value,
                            formatActiveCaloriesNumber(kcal)
                        )
                    } ?: stringResource(R.string.health_connect_metric_not_available)
                    val updatedAtText = formatUpdatedTime(
                        instant = uiState.totals.readTimestamp,
                        zoneId = zoneId
                    )

                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_summary_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.health_connect_today_summary_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(Spacing4)) {
                                Text(
                                    text = stringResource(R.string.health_connect_steps_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stepsDisplay,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("health_connect_steps_value")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(verticalArrangement = Arrangement.spacedBy(Spacing4)) {
                                Text(
                                    text = stringResource(R.string.health_connect_active_calories_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = caloriesDisplay,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("health_connect_calories_value")
                                )
                            }

                            Text(
                                text = stringResource(R.string.health_connect_updated_at, updatedAtText),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("health_connect_updated_at")
                            )

                            if (uiState.totals.dataOrigins.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.health_connect_sources_caption,
                                        uiState.totals.dataOrigins.joinToString(", ")
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("health_connect_sources_caption")
                                )
                            }

                            Button(
                                onClick = onRefreshClick,
                                enabled = !uiState.isLoading,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Text(text = stringResource(R.string.health_connect_action_refresh))
                            }

                            OutlinedButton(
                                onClick = onOpenSettingsClick,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_open_settings_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_open_settings))
                            }
                        }
                    }
                }

                is HealthConnectUiState.NoDataToday -> {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_no_data_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Text(
                                text = stringResource(R.string.health_connect_no_data_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.health_connect_no_data_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onRefreshClick,
                                enabled = !uiState.isLoading,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(Spacing8))
                                Text(text = stringResource(R.string.health_connect_action_refresh))
                            }
                            OutlinedButton(
                                onClick = onOpenSettingsClick,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_open_settings_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_open_settings))
                            }
                        }
                    }
                }

                is HealthConnectUiState.ReadError -> {
                    Card(
                        shape = CardShape,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
                        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_connect_error_card")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing16),
                            verticalArrangement = Arrangement.spacedBy(Spacing12)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing8)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = stringResource(R.string.health_connect_error_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                text = stringResource(R.string.health_connect_error_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onRefreshClick,
                                enabled = !uiState.isLoading,
                                shape = CardShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = MinTouchTarget)
                                    .testTag("health_connect_retry_button")
                            ) {
                                Text(text = stringResource(R.string.health_connect_action_retry))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Spacing16))

            PrivacyNoticeCard()

            Spacer(modifier = Modifier.height(Spacing24))
        }
    }
}

@Composable
private fun StatusInfoCard(
    title: String,
    body: String,
    testTag: String
) {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = CardElevation),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrivacyNoticeCard() {
    Card(
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("health_connect_privacy_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing8)
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.health_connect_privacy_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.health_connect_privacy_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun openPlayStoreForHealthConnect(
    context: Context,
    onFailure: (String) -> Unit
) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setPackage("com.android.vending")
        data = Uri.parse(HEALTH_CONNECT_PLAY_STORE_URI)
        putExtra("overlay", true)
        putExtra("callerId", context.packageName)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(HEALTH_CONNECT_PLAY_STORE_URI))
        try {
            context.startActivity(fallbackIntent)
        } catch (_: Exception) {
            onFailure(context.getString(R.string.health_connect_play_store_unavailable))
        }
    } catch (_: Exception) {
        onFailure(context.getString(R.string.health_connect_play_store_unavailable))
    }
}

internal fun openHealthConnectSettings(
    context: Context,
    intent: Intent,
    onFailure: (String) -> Unit
) {
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        onFailure(context.getString(R.string.health_connect_settings_unavailable))
    }
}
