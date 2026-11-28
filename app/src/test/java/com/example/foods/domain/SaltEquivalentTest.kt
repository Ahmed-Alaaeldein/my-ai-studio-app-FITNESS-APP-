package com.example.foods.domain

import com.example.scanner.data.OpenFoodFactsNutriments
import com.example.scanner.data.OpenFoodFactsProduct
import com.example.scanner.domain.OpenFoodFactsMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SaltEquivalentTest {

    @Test
    fun `Check A - hand-computed forward and reverse conversions use BigDecimal and named factor 2_5`() {
        assertEquals(2.5, SaltEquivalent.SALT_TO_SODIUM_FACTOR, 0.0)

        // Forward: sodium mg -> salt g (mg * 2.5 / 1000)
        assertEquals(0.265, SaltEquivalent.saltGramsFromSodiumMg(106.0)!!, 0.0)
        assertEquals(1.0, SaltEquivalent.saltGramsFromSodiumMg(400.0)!!, 0.0)
        assertEquals(2.5, SaltEquivalent.saltGramsFromSodiumMg(1000.0)!!, 0.0)
        assertEquals(0.0, SaltEquivalent.saltGramsFromSodiumMg(0.0)!!, 0.0)

        // Reverse: salt g -> sodium mg (g * 400)
        assertEquals(106.0, SaltEquivalent.sodiumMgFromSaltGrams(0.265)!!, 0.0)
        assertEquals(400.0, SaltEquivalent.sodiumMgFromSaltGrams(1.0)!!, 0.0)
        assertEquals(1000.0, SaltEquivalent.sodiumMgFromSaltGrams(2.5)!!, 0.0)
        assertEquals(0.0, SaltEquivalent.sodiumMgFromSaltGrams(0.0)!!, 0.0)
    }

    @Test
    fun `Check A - number-only display formatting follows threshold and HALF_UP boundary rules without unit literals`() {
        assertEquals("0.27", SaltEquivalent.formatSaltGramsFromSodiumMg(106.0))
        assertEquals("1.0", SaltEquivalent.formatSaltGramsFromSodiumMg(400.0))
        assertEquals("2.5", SaltEquivalent.formatSaltGramsFromSodiumMg(1000.0))
        assertEquals("0.00", SaltEquivalent.formatSaltGramsFromSodiumMg(0.0))

        // Display boundary HALF_UP checks (< 1g -> 2 decimals, >= 1g -> 1 decimal)
        assertEquals("0.99", SaltEquivalent.formatSaltGramsValue(0.994))
        assertEquals("1.00", SaltEquivalent.formatSaltGramsValue(0.995))
        assertEquals("1.0", SaltEquivalent.formatSaltGramsValue(1.049))
        assertEquals("1.1", SaltEquivalent.formatSaltGramsValue(1.05))

        // No unit literal in returned string
        val formatted = SaltEquivalent.formatSaltGramsFromSodiumMg(106.0)!!
        assertTrue(formatted.none { it.isLetter() })
    }

    @Test
    fun `Check A - null, negative, and non-finite inputs return null (never 0)`() {
        assertNull(SaltEquivalent.saltGramsFromSodiumMg(null))
        assertNull(SaltEquivalent.saltGramsFromSodiumMg(-1.0))
        assertNull(SaltEquivalent.saltGramsFromSodiumMg(Double.NaN))
        assertNull(SaltEquivalent.saltGramsFromSodiumMg(Double.POSITIVE_INFINITY))

        assertNull(SaltEquivalent.sodiumMgFromSaltGrams(null))
        assertNull(SaltEquivalent.sodiumMgFromSaltGrams(-0.5))
        assertNull(SaltEquivalent.sodiumMgFromSaltGrams(Double.NaN))
        assertNull(SaltEquivalent.sodiumMgFromSaltGrams(Double.NEGATIVE_INFINITY))

        assertNull(SaltEquivalent.formatSaltGramsFromSodiumMg(null))
        assertNull(SaltEquivalent.formatSaltGramsValue(null))
        assertNull(SaltEquivalent.formatSaltGramsValue(Double.NaN))
        assertNull(SaltEquivalent.formatDerivedSodiumText(null))
        assertNull(SaltEquivalent.formatDerivedSodiumText(-1.0))
    }

    @Test
    fun `Check A - non-US locale formatting uses localized decimal separator`() {
        assertEquals("0,27", SaltEquivalent.formatSaltGramsFromSodiumMg(106.0, Locale.FRANCE))
        assertEquals("1,0", SaltEquivalent.formatSaltGramsFromSodiumMg(400.0, Locale.FRANCE))
        assertEquals("0,00", SaltEquivalent.formatSaltGramsFromSodiumMg(0.0, Locale.GERMANY))
        assertEquals("1,00", SaltEquivalent.formatSaltGramsValue(0.995, Locale.FRANCE))
    }

    @Test
    fun `Check A - parity between OpenFoodFactsMapper salt_100g 0_265 and sodiumMgFromSaltGrams(0_265)`() {
        val mapped = OpenFoodFactsMapper.map(
            product = OpenFoodFactsProduct(
                code = "6223006051874",
                productName = "Test Crackers",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 400.0,
                    salt100g = 0.265
                )
            ),
            normalizedBarcode = "6223006051874"
        )
        val mapperSodiumMg = mapped.nutrientsPer100g["sodium_mg"]!!
        val helperSodiumMg = SaltEquivalent.sodiumMgFromSaltGrams(0.265)!!
        assertEquals(106.0, helperSodiumMg, 0.0)
        assertEquals(helperSodiumMg, mapperSodiumMg, 1e-9)
    }

    @Test
    fun `Check D helper - derived sodium text uses max 2 decimals HALF_UP and trims trailing zeros`() {
        assertEquals("106", SaltEquivalent.formatDerivedSodiumText(0.265))
        assertEquals("400", SaltEquivalent.formatDerivedSodiumText(1.0))
        assertEquals("1000", SaltEquivalent.formatDerivedSodiumText(2.5))
        assertEquals("0", SaltEquivalent.formatDerivedSodiumText(0.0))
        assertEquals("0.4", SaltEquivalent.formatDerivedSodiumText(0.001))
        assertEquals("49.36", SaltEquivalent.formatDerivedSodiumText(0.1234))
        assertEquals("200", SaltEquivalent.formatDerivedSodiumText(0.5))
    }
}
