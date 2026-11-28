package com.example.scanner.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.BarcodeCheckDigitValidator
import com.example.customfoods.domain.DuplicateBarcodeError
import com.example.customfoods.domain.ManualBarcodeError
import com.example.customfoods.domain.ManualBarcodeValidationResult
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.scanner.data.OnlineLookupError
import com.example.scanner.domain.BarcodeFrameConfirmer
import com.example.scanner.domain.BarcodeResolution
import com.example.scanner.domain.BarcodeResolver
import com.example.settings.data.AppSettings
import com.example.ui.navigation.FoodDiaryNavArgs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BarcodeScannerViewModel(
    savedStateHandle: SavedStateHandle,
    private val barcodeResolver: BarcodeResolver,
    private val customFoodsRepository: CustomFoodsRepository? = null,
    private val appSettings: AppSettings? = null,
    private val rateLimitCooldownSeconds: Int = DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS,
    private val cooldownTickMs: Long = DEFAULT_COOLDOWN_TICK_MS,
    clockMs: () -> Long = { System.currentTimeMillis() },
    confirmationWindowMs: Long = BarcodeFrameConfirmer.DEFAULT_CONFIRMATION_WINDOW_MS
) : ViewModel() {

    val mode: BarcodeScanMode = BarcodeScanMode.parse(savedStateHandle.get<String>(ARG_MODE))
    private val navDiaryArgs = FoodDiaryNavArgs.readFromSavedStateHandle(savedStateHandle)
    private val targetMeal = navDiaryArgs.first
    private val targetEpochDay = navDiaryArgs.second?.toEpochDay()

    private val _permissionState = MutableStateFlow(CameraPermissionUiState.RATIONALE)
    private val _canRetryPermission = MutableStateFlow(true)
    private val _torchEnabled = MutableStateFlow(false)
    private val _manualBarcodeText = MutableStateFlow("")
    private val _manualInputError = MutableStateFlow<ManualBarcodeError?>(null)
    private val _scanOutcome = MutableStateFlow<ScanLookupOutcome>(ScanLookupOutcome.Idle)
    private val _isSavingOnlineProduct = MutableStateFlow(false)
    private val _saveDuplicateError = MutableStateFlow<DuplicateBarcodeError?>(null)
    private val _saveError = MutableStateFlow<OnlineProductSaveError?>(null)
    private val _rateLimitCooldownRemaining = MutableStateFlow(0)

    private val onlineLookupEnabledFlow = appSettings?.onlineBarcodeLookupEnabled ?: flowOf(true)
    private val frameConfirmer = BarcodeFrameConfirmer(
        windowMs = confirmationWindowMs,
        clockMs = clockMs
    )

    private val detectionLock = Any()
    private var scanLocked: Boolean = false
    private var lookupJob: Job? = null
    private var cooldownJob: Job? = null
    private var saveJob: Job? = null

    val uiState: StateFlow<BarcodeScannerUiState> = combine(
        _permissionState,
        _canRetryPermission,
        _torchEnabled,
        _manualBarcodeText,
        _manualInputError,
        _scanOutcome,
        onlineLookupEnabledFlow,
        _isSavingOnlineProduct,
        _saveDuplicateError,
        _saveError,
        _rateLimitCooldownRemaining
    ) { values ->
        val permission = values[0] as CameraPermissionUiState
        val canRetry = values[1] as Boolean
        val torch = values[2] as Boolean
        val manualText = values[3] as String
        val manualError = values[4] as ManualBarcodeError?
        val outcome = values[5] as ScanLookupOutcome
        val onlineEnabled = values[6] as Boolean
        val saving = values[7] as Boolean
        val duplicateErr = values[8] as DuplicateBarcodeError?
        val saveErr = values[9] as OnlineProductSaveError?
        val cooldown = values[10] as Int

        BarcodeScannerUiState(
            mode = mode,
            meal = targetMeal,
            epochDay = targetEpochDay,
            permissionState = permission,
            canRetryPermissionRequest = canRetry,
            torchEnabled = torch && permission == CameraPermissionUiState.GRANTED,
            manualBarcodeText = manualText,
            manualInputError = manualError,
            onlineLookupEnabled = onlineEnabled,
            isSavingOnlineProduct = saving,
            saveDuplicateError = duplicateErr,
            saveError = saveErr,
            rateLimitCooldownSecondsRemaining = cooldown,
            scanOutcome = outcome
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = BarcodeScannerUiState(
            mode = mode,
            meal = targetMeal,
            epochDay = targetEpochDay,
            onlineLookupEnabled = appSettings?.onlineBarcodeLookupEnabled?.value ?: true
        )
    )

    fun syncInitialPermission(hasCameraPermission: Boolean) {
        if (hasCameraPermission) {
            _permissionState.value = CameraPermissionUiState.GRANTED
            _canRetryPermission.value = false
        } else if (_permissionState.value == CameraPermissionUiState.GRANTED) {
            _permissionState.value = CameraPermissionUiState.DENIED
            _torchEnabled.value = false
        }
    }

    fun onPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        if (granted) {
            _permissionState.value = CameraPermissionUiState.GRANTED
            _canRetryPermission.value = false
        } else {
            _permissionState.value = CameraPermissionUiState.DENIED
            _canRetryPermission.value = shouldShowRationale
            _torchEnabled.value = false
        }
    }

    fun onToggleTorch() {
        if (_permissionState.value == CameraPermissionUiState.GRANTED) {
            _torchEnabled.value = !_torchEnabled.value
        }
    }

    fun onDisableTorch() {
        _torchEnabled.value = false
    }

    fun onManualBarcodeChanged(newText: String) {
        _manualBarcodeText.value = newText
        if (_manualInputError.value != null) {
            _manualInputError.value = null
        }
    }

    fun onCameraBarcodeDetected(rawValue: String?, format: ScannedBarcodeFormat) {
        synchronized(detectionLock) {
            if (scanLocked) return
        }
        val validated = BarcodeCheckDigitValidator.validateScanned(rawValue, format) ?: return
        val confirmed = frameConfirmer.submit(validated) ?: return
        tryStartLookup(confirmed)
    }

    fun onCameraBarcodeDetected(rawValue: String?, isNumericRetailFormat: Boolean?) {
        if (rawValue.isNullOrBlank()) return
        val format = inferFormatFromRaw(rawValue, isNumericRetailFormat) ?: return
        onCameraBarcodeDetected(rawValue, format)
    }

    private fun inferFormatFromRaw(rawValue: String, isNumericRetailFormat: Boolean?): ScannedBarcodeFormat? {
        if (isNumericRetailFormat == false) return ScannedBarcodeFormat.QR_CODE
        val compact = BarcodeCheckDigitValidator.stripSeparators(rawValue)
        if (!compact.all { it in '0'..'9' }) {
            return if (isNumericRetailFormat == null) ScannedBarcodeFormat.QR_CODE else null
        }
        return when (compact.length) {
            13 -> ScannedBarcodeFormat.EAN_13
            12 -> ScannedBarcodeFormat.UPC_A
            8 -> if (BarcodeCheckDigitValidator.isValidEan8(compact)) {
                ScannedBarcodeFormat.EAN_8
            } else {
                ScannedBarcodeFormat.UPC_E
            }
            else -> null
        }
    }

    fun onManualSubmit() {
        when (val validation = BarcodeCheckDigitValidator.validateManualBarcode(_manualBarcodeText.value)) {
            is ManualBarcodeValidationResult.Invalid -> {
                _manualInputError.value = validation.error
            }
            is ManualBarcodeValidationResult.Valid -> {
                _manualInputError.value = null
                frameConfirmer.reset()
                tryStartLookup(validation.normalized)
            }
        }
    }

    private fun tryStartLookup(normalizedBarcode: String) {
        synchronized(detectionLock) {
            if (scanLocked) return
            scanLocked = true
        }
        _torchEnabled.value = false
        _saveDuplicateError.value = null
        _saveError.value = null

        when (mode) {
            BarcodeScanMode.PICK_FOR_CUSTOM_FOOD -> {
                _scanOutcome.value = ScanLookupOutcome.PickedBarcode(normalizedBarcode)
            }
            BarcodeScanMode.FIND_AND_LOG -> {
                launchLookup(normalizedBarcode)
            }
        }
    }

    private fun launchLookup(normalizedBarcode: String) {
        lookupJob?.cancel()
        _scanOutcome.value = ScanLookupOutcome.LookingUp(normalizedBarcode)
        lookupJob = viewModelScope.launch {
            val resolution = try {
                barcodeResolver.resolveDetailed(normalizedBarcode)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                BarcodeResolution.NotFound(barcode = normalizedBarcode, checkedOnline = false)
            }

            when (resolution) {
                is BarcodeResolution.LocalFood -> {
                    _scanOutcome.value = ScanLookupOutcome.FoundFood(
                        barcode = resolution.barcode,
                        foodId = resolution.food.id,
                        foodName = resolution.food.description
                    )
                }
                is BarcodeResolution.OnlineProduct -> {
                    _scanOutcome.value = ScanLookupOutcome.OnlineProductPreview(resolution.product)
                }
                is BarcodeResolution.NotFound -> {
                    _scanOutcome.value = ScanLookupOutcome.NotFound(
                        barcode = resolution.barcode,
                        checkedOnline = resolution.checkedOnline
                    )
                }
                is BarcodeResolution.OnlineError -> {
                    if (resolution.error == OnlineLookupError.RATE_LIMITED) {
                        startRateLimitCooldown()
                    }
                    _scanOutcome.value = ScanLookupOutcome.OnlineLookupErrorOutcome(
                        barcode = resolution.barcode,
                        error = resolution.error
                    )
                }
            }
        }
    }

    private fun startRateLimitCooldown() {
        cooldownJob?.cancel()
        _rateLimitCooldownRemaining.value = rateLimitCooldownSeconds
        if (rateLimitCooldownSeconds <= 0) return
        cooldownJob = viewModelScope.launch {
            var remaining = rateLimitCooldownSeconds
            while (remaining > 0) {
                delay(cooldownTickMs)
                remaining--
                _rateLimitCooldownRemaining.value = remaining
            }
        }
    }

    fun onCancelLookup() {
        lookupJob?.cancel()
        lookupJob = null
        frameConfirmer.reset()
        synchronized(detectionLock) {
            scanLocked = false
        }
        _scanOutcome.value = ScanLookupOutcome.Idle
    }

    fun onRetryLookup() {
        val currentError = _scanOutcome.value as? ScanLookupOutcome.OnlineLookupErrorOutcome ?: return
        if (_rateLimitCooldownRemaining.value > 0) return
        synchronized(detectionLock) {
            scanLocked = true
        }
        launchLookup(currentError.barcode)
    }

    fun onSavePreviewedProduct() {
        val preview = _scanOutcome.value as? ScanLookupOutcome.OnlineProductPreview ?: return
        val repo = customFoodsRepository ?: return
        if (_isSavingOnlineProduct.value) return

        _saveDuplicateError.value = null
        _saveError.value = null
        saveJob = viewModelScope.launch {
            _isSavingOnlineProduct.value = true
            try {
                when (val result = repo.saveCustomFoodWithResult(preview.product.toCustomFoodDraft())) {
                    is SaveCustomFoodResult.Success -> {
                        _scanOutcome.value = ScanLookupOutcome.FoundFood(
                            barcode = preview.product.barcode,
                            foodId = result.foodId,
                            foodName = preview.product.name
                        )
                    }
                    is SaveCustomFoodResult.DuplicateBarcode -> {
                        _saveDuplicateError.value = DuplicateBarcodeError(
                            existingFoodId = result.existingFoodId,
                            existingFoodName = result.existingFoodName,
                            barcode = result.barcode
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                _saveError.value = OnlineProductSaveError.SaveFailed
            } finally {
                _isSavingOnlineProduct.value = false
            }
        }
    }

    fun onDismissSaveError() {
        _saveError.value = null
    }

    fun onOpenExistingDuplicateFood() {
        val dup = _saveDuplicateError.value ?: return
        _saveDuplicateError.value = null
        _saveError.value = null
        _scanOutcome.value = ScanLookupOutcome.FoundFood(
            barcode = dup.barcode,
            foodId = dup.existingFoodId,
            foodName = dup.existingFoodName
        )
    }

    fun onScanAgain() {
        lookupJob?.cancel()
        lookupJob = null
        saveJob?.cancel()
        saveJob = null
        frameConfirmer.reset()
        synchronized(detectionLock) {
            scanLocked = false
        }
        _isSavingOnlineProduct.value = false
        _saveDuplicateError.value = null
        _saveError.value = null
        _scanOutcome.value = ScanLookupOutcome.Idle
    }

    companion object {
        const val ARG_MODE = "mode"
        const val KEY_SCANNED_BARCODE = "scanned_barcode"
        const val DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS = 15
        const val DEFAULT_COOLDOWN_TICK_MS = 1_000L
    }
}
