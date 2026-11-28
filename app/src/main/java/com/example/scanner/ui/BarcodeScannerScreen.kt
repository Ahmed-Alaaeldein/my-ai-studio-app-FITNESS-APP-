package com.example.scanner.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.customfoods.domain.ManualBarcodeError
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.diary.data.MealType
import com.example.ui.theme.CardBorderWidth
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing8

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BarcodeScannerScreen(
    viewModel: BarcodeScannerViewModel,
    onClose: () -> Unit,
    onFoodFound: (foodId: String, meal: MealType?, epochDay: Long?) -> Unit,
    onBarcodePicked: (barcode: String) -> Unit,
    onCreateCustomFoodWithBarcode: (barcode: String) -> Unit,
    cameraPreviewContent: (@Composable (
        isAnalyzing: Boolean,
        torchEnabled: Boolean,
        onBarcodeDetected: (rawValue: String?, format: ScannedBarcodeFormat) -> Unit,
        onLifecycleStop: () -> Unit,
        onCameraUnavailable: () -> Unit,
        modifier: Modifier
    ) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var cameraUnavailable by remember { mutableStateOf(false) }

    // System Back closes scanner cleanly from every state (rationale, denied, camera, loading, not-found).
    BackHandler {
        onClose()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val activity = context.findActivity()
        val showRationale = if (activity != null) {
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
        } else {
            true
        }
        viewModel.onPermissionResult(granted = granted, shouldShowRationale = showRationale)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.syncInitialPermission(granted)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                viewModel.syncInitialPermission(granted)
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onDisableTorch()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.onDisableTorch()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.scanOutcome) {
        when (val outcome = uiState.scanOutcome) {
            is ScanLookupOutcome.FoundFood -> {
                onFoodFound(outcome.foodId, uiState.meal, uiState.epochDay)
            }
            is ScanLookupOutcome.PickedBarcode -> {
                onBarcodePicked(outcome.barcode)
            }
            else -> Unit
        }
    }

    val previewOutcome = uiState.scanOutcome as? ScanLookupOutcome.OnlineProductPreview
    if (previewOutcome != null) {
        OnlineFoodPreviewScreen(
            product = previewOutcome.product,
            isSaving = uiState.isSavingOnlineProduct,
            duplicateBarcodeError = uiState.saveDuplicateError,
            saveError = uiState.saveError,
            onSaveAndLog = viewModel::onSavePreviewedProduct,
            onOpenExistingDuplicate = viewModel::onOpenExistingDuplicateFood,
            onDismissSaveError = viewModel::onDismissSaveError,
            onScanAgain = viewModel::onScanAgain
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_barcode_scanner),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(MinTouchTarget)
                            .testTag("scanner_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.content_desc_close_scanner)
                        )
                    }
                },
                actions = {
                    if (uiState.permissionState == CameraPermissionUiState.GRANTED && !cameraUnavailable) {
                        IconButton(
                            onClick = { viewModel.onToggleTorch() },
                            modifier = Modifier
                                .size(MinTouchTarget)
                                .testTag("scanner_torch_button")
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (uiState.torchEnabled) R.drawable.ic_flashlight_on else R.drawable.ic_flashlight_off
                                ),
                                contentDescription = stringResource(R.string.content_desc_toggle_torch),
                                tint = if (uiState.torchEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = ScreenMaxWidth)
            ) {
                if (uiState.permissionState == CameraPermissionUiState.GRANTED && !cameraUnavailable) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        if (cameraPreviewContent != null) {
                            cameraPreviewContent(
                                uiState.isCameraAnalyzingActive,
                                uiState.torchEnabled,
                                { raw, format -> viewModel.onCameraBarcodeDetected(raw, format) },
                                { viewModel.onDisableTorch() },
                                { cameraUnavailable = true },
                                Modifier.fillMaxSize()
                            )
                        } else {
                            CameraBarcodePreview(
                                isAnalyzing = uiState.isCameraAnalyzingActive,
                                torchEnabled = uiState.torchEnabled,
                                onBarcodeDetected = { raw, format ->
                                    viewModel.onCameraBarcodeDetected(raw, format)
                                },
                                onLifecycleStop = { viewModel.onDisableTorch() },
                                onCameraUnavailable = { cameraUnavailable = true },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        val frameColor = MaterialTheme.colorScheme.primary
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("scanner_framing_guide")
                        ) {
                            val boxWidth = (size.width * 0.72f).coerceAtMost(size.height * 0.72f)
                            val boxHeight = (boxWidth * 0.62f).coerceAtMost(size.height * 0.65f)
                            val left = (size.width - boxWidth) / 2f
                            val top = (size.height - boxHeight) / 2f
                            drawRoundRect(
                                color = frameColor,
                                topLeft = Offset(left, top),
                                size = Size(boxWidth, boxHeight),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(Spacing12),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = Spacing16, vertical = Spacing12)
                        ) {
                            val outcome = uiState.scanOutcome
                            if (outcome is ScanLookupOutcome.LookingUp) {
                                Row(
                                    modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing8),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing8)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = stringResource(R.string.scanner_looking_up, outcome.barcode),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    TextButton(
                                        onClick = viewModel::onCancelLookup,
                                        modifier = Modifier
                                            .heightIn(min = MinTouchTarget)
                                            .testTag("scanner_cancel_lookup_button")
                                    ) {
                                        Text(stringResource(R.string.action_cancel_lookup))
                                    }
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.scanner_framing_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = Spacing12, vertical = Spacing8)
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(Spacing16),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        PermissionOrUnavailableCard(
                            permissionState = uiState.permissionState,
                            cameraUnavailable = cameraUnavailable,
                            canRetry = uiState.canRetryPermissionRequest,
                            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            onOpenSettings = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        )
                    }
                }

                // Permanent manual barcode entry panel
                ManualBarcodeEntryPanel(
                    mode = uiState.mode,
                    text = uiState.manualBarcodeText,
                    manualError = uiState.manualInputError,
                    isLookingUp = uiState.scanOutcome is ScanLookupOutcome.LookingUp,
                    onTextChanged = viewModel::onManualBarcodeChanged,
                    onSubmit = viewModel::onManualSubmit
                )
            }

            // In-hierarchy dialog cards so BackHandler closes scanner cleanly from modal outcomes
            when (val outcome = uiState.scanOutcome) {
                is ScanLookupOutcome.NotFound -> {
                    NotFoundBarcodeModal(
                        barcode = outcome.barcode,
                        checkedOnline = outcome.checkedOnline,
                        onCreateCustomFood = {
                            onCreateCustomFoodWithBarcode(outcome.barcode)
                        },
                        onScanAgain = {
                            viewModel.onScanAgain()
                        }
                    )
                }
                is ScanLookupOutcome.OnlineLookupErrorOutcome -> {
                    OnlineLookupErrorModal(
                        barcode = outcome.barcode,
                        error = outcome.error,
                        rateLimitCooldownSeconds = uiState.rateLimitCooldownSecondsRemaining,
                        onRetry = viewModel::onRetryLookup,
                        onCreateCustomFood = {
                            onCreateCustomFoodWithBarcode(outcome.barcode)
                        },
                        onScanAgain = viewModel::onScanAgain
                    )
                }
                is ScanLookupOutcome.LookingUp -> {
                    // When camera preview is not visible (permission denied/rationale/unavailable),
                    // still show an in-progress banner/overlay so manual online lookups show progress + Cancel.
                    if (uiState.permissionState != CameraPermissionUiState.GRANTED || cameraUnavailable) {
                        LookingUpOverlayModal(
                            barcode = outcome.barcode,
                            onCancel = viewModel::onCancelLookup
                        )
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun PermissionOrUnavailableCard(
    permissionState: CameraPermissionUiState,
    cameraUnavailable: Boolean,
    canRetry: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(
                when {
                    cameraUnavailable -> "scanner_unavailable_card"
                    permissionState == CameraPermissionUiState.RATIONALE -> "scanner_rationale_card"
                    else -> "scanner_denied_card"
                }
            ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(CardBorderWidth, MaterialTheme.colorScheme.outlineVariant),
        shape = CardShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing16),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_barcode_scanner),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            when {
                cameraUnavailable -> {
                    Text(
                        text = stringResource(R.string.scanner_camera_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                permissionState == CameraPermissionUiState.RATIONALE -> {
                    Text(
                        text = stringResource(R.string.scanner_rationale_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.scanner_rationale_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onRequestPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_allow_camera_button")
                    ) {
                        Text(stringResource(R.string.action_allow_camera))
                    }
                }
                else -> {
                    Text(
                        text = stringResource(R.string.scanner_denied_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.scanner_denied_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_open_settings_button")
                    ) {
                        Text(stringResource(R.string.action_open_settings))
                    }
                    if (canRetry) {
                        OutlinedButton(
                            onClick = onRequestPermission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = MinTouchTarget)
                                .testTag("scanner_retry_permission_button")
                        ) {
                            Text(stringResource(R.string.action_try_again))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualBarcodeEntryPanel(
    mode: BarcodeScanMode,
    text: String,
    manualError: ManualBarcodeError?,
    isLookingUp: Boolean,
    onTextChanged: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scanner_manual_panel")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing16, vertical = Spacing12)
        ) {
            val fontScale = LocalDensity.current.fontScale
            val stack = maxWidth < 300.dp || (fontScale >= 1.3f && maxWidth < 448.dp)
            val submitLabel = stringResource(
                if (mode == BarcodeScanMode.PICK_FOR_CUSTOM_FOOD) R.string.action_use_barcode
                else R.string.action_find_barcode
            )
            val errorText = when (manualError) {
                ManualBarcodeError.Empty -> stringResource(R.string.scanner_manual_error_empty)
                ManualBarcodeError.InvalidCheckDigit -> stringResource(R.string.scanner_manual_error_check_digit)
                null -> null
            }

            val field: @Composable (Modifier) -> Unit = { mod ->
                OutlinedTextField(
                    value = text,
                    onValueChange = onTextChanged,
                    label = { Text(stringResource(R.string.scanner_manual_label)) },
                    placeholder = { Text(stringResource(R.string.scanner_manual_hint)) },
                    isError = errorText != null,
                    supportingText = if (errorText != null) {
                        {
                            Text(
                                text = errorText,
                                modifier = Modifier.testTag("scanner_manual_error")
                            )
                        }
                    } else null,
                    trailingIcon = if (text.isNotEmpty()) {
                        {
                            IconButton(onClick = { onTextChanged("") }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.action_clear_barcode)
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    modifier = mod.testTag("scanner_manual_input")
                )
            }

            if (stack) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    field(Modifier.fillMaxWidth())
                    Button(
                        onClick = onSubmit,
                        enabled = !isLookingUp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_manual_submit_button")
                    ) {
                        Text(submitLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing8),
                    verticalAlignment = Alignment.Top
                ) {
                    field(Modifier.weight(1f))
                    Button(
                        onClick = onSubmit,
                        enabled = !isLookingUp,
                        modifier = Modifier
                            .padding(top = Spacing8)
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_manual_submit_button")
                    ) {
                        Text(submitLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun LookingUpOverlayModal(
    barcode: String,
    onCancel: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
            .padding(Spacing24),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .testTag("scanner_looking_up_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing24),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing16)
            ) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(R.string.scanner_looking_up, barcode),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AlertDialogDefaults.textContentColor,
                    textAlign = TextAlign.Center
                )
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .testTag("scanner_cancel_lookup_button")
                ) {
                    Text(stringResource(R.string.action_cancel_lookup))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotFoundBarcodeModal(
    barcode: String,
    checkedOnline: Boolean,
    onCreateCustomFood: () -> Unit,
    onScanAgain: () -> Unit
) {
    val bodyRes = if (checkedOnline) {
        R.string.scanner_not_found_online_body
    } else {
        R.string.scanner_not_found_body
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onScanAgain
            )
            .padding(Spacing24),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("scanner_not_found_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing24),
                verticalArrangement = Arrangement.spacedBy(Spacing16)
            ) {
                Text(
                    text = stringResource(R.string.scanner_not_found_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor
                )
                Text(
                    text = stringResource(bodyRes, barcode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                    modifier = Modifier.testTag("scanner_not_found_body")
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing8, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    TextButton(
                        onClick = onScanAgain,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_not_found_scan_again_button")
                    ) {
                        Text(stringResource(R.string.action_scan_again))
                    }
                    Button(
                        onClick = onCreateCustomFood,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_not_found_create_button")
                    ) {
                        Text(stringResource(R.string.action_create_custom_food_short))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnlineLookupErrorModal(
    barcode: String,
    error: com.example.scanner.data.OnlineLookupError,
    rateLimitCooldownSeconds: Int,
    onRetry: () -> Unit,
    onCreateCustomFood: () -> Unit,
    onScanAgain: () -> Unit
) {
    val bodyRes = when (error) {
        com.example.scanner.data.OnlineLookupError.NO_CONNECTION -> R.string.scanner_online_error_no_connection
        com.example.scanner.data.OnlineLookupError.TIMEOUT -> R.string.scanner_online_error_timeout
        com.example.scanner.data.OnlineLookupError.RATE_LIMITED -> R.string.scanner_online_error_rate_limited
        com.example.scanner.data.OnlineLookupError.SERVER_ERROR -> R.string.scanner_online_error_server
        com.example.scanner.data.OnlineLookupError.INVALID_RESPONSE -> R.string.scanner_online_error_invalid
    }
    val retryEnabled = rateLimitCooldownSeconds <= 0
    val retryLabel = if (retryEnabled) {
        stringResource(R.string.action_retry)
    } else {
        stringResource(R.string.action_retry_cooldown, rateLimitCooldownSeconds)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onScanAgain
            )
            .padding(Spacing24),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("scanner_online_error_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(Spacing24),
                verticalArrangement = Arrangement.spacedBy(Spacing16)
            ) {
                Text(
                    text = stringResource(R.string.scanner_online_error_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlertDialogDefaults.titleContentColor
                )
                Text(
                    text = stringResource(bodyRes, barcode),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                    modifier = Modifier.testTag("scanner_online_error_body")
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing8, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(Spacing8)
                ) {
                    TextButton(
                        onClick = onScanAgain,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_online_error_scan_again_button")
                    ) {
                        Text(stringResource(R.string.action_scan_again))
                    }
                    OutlinedButton(
                        onClick = onCreateCustomFood,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_online_error_create_button")
                    ) {
                        Text(stringResource(R.string.action_create_custom_food_short))
                    }
                    Button(
                        onClick = onRetry,
                        enabled = retryEnabled,
                        modifier = Modifier
                            .heightIn(min = MinTouchTarget)
                            .testTag("scanner_online_error_retry_button")
                    ) {
                        Text(retryLabel)
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
