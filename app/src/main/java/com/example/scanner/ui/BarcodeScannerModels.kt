package com.example.scanner.ui

import com.example.customfoods.domain.DuplicateBarcodeError
import com.example.customfoods.domain.ManualBarcodeError
import com.example.diary.data.MealType
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OnlineLookupError

enum class BarcodeScanMode {
    FIND_AND_LOG,
    PICK_FOR_CUSTOM_FOOD;

    companion object {
        fun parse(raw: String?): BarcodeScanMode {
            if (raw.isNullOrBlank()) return FIND_AND_LOG
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) return FIND_AND_LOG
            return entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) } ?: FIND_AND_LOG
        }
    }
}

enum class CameraPermissionUiState {
    GRANTED,
    RATIONALE,
    DENIED
}

sealed interface OnlineProductSaveError {
    data object SaveFailed : OnlineProductSaveError
}

sealed interface ScanLookupOutcome {
    data object Idle : ScanLookupOutcome
    data class LookingUp(val barcode: String) : ScanLookupOutcome
    data class FoundFood(
        val barcode: String,
        val foodId: String,
        val foodName: String
    ) : ScanLookupOutcome
    data class PickedBarcode(val barcode: String) : ScanLookupOutcome
    data class OnlineProductPreview(val product: MappedOpenFoodFactsProduct) : ScanLookupOutcome
    data class NotFound(
        val barcode: String,
        val checkedOnline: Boolean
    ) : ScanLookupOutcome
    data class OnlineLookupErrorOutcome(
        val barcode: String,
        val error: OnlineLookupError
    ) : ScanLookupOutcome
}

data class BarcodeScannerUiState(
    val mode: BarcodeScanMode = BarcodeScanMode.FIND_AND_LOG,
    val meal: MealType? = null,
    val epochDay: Long? = null,
    val permissionState: CameraPermissionUiState = CameraPermissionUiState.RATIONALE,
    val canRetryPermissionRequest: Boolean = true,
    val torchEnabled: Boolean = false,
    val manualBarcodeText: String = "",
    val manualInputError: ManualBarcodeError? = null,
    val onlineLookupEnabled: Boolean = true,
    val isSavingOnlineProduct: Boolean = false,
    val saveDuplicateError: DuplicateBarcodeError? = null,
    val saveError: OnlineProductSaveError? = null,
    val rateLimitCooldownSecondsRemaining: Int = 0,
    val scanOutcome: ScanLookupOutcome = ScanLookupOutcome.Idle
) {
    val showManualInputError: Boolean
        get() = manualInputError != null

    val isCameraAnalyzingActive: Boolean
        get() = permissionState == CameraPermissionUiState.GRANTED &&
            scanOutcome is ScanLookupOutcome.Idle
}
