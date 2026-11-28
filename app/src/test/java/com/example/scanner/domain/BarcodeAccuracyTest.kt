package com.example.scanner.domain

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.domain.BarcodeCheckDigitValidator
import com.example.customfoods.domain.ManualBarcodeError
import com.example.customfoods.domain.ManualBarcodeValidationResult
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.scanner.ui.ALLOWED_MLKIT_BARCODE_FORMATS
import com.example.targets.data.DefaultReferenceValuesRepository
import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BarcodeAccuracyTest {

    @Test
    fun `check digit validator accepts valid EAN-13, EAN-8, UPC-A, UPC-E, and QR and rejects corrupted check digits`() {
        // EAN-13 (including user example 6223006051874)
        assertTrue(BarcodeCheckDigitValidator.isValidEan13("6223006051874"))
        assertFalse(BarcodeCheckDigitValidator.isValidEan13("6223006051875"))
        assertEquals("6223006051874", BarcodeCheckDigitValidator.validateScanned("6223006051874", ScannedBarcodeFormat.EAN_13))
        assertNull(BarcodeCheckDigitValidator.validateScanned("6223006051875", ScannedBarcodeFormat.EAN_13))
        assertEquals("4006381333931", BarcodeCheckDigitValidator.validateScanned("4006381333931", ScannedBarcodeFormat.EAN_13))
        assertNull(BarcodeCheckDigitValidator.validateScanned("4006381333932", ScannedBarcodeFormat.EAN_13))

        // EAN-8
        assertTrue(BarcodeCheckDigitValidator.isValidEan8("96385074"))
        assertFalse(BarcodeCheckDigitValidator.isValidEan8("96385075"))
        assertEquals("96385074", BarcodeCheckDigitValidator.validateScanned("96385074", ScannedBarcodeFormat.EAN_8))
        assertNull(BarcodeCheckDigitValidator.validateScanned("96385075", ScannedBarcodeFormat.EAN_8))
        assertEquals("12345670", BarcodeCheckDigitValidator.validateScanned("12345670", ScannedBarcodeFormat.EAN_8))
        assertNull(BarcodeCheckDigitValidator.validateScanned("12345679", ScannedBarcodeFormat.EAN_8))

        // UPC-A (12 digits -> normalized to 13 digits with leading 0)
        assertTrue(BarcodeCheckDigitValidator.isValidUpcA("036000291452"))
        assertFalse(BarcodeCheckDigitValidator.isValidUpcA("036000291453"))
        assertEquals("0036000291452", BarcodeCheckDigitValidator.validateScanned("036000291452", ScannedBarcodeFormat.UPC_A))
        assertNull(BarcodeCheckDigitValidator.validateScanned("036000291453", ScannedBarcodeFormat.UPC_A))

        // UPC-E (8 digits expanded to UPC-A before check-digit verification)
        assertTrue(BarcodeCheckDigitValidator.isValidUpcE("04252614"))
        assertTrue(BarcodeCheckDigitValidator.isValidUpcE("01234565"))
        assertFalse(BarcodeCheckDigitValidator.isValidUpcE("04252615"))
        assertFalse(BarcodeCheckDigitValidator.isValidUpcE("01234560"))
        assertFalse(BarcodeCheckDigitValidator.isValidUpcE("24252614"))
        assertEquals("04252614", BarcodeCheckDigitValidator.validateScanned("04252614", ScannedBarcodeFormat.UPC_E))
        assertNull(BarcodeCheckDigitValidator.validateScanned("04252615", ScannedBarcodeFormat.UPC_E))

        // QR code arbitrary text passes without retail check-digit restriction
        assertEquals("https://example.com/qr/42", BarcodeCheckDigitValidator.validateScanned(" https://example.com/qr/42 ", ScannedBarcodeFormat.QR_CODE))
    }

    @Test
    fun `manual barcode validation returns typed InvalidCheckDigit error for corrupted retail codes`() {
        assertEquals(
            ManualBarcodeValidationResult.Invalid(ManualBarcodeError.Empty),
            BarcodeCheckDigitValidator.validateManualBarcode("   ")
        )
        assertEquals(
            ManualBarcodeValidationResult.Invalid(ManualBarcodeError.InvalidCheckDigit),
            BarcodeCheckDigitValidator.validateManualBarcode("6223006051875")
        )
        assertEquals(
            ManualBarcodeValidationResult.Invalid(ManualBarcodeError.InvalidCheckDigit),
            BarcodeCheckDigitValidator.validateManualBarcode("036000291453")
        )
        assertEquals(
            ManualBarcodeValidationResult.Invalid(ManualBarcodeError.InvalidCheckDigit),
            BarcodeCheckDigitValidator.validateManualBarcode("96385075")
        )
        assertEquals(
            ManualBarcodeValidationResult.Invalid(ManualBarcodeError.InvalidCheckDigit),
            BarcodeCheckDigitValidator.validateManualBarcode("04252615")
        )
        assertEquals(
            ManualBarcodeValidationResult.Valid("6223006051874"),
            BarcodeCheckDigitValidator.validateManualBarcode("6223-0060-51874")
        )
        assertEquals(
            ManualBarcodeValidationResult.Valid("0036000291452"),
            BarcodeCheckDigitValidator.validateManualBarcode("036000291452")
        )
    }

    @Test
    fun `ML Kit allowed formats exclude CODE_128 and keep retail barcodes plus QR`() {
        val allowed = ALLOWED_MLKIT_BARCODE_FORMATS.toSet()
        assertFalse("FORMAT_CODE_128 must be excluded", Barcode.FORMAT_CODE_128 in allowed)
        assertEquals(
            setOf(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_QR_CODE
            ),
            allowed
        )
    }

    @Test
    fun `BarcodeFrameConfirmer requires two identical frames within 1_5 seconds using injectable clock`() {
        var nowMs = 1_000L
        val confirmer = BarcodeFrameConfirmer(windowMs = 1_500L, clockMs = { nowMs })

        // 1. One frame only -> not accepted
        assertNull(confirmer.submit("6223006051874"))

        // 2. Two identical frames within 1.5 s (1.2 s apart) -> accepted
        nowMs = 2_200L
        assertEquals("6223006051874", confirmer.submit("6223006051874"))

        // 3. Same value again at boundary 1.5 s: first resets -> needs fresh pair; 2 s apart -> not accepted
        nowMs = 5_000L
        assertNull(confirmer.submit("6223006051874"))
        nowMs = 7_000L // 2.0 s later -> outside 1.5 s window
        assertNull(confirmer.submit("6223006051874"))

        // Exact 1.5 s boundary from the 7_000 ms frame -> accepted
        nowMs = 8_500L
        assertEquals("6223006051874", confirmer.submit("6223006051874"))

        // 4. Two different values -> not accepted until two consecutive matching QR/barcode frames
        nowMs = 10_000L
        assertNull(confirmer.submit("QR-PAYLOAD-A"))
        nowMs = 10_300L
        assertNull(confirmer.submit("QR-PAYLOAD-B"))
        nowMs = 10_600L
        assertEquals("QR-PAYLOAD-B", confirmer.submit("QR-PAYLOAD-B"))
    }

    @Test
    fun `nutrient catalog guardrail contains strictly 96 nutrients and zero salt key`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = DefaultReferenceValuesRepository(context).getNutrientCatalog()
        assertEquals(96, catalog.size)
        assertTrue(catalog.none { it.key.contains("salt", ignoreCase = true) || it.name.contains("salt", ignoreCase = true) })
    }
}
