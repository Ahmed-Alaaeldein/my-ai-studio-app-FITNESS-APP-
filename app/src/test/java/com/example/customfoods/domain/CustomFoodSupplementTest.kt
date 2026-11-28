package com.example.customfoods.domain

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.DefaultCustomFoodsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomFoodSupplementTest {

    private lateinit var database: CustomFoodDatabase
    private lateinit var repository: DefaultCustomFoodsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .allowMainThreadQueries()
            .build()
        repository = DefaultCustomFoodsRepository(database.customFoodDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun handComputedConversion_1_2gServing_100mgMagnesium_calculatesAccurately() {
        // Hand computation:
        // Serving = 1.2 g
        // Entered Magnesium = 100.0 mg per serving
        // Expected amountPer100g = 100.0 / 1.2 * 100.0 = 8333.3333... mg
        val servingGrams = 1.2
        val enteredMagnesiumMg = 100.0

        val per100gMagnesium = per100g(enteredMagnesiumMg, servingGrams)
        assertEquals(8333.3333, per100gMagnesium, 0.001)

        // When logged as 1 serving (1.2 g), contribution should equal the entered 100 mg
        val loggedGrams = 1.2
        val loggedContribution = per100gMagnesium * loggedGrams / 100.0
        assertEquals(100.0, loggedContribution, 0.001)
    }

    @Test
    fun autoPortion_1Serving_updatesWeightWhenEdited_neverDuplicates() = runBlocking {
        // Step 1: Create supplement with 1.2 g serving
        val initialDraft = CustomFoodDraft(
            name = "Magnesium Glycinate 500mg",
            category = "Supplement",
            isSupplement = true,
            supplementForm = "glycinate",
            servingBasis = ServingBasis.PER_SERVING,
            servingGrams = 1.2,
            enteredNutrients = mapOf("magnesium_mg" to 100.0),
            portions = emptyList() // No portions explicitly entered
        )

        val foodId = repository.saveCustomFood(initialDraft)
        assertNotNull(foodId)

        // Verify "1 serving" portion was automatically created with 1.2 g
        val initialPortions = repository.getPortionsDirect(foodId)
        assertEquals("Must have exactly 1 portion", 1, initialPortions.size)
        assertEquals("1 serving", initialPortions[0].label)
        assertEquals(1.2, initialPortions[0].gramWeight, 0.001)

        // Verify nutrients saved per 100g
        val nutrients = repository.getNutrientsDirect(foodId)
        assertEquals(1, nutrients.size)
        assertEquals("magnesium_mg", nutrients[0].nutrientKey)
        assertEquals(8333.3333, nutrients[0].amountPer100g, 0.001)

        // Step 2: Edit the supplement from 1.2 g serving to 1.5 g serving
        // The existing portions list (which now contains "1 serving") is passed along with the edit
        val updatedDraft = CustomFoodDraft(
            name = "Magnesium Glycinate 500mg",
            category = "Supplement",
            isSupplement = true,
            supplementForm = "glycinate",
            servingBasis = ServingBasis.PER_SERVING,
            servingGrams = 1.5,
            enteredNutrients = mapOf("magnesium_mg" to 100.0),
            portions = initialPortions.map { CustomPortionInput(it.label, it.gramWeight) }
        )

        val savedId = repository.saveCustomFood(updatedDraft, existingId = foodId)
        assertEquals(foodId, savedId)

        // Step 3: Assert exactly one "1 serving" portion at 1.5 g (NEVER duplicate)
        val updatedPortions = repository.getPortionsDirect(foodId)
        assertEquals("Must still have exactly 1 portion after edit", 1, updatedPortions.size)
        assertEquals("1 serving", updatedPortions[0].label)
        assertEquals("Portion weight must be updated to 1.5 g", 1.5, updatedPortions[0].gramWeight, 0.001)

        // Verify new per100g value with 1.5 g serving: 100.0 / 1.5 * 100.0 = 6666.6667
        val updatedNutrients = repository.getNutrientsDirect(foodId)
        assertEquals(1, updatedNutrients.size)
        assertEquals(6666.6667, updatedNutrients[0].amountPer100g, 0.001)
    }
}
