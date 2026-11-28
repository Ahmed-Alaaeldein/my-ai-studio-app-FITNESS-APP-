package com.example.customfoods.domain

object BarcodeNormalizer {

    /**
     * Normalizes a scanned or manually typed barcode for storage and lookup:
     * - Returns null for null or blank inputs.
     * - For QR / Code 128 (`isNumericRetailFormat == false`), returns the trimmed text as-is.
     * - For numeric retail formats (or manual input whose trimmed characters contain only
     *   digits, spaces, and hyphens), strips spaces/hyphens and keeps digits only;
     *   a 12-digit UPC-A is zero-prefixed to its 13-digit EAN-13 form.
     * - UPC-E codes are stored as scanned digits with no expansion or cross-format matching.
     */
    fun normalize(raw: String?, isNumericRetailFormat: Boolean? = null): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (isNumericRetailFormat == false) {
            return trimmed
        }

        val withoutSeparators = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace() && ch != '-') {
                    append(ch)
                }
            }
        }
        val isDigitsOnly = withoutSeparators.isNotEmpty() &&
            withoutSeparators.all { it in '0'..'9' }
        if (!isDigitsOnly) {
            return trimmed
        }

        return if (withoutSeparators.length == 12) {
            "0$withoutSeparators"
        } else {
            withoutSeparators
        }
    }
}
