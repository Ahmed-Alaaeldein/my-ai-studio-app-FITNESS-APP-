package com.example.scanner.domain

import android.app.Application
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.DEFAULT_CATEGORY_CUSTOM
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ServingBasis
import com.example.customfoods.ui.CustomFoodFormViewModel
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.RoutingFoodsRepository
import com.example.scanner.data.OffNutritionBasisLabel
import com.example.scanner.data.OpenFoodFactsJsonParser
import com.example.scanner.data.OpenFoodFactsNutriments
import com.example.scanner.data.OpenFoodFactsProduct
import com.example.scanner.data.OpenFoodFactsResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenFoodFactsMapperTest {

    private fun readFixture(name: String): String {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("off/$name")) {
            "Missing test fixture off/$name"
        }
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    @Test
    fun `maps full product fixture with hand-computed unit conversions, portions, and provenance note`() {
        val parsed = OpenFoodFactsJsonParser.parseResponse(readFixture("full_product.json"), "4006381333931")
        assertTrue(parsed is OpenFoodFactsResult.Found)
        val product = (parsed as OpenFoodFactsResult.Found).product

        val mapped = OpenFoodFactsMapper.map(product, "4006381333931")

        assertEquals("4006381333931", mapped.barcode)
        assertEquals("Oat Crisps", mapped.name)
        assertEquals("Nordic Grain", mapped.brand)
        assertEquals("300 g", mapped.quantity)
        assertEquals(DEFAULT_CATEGORY_CUSTOM, mapped.category)
        assertEquals(OffNutritionBasisLabel.PER_100G, mapped.nutritionBasisLabel)
        assertEquals("Nordic Grain · 300 g\nSource: Open Food Facts (ODbL)", mapped.note)
        assertFalse(mapped.hasMissingCoreNutrients)
        assertFalse(mapped.hasInconsistentMacros)
        assertFalse(mapped.showIncompleteBanner)

        // Energy: energy-kcal_100g preferred over kJ
        assertEquals(410.0, mapped.nutrientsPer100g["energy_kcal"]!!, 0.001)
        assertEquals(9.5, mapped.nutrientsPer100g["protein_g"]!!, 0.001)
        assertEquals(64.0, mapped.nutrientsPer100g["carbs_g"]!!, 0.001)
        assertEquals(12.0, mapped.nutrientsPer100g["fat_g"]!!, 0.001)
        assertEquals(2.4, mapped.nutrientsPer100g["saturated_fat_g"]!!, 0.001)
        assertEquals(7.2, mapped.nutrientsPer100g["fiber_g"]!!, 0.001)
        assertEquals(14.5, mapped.nutrientsPer100g["sugars_g"]!!, 0.001)

        // Unit conversions from OFF g/100g to app mg/ug per 100g
        // calcium_100g = 0.12 g -> 120.0 mg
        assertEquals(120.0, mapped.nutrientsPer100g["calcium_mg"]!!, 0.001)
        // sodium_100g = 0.4 g -> 400.0 mg (preferred over salt_100g)
        assertEquals(400.0, mapped.nutrientsPer100g["sodium_mg"]!!, 0.001)
        // iron_100g = 0.0036 g -> 3.6 mg
        assertEquals(3.6, mapped.nutrientsPer100g["iron_mg"]!!, 0.001)
        // vitamin-c_100g = 0.045 g -> 45.0 mg
        assertEquals(45.0, mapped.nutrientsPer100g["vitamin_c_mg"]!!, 0.001)
        // vitamin-d_100g = 0.000005 g -> 5.0 ug
        assertEquals(5.0, mapped.nutrientsPer100g["vitamin_d_ug"]!!, 0.001)

        // Portions: 100 g + 1 bar (30 g)
        assertEquals(2, mapped.portions.size)
        assertEquals("100 g", mapped.portions[0].label)
        assertEquals(100.0, mapped.portions[0].gramWeight, 0.001)
        assertEquals("1 bar (30 g)", mapped.portions[1].label)
        assertEquals(30.0, mapped.portions[1].gramWeight, 0.001)
    }

    @Test
    fun `energy_unit kcal with energy_100g 1000 and no kcal key maps as 239_0 kcal not 1000`() {
        val parsed = OpenFoodFactsJsonParser.parseResponse(
            readFixture("energy_unit_kcal_kj_only.json"),
            "1234567890128"
        )
        assertTrue(parsed is OpenFoodFactsResult.Found)
        val product = (parsed as OpenFoodFactsResult.Found).product

        assertEquals("kcal", product.nutriments.energyUnit)
        assertNull(product.nutriments.energyKcal100g)
        assertNull(product.nutriments.energyKj100g)
        assertEquals(1000.0, product.nutriments.energy100g!!, 0.001)

        val mapped = OpenFoodFactsMapper.map(product, "1234567890128")
        // 1000 / 4.184 = 239.005736... -> 239.0 kcal (never 1000)
        val kcal = mapped.nutrientsPer100g["energy_kcal"]!!
        assertEquals(239.0, kcal, 0.02)
        assertFalse(kotlin.math.abs(kcal - 1000.0) < 1.0)
    }

    @Test
    fun `energy priority uses energy-kcal_100g first, else energy-kj_100g divided by 4_184, else energy_100g divided by 4_184`() {
        val withKjOnly = OpenFoodFactsProduct(
            code = "111",
            productName = "KJ Product",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = null,
                energyKj100g = 1046.0,
                energy100g = 500.0
            )
        )
        val mappedKj = OpenFoodFactsMapper.map(withKjOnly, "111")
        // 1046.0 / 4.184 = 250.0
        assertEquals(250.0, mappedKj.nutrientsPer100g["energy_kcal"]!!, 0.001)

        val withKcalAndKj = withKjOnly.copy(
            nutriments = withKjOnly.nutriments.copy(energyKcal100g = 245.0)
        )
        val mappedKcal = OpenFoodFactsMapper.map(withKcalAndKj, "111")
        assertEquals(245.0, mappedKcal.nutrientsPer100g["energy_kcal"]!!, 0.001)
    }

    @Test
    fun `partial product derives sodium from salt_100g, flags per-100ml, omits unreported keys, and marks incomplete`() {
        val parsed = OpenFoodFactsJsonParser.parseResponse(
            readFixture("partial_salt_only.json"),
            "5000112637922"
        )
        assertTrue(parsed is OpenFoodFactsResult.Found)
        val mapped = OpenFoodFactsMapper.map((parsed as OpenFoodFactsResult.Found).product, "5000112637922")

        // 209.2 / 4.184 = 50.0 kcal
        assertEquals(50.0, mapped.nutrientsPer100g["energy_kcal"]!!, 0.001)
        // salt_100g = 1.0 g -> sodium = (1.0 / 2.5) * 1000 = 400.0 mg
        assertEquals(400.0, mapped.nutrientsPer100g["sodium_mg"]!!, 0.001)
        // Missing nutrients are omitted (NOT 0.0)
        assertFalse(mapped.nutrientsPer100g.containsKey("protein_g"))
        assertFalse(mapped.nutrientsPer100g.containsKey("saturated_fat_g"))
        assertFalse(mapped.nutrientsPer100g.containsKey("vitamin_c_mg"))

        assertTrue(mapped.hasMissingCoreNutrients)
        assertFalse(mapped.hasInconsistentMacros)
        assertTrue(mapped.showIncompleteBanner)

        // Liquid quantity -> PER_100ML label, values still stored on app's 100 g basis
        assertEquals(OffNutritionBasisLabel.PER_100ML, mapped.nutritionBasisLabel)
        val draft = mapped.toCustomFoodDraft()
        assertEquals(ServingBasis.PER_100G, draft.servingBasis)
        assertEquals(100.0, draft.servingGrams, 0.001)
    }

    @Test
    fun `sanity limits drop mass nutrients above 100g, negative, or non-finite, and flag macros above 105g`() {
        val insaneNutrients = OpenFoodFactsProduct(
            code = "999",
            productName = "Sanity Check Product",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = Double.NaN,
                energyKj100g = -100.0,
                energy100g = 836.8, // valid fallback: 836.8 / 4.184 = 200.0 kcal
                proteins100g = 100.1, // > 100 g -> dropped (null)
                carbohydrates100g = -2.0, // negative -> dropped (null)
                fat100g = Double.POSITIVE_INFINITY, // non-finite -> dropped (null)
                calcium100g = 105.0, // > 100 g -> dropped (null)
                salt100g = 120.0, // > 100 g -> dropped (null), so sodium_mg absent
                sugars100g = 100.0, // exact 100 g -> kept
                fiber100g = 0.0 // exact 0 g -> kept
            )
        )
        val mapped = OpenFoodFactsMapper.map(insaneNutrients, "999")
        assertEquals(200.0, mapped.nutrientsPer100g["energy_kcal"]!!, 0.001)
        assertFalse(mapped.nutrientsPer100g.containsKey("protein_g"))
        assertFalse(mapped.nutrientsPer100g.containsKey("carbs_g"))
        assertFalse(mapped.nutrientsPer100g.containsKey("fat_g"))
        assertFalse(mapped.nutrientsPer100g.containsKey("calcium_mg"))
        assertFalse(mapped.nutrientsPer100g.containsKey("sodium_mg"))
        assertEquals(100.0, mapped.nutrientsPer100g["sugars_g"]!!, 0.001)
        assertEquals(0.0, mapped.nutrientsPer100g["fiber_g"]!!, 0.001)
        assertTrue(mapped.hasMissingCoreNutrients)

        // Macro sum > 105 g: protein 40 + carbs 40 + fat 25.1 = 105.1 -> keep values, mark inconsistent!
        val over105 = OpenFoodFactsProduct(
            code = "998",
            productName = "Over 105g Macros",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 520.0,
                proteins100g = 40.0,
                carbohydrates100g = 40.0,
                fat100g = 25.1
            )
        )
        val mappedOver105 = OpenFoodFactsMapper.map(over105, "998")
        assertEquals(40.0, mappedOver105.nutrientsPer100g["protein_g"]!!, 0.001)
        assertEquals(40.0, mappedOver105.nutrientsPer100g["carbs_g"]!!, 0.001)
        assertEquals(25.1, mappedOver105.nutrientsPer100g["fat_g"]!!, 0.001)
        assertFalse(mappedOver105.hasMissingCoreNutrients)
        assertTrue(mappedOver105.hasInconsistentMacros)
        assertTrue(mappedOver105.showIncompleteBanner)

        // Exact boundary 105.0 g: 35 + 40 + 30 = 105.0 -> consistent
        val exact105 = over105.copy(
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 520.0,
                proteins100g = 35.0,
                carbohydrates100g = 40.0,
                fat100g = 30.0
            )
        )
        val mappedExact105 = OpenFoodFactsMapper.map(exact105, "998")
        assertFalse(mappedExact105.hasInconsistentMacros)
        assertFalse(mappedExact105.showIncompleteBanner)
    }

    @Test
    fun `detectNutritionBasisLabel handles ml, cl, and l vs g and unrelated words ending in l`() {
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("500 ml"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("500ml"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("33 cl"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("33cl"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("75 cL"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("1 L"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("1.5l"))
        assertEquals(OffNutritionBasisLabel.PER_100ML, OpenFoodFactsMapper.detectNutritionBasisLabel("6 x 330 mL"))

        assertEquals(OffNutritionBasisLabel.PER_100G, OpenFoodFactsMapper.detectNutritionBasisLabel("250 g"))
        assertEquals(OffNutritionBasisLabel.PER_100G, OpenFoodFactsMapper.detectNutritionBasisLabel("1 bowl"))
        assertEquals(OffNutritionBasisLabel.PER_100G, OpenFoodFactsMapper.detectNutritionBasisLabel("small"))
        assertEquals(OffNutritionBasisLabel.PER_100G, OpenFoodFactsMapper.detectNutritionBasisLabel(null))
        assertEquals(OffNutritionBasisLabel.PER_100G, OpenFoodFactsMapper.detectNutritionBasisLabel("   "))
    }

    @Test
    fun `energy above 950 kcal per 100g becomes null and marks product inconsistent`() {
        // 951 kcal > 950 -> dropped and flagged
        val tooHighKcal = OpenFoodFactsProduct(
            code = "951",
            productName = "Impossible Oil",
            nutriments = OpenFoodFactsNutriments(
                energyKcal100g = 951.0,
                proteins100g = 0.0,
                carbohydrates100g = 0.0,
                fat100g = 100.0
            )
        )
        val mappedHigh = OpenFoodFactsMapper.map(tooHighKcal, "951")
        assertFalse(mappedHigh.nutrientsPer100g.containsKey("energy_kcal"))
        assertTrue(mappedHigh.hasImplausibleEnergy)
        assertTrue(mappedHigh.hasMissingCoreNutrients)
        assertTrue(mappedHigh.showIncompleteBanner)

        // 4000 kJ -> 4000 / 4.184 = 956.023 kcal > 950 -> dropped and flagged
        val tooHighKj = OpenFoodFactsProduct(
            code = "952",
            productName = "Impossible KJ",
            nutriments = OpenFoodFactsNutriments(
                energyKj100g = 4000.0,
                proteins100g = 0.0,
                carbohydrates100g = 0.0,
                fat100g = 100.0
            )
        )
        val mappedHighKj = OpenFoodFactsMapper.map(tooHighKj, "952")
        assertFalse(mappedHighKj.nutrientsPer100g.containsKey("energy_kcal"))
        assertTrue(mappedHighKj.hasImplausibleEnergy)
        assertTrue(mappedHighKj.showIncompleteBanner)

        // Exact 950.0 kcal -> kept and NOT flagged
        val boundary950 = tooHighKcal.copy(
            nutriments = tooHighKcal.nutriments.copy(energyKcal100g = 950.0)
        )
        val mapped950 = OpenFoodFactsMapper.map(boundary950, "951")
        assertEquals(950.0, mapped950.nutrientsPer100g["energy_kcal"]!!, 0.001)
        assertFalse(mapped950.hasImplausibleEnergy)
        assertFalse(mapped950.showIncompleteBanner)
    }

    @Test
    fun `serving portion label capped at 60 characters and falls back to 1 serving X g when longer`() {
        val exact60 = "A".repeat(60)
        val over60 = "B".repeat(61)

        val kept = OpenFoodFactsMapper.map(
            OpenFoodFactsProduct(code = "1", productName = "Exact 60", servingSize = exact60, servingQuantityG = 45.0),
            "1"
        )
        assertEquals(2, kept.portions.size)
        assertEquals(exact60, kept.portions[1].label)
        assertEquals(45.0, kept.portions[1].gramWeight, 0.001)

        val capped = OpenFoodFactsMapper.map(
            OpenFoodFactsProduct(code = "2", productName = "Over 60", servingSize = over60, servingQuantityG = 45.0),
            "2"
        )
        assertEquals(2, capped.portions.size)
        assertEquals("1 serving (45 g)", capped.portions[1].label)
        assertEquals(45.0, capped.portions[1].gramWeight, 0.001)
    }

    @Test
    fun `mapped product converts to CustomFoodDraft and saves and queries through real repositories`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as Application
        val customFoodDb = Room.inMemoryDatabaseBuilder(app, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        val foodDb = Room.inMemoryDatabaseBuilder(app, FoodDatabase::class.java)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        try {
            val customRepo = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
            val routingRepo = RoutingFoodsRepository(
                defaultFoodsRepository = DefaultFoodsRepository(app, foodDb),
                customFoodsRepository = customRepo,
                foodDao = foodDb.foodDao()
            )
            val parsed = OpenFoodFactsJsonParser.parseResponse(
                readFixture("full_product.json"),
                "4006381333931"
            ) as OpenFoodFactsResult.Found
            val mapped = OpenFoodFactsMapper.map(parsed.product, "4006381333931")
            val draft = OpenFoodFactsMapper.toCustomFoodDraft(mapped)

            val saveResult = runBlocking { customRepo.saveCustomFoodWithResult(draft) }
            assertTrue(saveResult is SaveCustomFoodResult.Success)
            val savedId = (saveResult as SaveCustomFoodResult.Success).foodId

            val storedFood = runBlocking { customRepo.getCustomFoodByIdDirect(savedId) }!!
            assertEquals("Oat Crisps", storedFood.name)
            assertEquals("4006381333931", storedFood.barcode)
            assertEquals("Custom", storedFood.category)
            assertEquals("Nordic Grain · 300 g\nSource: Open Food Facts (ODbL)", storedFood.note)

            val portions = runBlocking { customRepo.getPortionsDirect(savedId) }
            assertEquals(2, portions.size)
            assertEquals("100 g", portions[0].label)
            assertEquals(100.0, portions[0].gramWeight, 0.001)
            assertEquals("1 bar (30 g)", portions[1].label)
            assertEquals(30.0, portions[1].gramWeight, 0.001)

            val nutrients = runBlocking { customRepo.getNutrientsDirect(savedId) }.associateBy { it.nutrientKey }
            assertEquals(410.0, nutrients["energy_kcal"]!!.amountPer100g, 0.001)
            assertEquals(9.5, nutrients["protein_g"]!!.amountPer100g, 0.001)
            assertEquals(64.0, nutrients["carbs_g"]!!.amountPer100g, 0.001)
            assertEquals(12.0, nutrients["fat_g"]!!.amountPer100g, 0.001)
            assertEquals(120.0, nutrients["calcium_mg"]!!.amountPer100g, 0.001)
            assertEquals(400.0, nutrients["sodium_mg"]!!.amountPer100g, 0.001)
            assertEquals(45.0, nutrients["vitamin_c_mg"]!!.amountPer100g, 0.001)
            assertEquals(5.0, nutrients["vitamin_d_ug"]!!.amountPer100g, 0.001)
            assertNull(nutrients["caffeine_mg"])

            val resolvedLocal = runBlocking { routingRepo.findByBarcode("4006381333931") }!!
            assertEquals(savedId, resolvedLocal.id)
            assertEquals("Oat Crisps", resolvedLocal.description)
        } finally {
            customFoodDb.close()
            foodDb.close()
        }
    }

    @Test
    fun `name fallback prefers product_name_en, then product_name, then brands, then fallback`() {
        val en = OpenFoodFactsProduct(code = "1", productNameEn = "English", productName = "Local", brands = "Brand")
        assertEquals("English", OpenFoodFactsMapper.map(en, "1").name)

        val local = OpenFoodFactsProduct(code = "1", productNameEn = "   ", productName = "Local", brands = "Brand")
        assertEquals("Local", OpenFoodFactsMapper.map(local, "1").name)

        val brand = OpenFoodFactsProduct(code = "1", productNameEn = null, productName = "", brands = "Brand Co")
        assertEquals("Brand Co", OpenFoodFactsMapper.map(brand, "1").name)

        val fallback = OpenFoodFactsProduct(code = "1")
        assertEquals("Product 1", OpenFoodFactsMapper.map(fallback, "1").name)
    }

    @Test
    fun `attribution note helper is idempotent and editing saved OFF food does not duplicate Source line`() {
        val firstNote = OpenFoodFactsMapper.buildAttributionNote("Brand", "250 g")
        val secondPass = OpenFoodFactsMapper.buildAttributionNote("Brand", "250 g", existingNote = firstNote)
        assertEquals(firstNote, secondPass)
        assertEquals(1, Regex("Source: Open Food Facts \\(ODbL\\)").findAll(secondPass).count())

        val app = ApplicationProvider.getApplicationContext<Context>() as Application
        val customFoodDb = Room.inMemoryDatabaseBuilder(app, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        val foodDb = Room.inMemoryDatabaseBuilder(app, FoodDatabase::class.java)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        try {
            val customRepo = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
            val routingRepo = RoutingFoodsRepository(
                defaultFoodsRepository = DefaultFoodsRepository(app, foodDb),
                customFoodsRepository = customRepo,
                foodDao = foodDb.foodDao()
            )
            val parsed = OpenFoodFactsJsonParser.parseResponse(
                readFixture("full_product.json"),
                "4006381333931"
            ) as OpenFoodFactsResult.Found
            val draft = OpenFoodFactsMapper.map(parsed.product, "4006381333931").toCustomFoodDraft()

            val saveResult = runBlocking { customRepo.saveCustomFoodWithResult(draft) }
            assertTrue(saveResult is SaveCustomFoodResult.Success)
            val savedId = (saveResult as SaveCustomFoodResult.Success).foodId

            val vm = CustomFoodFormViewModel(
                savedStateHandle = SavedStateHandle(mapOf("foodId" to savedId)),
                customFoodsRepository = customRepo,
                foodsRepository = routingRepo,
                foodDao = foodDb.foodDao(),
                application = app
            )
            ShadowLooper.idleMainLooper()
            assertEquals("Nordic Grain · 300 g\nSource: Open Food Facts (ODbL)", vm.uiState.value.note)

            vm.onNameChange("Oat Crisps Edited")
            vm.onSave()
            ShadowLooper.idleMainLooper()

            val reloaded = runBlocking { customRepo.getCustomFoodByIdDirect(savedId) }!!
            assertEquals("Oat Crisps Edited", reloaded.name)
            assertEquals("Nordic Grain · 300 g\nSource: Open Food Facts (ODbL)", reloaded.note)
            assertEquals(
                1,
                Regex("Source: Open Food Facts \\(ODbL\\)").findAll(reloaded.note.orEmpty()).count()
            )
        } finally {
            ShadowLooper.idleMainLooper()
            customFoodDb.close()
            foodDb.close()
        }
    }
}
