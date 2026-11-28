package com.example.scanner.domain

import com.example.customfoods.domain.ScannedBarcodeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure JVM unit tests for [BarcodeFrameSelector] (zero ML Kit or Android framework imports).
 */
class BarcodeFrameSelectorTest {

    @Test
    fun `unsupported formats and blank raw values are dropped`() {
        val candidates = listOf(
            BarcodeCandidate(rawValue = "6223006051874", format = null, centerX = 500f, centerY = 500f),
            BarcodeCandidate(rawValue = "   ", format = ScannedBarcodeFormat.EAN_13, centerX = 500f, centerY = 500f),
            BarcodeCandidate(rawValue = null, format = ScannedBarcodeFormat.QR_CODE, centerX = 500f, centerY = 500f)
        )

        assertNull(BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000))
    }

    @Test
    fun `invalid check digits are dropped for EAN-13, EAN-8, UPC-A, and UPC-E`() {
        val allInvalid = listOf(
            BarcodeCandidate("6223006051875", ScannedBarcodeFormat.EAN_13, 500f, 500f), // bad EAN-13
            BarcodeCandidate("96385075", ScannedBarcodeFormat.EAN_8, 500f, 500f),       // bad EAN-8
            BarcodeCandidate("036000291453", ScannedBarcodeFormat.UPC_A, 500f, 500f),   // bad UPC-A
            BarcodeCandidate("04252615", ScannedBarcodeFormat.UPC_E, 500f, 500f)        // bad UPC-E
        )

        assertNull(BarcodeFrameSelector.selectBest(allInvalid, rotatedImageWidth = 1000, rotatedImageHeight = 1000))
    }

    @Test
    fun `Condition 4 - nearest candidate with bad check digit is dropped and farther valid EAN wins`() {
        val candidates = listOf(
            // Dead-centre in a 1000x1000 frame, but corrupted check digit
            BarcodeCandidate("6223006051875", ScannedBarcodeFormat.EAN_13, centerX = 500f, centerY = 500f),
            // Farther from centre, valid EAN-13
            BarcodeCandidate("4006381333931", ScannedBarcodeFormat.EAN_13, centerX = 120f, centerY = 140f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("4006381333931", selected!!.rawValue)
        assertEquals("4006381333931", selected.normalizedValue)
        assertEquals(ScannedBarcodeFormat.EAN_13, selected.format)
    }

    @Test
    fun `Condition 4 - two valid EANs at different distances from centre picks nearest`() {
        val candidates = listOf(
            // Farther valid EAN-13 listed first (dx = -350, dy = -300)
            BarcodeCandidate("6223006051874", ScannedBarcodeFormat.EAN_13, centerX = 150f, centerY = 200f),
            // Closer valid EAN-13 listed second (dx = +40, dy = -30)
            BarcodeCandidate("4006381333931", ScannedBarcodeFormat.EAN_13, centerX = 540f, centerY = 470f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("4006381333931", selected!!.rawValue)
        assertEquals(ScannedBarcodeFormat.EAN_13, selected.format)
    }

    @Test
    fun `valid linear retail code beats QR code even when QR code is closer to centre`() {
        val candidates = listOf(
            // QR dead-centre and listed first
            BarcodeCandidate("https://example.com/promo", ScannedBarcodeFormat.QR_CODE, centerX = 500f, centerY = 500f),
            // Valid UPC-A near corner
            BarcodeCandidate("036000291452", ScannedBarcodeFormat.UPC_A, centerX = 50f, centerY = 50f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("036000291452", selected!!.rawValue)
        assertEquals("0036000291452", selected.normalizedValue)
        assertEquals(ScannedBarcodeFormat.UPC_A, selected.format)
    }

    @Test
    fun `valid QR code is selected when no valid linear barcode is present and nearest QR wins`() {
        val candidates = listOf(
            BarcodeCandidate("6223006051875", ScannedBarcodeFormat.EAN_13, centerX = 500f, centerY = 500f), // invalid
            BarcodeCandidate("https://example.com/far", ScannedBarcodeFormat.QR_CODE, centerX = 100f, centerY = 100f),
            BarcodeCandidate("https://example.com/near", ScannedBarcodeFormat.QR_CODE, centerX = 520f, centerY = 490f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("https://example.com/near", selected!!.rawValue)
        assertEquals(ScannedBarcodeFormat.QR_CODE, selected.format)
    }

    @Test
    fun `Condition 4 - null bounding box candidate loses to boxed candidate of same priority`() {
        val candidates = listOf(
            BarcodeCandidate("6223006051874", ScannedBarcodeFormat.EAN_13, centerX = null, centerY = null),
            BarcodeCandidate("4006381333931", ScannedBarcodeFormat.EAN_13, centerX = 950f, centerY = 950f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("4006381333931", selected!!.rawValue)
    }

    @Test
    fun `ties on priority and distance preserve stable input order`() {
        val candidates = listOf(
            // Distance squared from (500, 500): (-100)^2 + 0^2 = 10000
            BarcodeCandidate("6223006051874", ScannedBarcodeFormat.EAN_13, centerX = 400f, centerY = 500f),
            // Distance squared from (500, 500): (+100)^2 + 0^2 = 10000
            BarcodeCandidate("4006381333931", ScannedBarcodeFormat.EAN_13, centerX = 600f, centerY = 500f)
        )

        val selected = BarcodeFrameSelector.selectBest(candidates, rotatedImageWidth = 1000, rotatedImageHeight = 1000)
        assertNotNull(selected)
        assertEquals("6223006051874", selected!!.rawValue)
    }

    @Test
    fun `rotatedImageDimensions swaps width and height for 90 and 270 degrees and changes upright centre selection`() {
        // Sensor buffer is landscape 1920x1080
        assertEquals(
            RotatedImageDimensions(1920, 1080),
            BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, 0)
        )
        assertEquals(
            RotatedImageDimensions(1080, 1920),
            BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, 90)
        )
        assertEquals(
            RotatedImageDimensions(1920, 1080),
            BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, 180)
        )
        assertEquals(
            RotatedImageDimensions(1080, 1920),
            BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, 270)
        )
        assertEquals(
            RotatedImageDimensions(1080, 1920),
            BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, -90)
        )

        // Portrait upright frame after 90° rotation is 1080x1920 -> upright centre is (540, 960).
        // Candidate A at (960, 540) would look centred if unrotated (1920x1080 -> centre 960,540),
        // whereas Candidate B at (540, 960) is truly at the upright portrait centre.
        val uprightDims = BarcodeFrameSelector.rotatedImageDimensions(1920, 1080, 90)
        val candidates = listOf(
            BarcodeCandidate("6223006051874", ScannedBarcodeFormat.EAN_13, centerX = 960f, centerY = 540f),
            BarcodeCandidate("4006381333931", ScannedBarcodeFormat.EAN_13, centerX = 540f, centerY = 960f)
        )

        val selected = BarcodeFrameSelector.selectBest(
            candidates = candidates,
            rotatedImageWidth = uprightDims.width,
            rotatedImageHeight = uprightDims.height
        )
        assertNotNull(selected)
        assertEquals("4006381333931", selected!!.rawValue)
    }
}
