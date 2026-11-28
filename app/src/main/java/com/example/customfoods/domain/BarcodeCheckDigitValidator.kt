package com.example.customfoods.domain

enum class ScannedBarcodeFormat {
    EAN_13,
    EAN_8,
    UPC_A,
    UPC_E,
    QR_CODE
}

sealed interface ManualBarcodeError {
    data object Empty : ManualBarcodeError
    data object InvalidCheckDigit : ManualBarcodeError
}

sealed interface ManualBarcodeValidationResult {
    data class Valid(val normalized: String) : ManualBarcodeValidationResult
    data class Invalid(val error: ManualBarcodeError) : ManualBarcodeValidationResult
}

/**
 * Pure check-digit validator for retail GTIN/UPC barcodes (EAN-13, EAN-8, UPC-A, UPC-E).
 */
object BarcodeCheckDigitValidator {

    fun stripSeparators(raw: String): String {
        val trimmed = raw.trim()
        return buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace() && ch != '-') {
                    append(ch)
                }
            }
        }
    }

    fun validateScanned(rawValue: String?, format: ScannedBarcodeFormat): String? {
        if (rawValue.isNullOrBlank()) return null
        if (format == ScannedBarcodeFormat.QR_CODE) {
            return rawValue.trim()
        }
        val compact = stripSeparators(rawValue)
        val valid = when (format) {
            ScannedBarcodeFormat.EAN_13 -> isValidEan13(compact)
            ScannedBarcodeFormat.EAN_8 -> isValidEan8(compact)
            ScannedBarcodeFormat.UPC_A -> isValidUpcA(compact)
            ScannedBarcodeFormat.UPC_E -> isValidUpcE(compact)
            ScannedBarcodeFormat.QR_CODE -> true
        }
        if (!valid) return null
        return if (format == ScannedBarcodeFormat.UPC_A && compact.length == 12) {
            "0$compact"
        } else {
            compact
        }
    }

    fun validateManualBarcode(raw: String): ManualBarcodeValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ManualBarcodeValidationResult.Invalid(ManualBarcodeError.Empty)
        }
        val compact = stripSeparators(trimmed)
        if (compact.isEmpty()) {
            return ManualBarcodeValidationResult.Invalid(ManualBarcodeError.Empty)
        }
        if (compact.all { it in '0'..'9' }) {
            val validDigits = when (compact.length) {
                13 -> isValidEan13(compact)
                12 -> isValidUpcA(compact)
                8 -> isValidEan8(compact) || isValidUpcE(compact)
                14 -> isValidGtin14(compact)
                else -> true
            }
            if (!validDigits) {
                return ManualBarcodeValidationResult.Invalid(ManualBarcodeError.InvalidCheckDigit)
            }
        }
        val normalized = BarcodeNormalizer.normalize(trimmed)
            ?: return ManualBarcodeValidationResult.Invalid(ManualBarcodeError.Empty)
        return ManualBarcodeValidationResult.Valid(normalized)
    }

    fun isValidEan13(digits: String): Boolean = digits.length == 13 && hasValidGs1CheckDigit(digits)

    fun isValidUpcA(digits: String): Boolean = digits.length == 12 && hasValidGs1CheckDigit(digits)

    fun isValidEan8(digits: String): Boolean = digits.length == 8 && hasValidGs1CheckDigit(digits)

    fun isValidGtin14(digits: String): Boolean = digits.length == 14 && hasValidGs1CheckDigit(digits)

    /**
     * Validates an 8-digit UPC-E (`[0|1][d1..d6][check]`) by expanding to its 12-digit UPC-A
     * equivalent first and verifying the GS1 Modulo-10 check digit.
     */
    fun isValidUpcE(digits: String): Boolean {
        val expanded = expandUpcEToUpcA(digits) ?: return false
        return isValidUpcA(expanded)
    }

    fun expandUpcEToUpcA(digits: String): String? {
        if (digits.length != 8 || !digits.all { it in '0'..'9' }) return null
        val numberSystem = digits[0]
        if (numberSystem != '0' && numberSystem != '1') return null
        val x1 = digits[1]
        val x2 = digits[2]
        val x3 = digits[3]
        val x4 = digits[4]
        val x5 = digits[5]
        val x6 = digits[6]
        val check = digits[7]
        val payload11 = when (x6) {
            '0', '1', '2' -> "$numberSystem$x1$x2${x6}0000$x3$x4$x5"
            '3' -> "$numberSystem$x1$x2${x3}00000$x4$x5"
            '4' -> "$numberSystem$x1$x2$x3${x4}00000$x5"
            else -> "$numberSystem$x1$x2$x3$x4${x5}0000$x6"
        }
        return "$payload11$check"
    }

    private fun hasValidGs1CheckDigit(digits: String): Boolean {
        if (digits.length < 2 || !digits.all { it in '0'..'9' }) return false
        var sum = 0
        var weight = 3
        for (i in digits.length - 2 downTo 0) {
            sum += (digits[i] - '0') * weight
            weight = if (weight == 3) 1 else 3
        }
        val expectedCheckDigit = (10 - (sum % 10)) % 10
        return (digits.last() - '0') == expectedCheckDigit
    }
}
