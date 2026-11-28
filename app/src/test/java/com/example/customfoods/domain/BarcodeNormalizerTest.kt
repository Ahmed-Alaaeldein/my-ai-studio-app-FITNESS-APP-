package com.example.customfoods.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarcodeNormalizerTest {

    @Test
    fun `normalize leaves valid EAN-13 unchanged`() {
        assertEquals("4006381333931", BarcodeNormalizer.normalize("4006381333931"))
        assertEquals("4006381333931", BarcodeNormalizer.normalize("4006381333931", isNumericRetailFormat = true))
    }

    @Test
    fun `normalize prefixes 12-digit UPC-A with leading 0 to EAN-13`() {
        assertEquals("0036000291452", BarcodeNormalizer.normalize("036000291452"))
        assertEquals("0725272730706", BarcodeNormalizer.normalize("725272730706", isNumericRetailFormat = true))
    }

    @Test
    fun `normalize removes spaces and hyphens for numeric retail barcodes`() {
        assertEquals("4006381333931", BarcodeNormalizer.normalize(" 400-6381-33393 1 "))
        assertEquals("0036000291452", BarcodeNormalizer.normalize(" 0 36000-29145 2 "))
        assertEquals("12345670", BarcodeNormalizer.normalize(" 1234 5670 "))
    }

    @Test
    fun `normalize stores UPC-E as scanned digits without cross-format expansion`() {
        assertEquals("04252614", BarcodeNormalizer.normalize("04252614", isNumericRetailFormat = true))
        assertEquals("425261", BarcodeNormalizer.normalize(" 425-261 "))
    }

    @Test
    fun `normalize trims QR and Code 128 text as-is`() {
        assertEquals("https://example.com/item-1", BarcodeNormalizer.normalize("  https://example.com/item-1  "))
        assertEquals("LOT-128-AB", BarcodeNormalizer.normalize("\tLOT-128-AB\n"))
        assertEquals("123-456", BarcodeNormalizer.normalize("  123-456  ", isNumericRetailFormat = false))
    }

    @Test
    fun `normalize returns null for null empty or whitespace inputs`() {
        assertNull(BarcodeNormalizer.normalize(null))
        assertNull(BarcodeNormalizer.normalize(""))
        assertNull(BarcodeNormalizer.normalize("   "))
        assertNull(BarcodeNormalizer.normalize("\t\n  "))
    }
}
