package com.example.foods.data

import com.example.customfoods.data.CustomFoodEntity
import com.example.customfoods.data.CustomFoodNutrientEntity
import com.example.customfoods.data.CustomFoodPortionEntity
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.diary.data.DiaryEntryEntity
import com.example.diary.domain.aggregateDayNutrients
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingFoodsRepositoryTest {

    private class FakeDefaultFoodsRepository : FoodsRepository {
        override val importState: StateFlow<ImportState> = MutableStateFlow(ImportState.Success)

        override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
            return flowOf(
                listOf(
                    FoodEntity(id = "1001", description = "USDA Butter", category = "Dairy", source = sourceFilter ?: "USDA_SR_LEGACY")
                )
            )
        }

        override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> {
            return flowOf(listOf(com.example.foods.domain.FoodSourceCount("USDA_SR_LEGACY", 1)))
        }

        override fun getFoodById(id: String): Flow<FoodEntity?> {
            return flowOf(
                if (id == "1001") FoodEntity(id = "1001", description = "USDA Butter", category = "Dairy", source = "USDA_SR_LEGACY")
                else null
            )
        }

        override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> {
            return flowOf(
                listOf(
                    FoodPortionEntity(id = 1, foodId = foodId, label = "1 tbsp", gramWeight = 14.0, sortOrder = 0)
                )
            )
        }

        override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> {
            return flowOf(
                listOf(
                    FoodNutrientDetail(
                        nutrientKey = "energy_kcal",
                        nutrientName = "Energy",
                        unit = "kcal",
                        group = "General",
                        displayOrder = 1,
                        amountPer100g = 717.0
                    )
                )
            )
        }

        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
            return foodIds.associateWith {
                FoodMacros(energyKcal = 717.0, proteinG = 0.85, carbsG = 0.06, fatG = 81.11)
            }
        }

        override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> {
            return foodIds.associateWith {
                FoodEntity(id = it, description = "USDA Butter", category = "Dairy", source = "USDA_SR_LEGACY")
            }
        }

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> {
            return foodIds.flatMap { id ->
                listOf(
                    FoodNutrientAmount(foodId = id, nutrientKey = "energy_kcal", amountPer100g = 717.0),
                    FoodNutrientAmount(foodId = id, nutrientKey = "fat_g", amountPer100g = 81.11)
                )
            }
        }

        override suspend fun getAllReportableNutrients(): List<NutrientEntity> {
            return emptyList()
        }

        override suspend fun initializeDatabase() {}
        override suspend fun seedIfEmpty() {}
    }

    private class FakeCustomFoodsRepository : CustomFoodsRepository {
        val foods = mutableMapOf<String, CustomFoodEntity>()
        val portions = mutableMapOf<String, List<CustomFoodPortionEntity>>()
        val nutrients = mutableMapOf<String, List<CustomFoodNutrientEntity>>()

        override fun getAllCustomFoods(): Flow<List<CustomFoodEntity>> = flowOf(foods.values.toList())

        override fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>> {
            return flowOf(foods.values.filter { it.name.contains(query, ignoreCase = true) })
        }

        override fun getCustomFoodById(id: String): Flow<CustomFoodEntity?> = flowOf(foods[id])

        override suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity? = foods[id]

        override suspend fun getCustomFoodsByIds(ids: List<String>): Map<String, CustomFoodEntity> {
            return ids.mapNotNull { id -> foods[id]?.let { id to it } }.toMap()
        }

        override fun getPortions(foodId: String): Flow<List<CustomFoodPortionEntity>> =
            flowOf(portions[foodId] ?: emptyList())

        override suspend fun getPortionsDirect(foodId: String): List<CustomFoodPortionEntity> =
            portions[foodId] ?: emptyList()

        override fun getNutrients(foodId: String): Flow<List<CustomFoodNutrientEntity>> =
            flowOf(nutrients[foodId] ?: emptyList())

        override suspend fun getNutrientsDirect(foodId: String): List<CustomFoodNutrientEntity> =
            nutrients[foodId] ?: emptyList()

        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity> {
            return foodIds.flatMap { nutrients[it] ?: emptyList() }
        }

        override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
            return foodIds.mapNotNull { id ->
                nutrients[id]?.let { list ->
                    val map = list.associate { it.nutrientKey to it.amountPer100g }
                    id to FoodMacros(
                        energyKcal = map["energy_kcal"] ?: 0.0,
                        proteinG = map["protein_g"] ?: 0.0,
                        carbsG = map["carbs_g"] ?: 0.0,
                        fatG = map["fat_g"] ?: 0.0
                    )
                }
            }.toMap()
        }

        override suspend fun getSupplementFoodIds(ids: List<String>): Set<String> {
            return ids.filter { foods[it]?.isSupplement == true }.toSet()
        }

        override suspend fun saveCustomFood(draft: CustomFoodDraft, existingId: String?): String {
            val id = existingId ?: "CUSTOM:test-1"
            foods[id] = CustomFoodEntity(id = id, name = draft.name, category = draft.category)
            portions[id] = draft.portions.mapIndexed { idx, p ->
                CustomFoodPortionEntity(id = (idx + 1).toLong(), foodId = id, label = p.label, gramWeight = p.gramWeight, sortOrder = idx)
            }
            nutrients[id] = draft.enteredNutrients.map { (k, v) ->
                CustomFoodNutrientEntity(foodId = id, nutrientKey = k, amountPer100g = v)
            }
            return id
        }

        override suspend fun deleteCustomFood(id: String) {
            foods.remove(id)
            portions.remove(id)
            nutrients.remove(id)
        }
    }

    private class FakeFoodDao(
        private val catalogNutrients: List<NutrientEntity> = emptyList()
    ) : FoodDao {
        override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> = flowOf(emptyList())
        override fun searchFoodsFtsBySource(ftsQuery: String, prefixQuery: String, source: String): Flow<List<FoodEntity>> = flowOf(emptyList())
        override suspend fun getFoodCount(): Int = 0
        override fun getAllFoods(): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun searchFoodsFts(ftsQuery: String, prefixQuery: String): Flow<List<FoodEntity>> = flowOf(emptyList())
        override fun getFoodById(foodId: String): Flow<FoodEntity?> = flowOf(null)
        override suspend fun getFoodsByIds(foodIds: List<String>): List<FoodEntity> = emptyList()
        override fun getPortionsForFood(foodId: String): Flow<List<FoodPortionEntity>> = flowOf(emptyList())
        override fun getNutrientsForFood(foodId: String): Flow<List<FoodNutrientDetail>> = flowOf(emptyList())
        override suspend fun getMacrosForFoodIds(foodIds: List<String>): List<FoodNutrientEntity> = emptyList()
        override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> = emptyList()
        override suspend fun getAllReportableNutrients(): List<NutrientEntity> = catalogNutrients.filter { it.hasData }
        override suspend fun getAllCatalogNutrients(): List<NutrientEntity> = catalogNutrients
        override suspend fun deleteAllFoods() {}
        override suspend fun deleteAllFoodsFts() {}
        override suspend fun deleteAllNutrients() {}
        override suspend fun deleteAllFoodNutrients() {}
        override suspend fun deleteAllFoodPortions() {}
        override suspend fun deleteAllDataMeta() {}
        override suspend fun getDataMeta(key: String): String? = null
        override suspend fun insertDataMeta(meta: DataMetaEntity) {}
        override suspend fun insertFoods(foods: List<FoodEntity>) {}
        override suspend fun insertFoodsFts(fts: List<FoodFtsEntity>) {}
        override suspend fun insertNutrients(nutrients: List<NutrientEntity>) {}
        override suspend fun insertFoodNutrients(foodNutrients: List<FoodNutrientEntity>) {}
        override suspend fun insertPortions(portions: List<FoodPortionEntity>) {}
    }

    @Test
    fun searchFoods_mergesCustomFirstThenUsda() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDefault = FakeDefaultFoodsRepository()
        val catalog = listOf(
            NutrientEntity("energy_kcal", "Energy", "kcal", "General", 1, true),
            NutrientEntity("protein_g", "Protein", "g", "General", 2, true)
        )
        val fakeDao = FakeFoodDao(catalog)
        val router = RoutingFoodsRepository(fakeDefault, fakeCustom, fakeDao)

        fakeCustom.saveCustomFood(
            CustomFoodDraft(
                name = "My Custom Shake",
                category = "Custom",
                servingGrams = 100.0,
                enteredNutrients = mapOf("energy_kcal" to 200.0)
            ),
            existingId = "CUSTOM:shake-1"
        )

        // Non-blank query includes custom foods
        val results = router.searchFoods("Shake").first()
        assertEquals(2, results.size)
        assertEquals("CUSTOM:shake-1", results[0].id)
        assertEquals("CUSTOM", results[0].source)
        assertEquals("1001", results[1].id)
        assertEquals("USDA_SR_LEGACY", results[1].source)
    }

    @Test
    fun searchFoods_blankQuery_skipsCustomFoods() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDefault = FakeDefaultFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val router = RoutingFoodsRepository(fakeDefault, fakeCustom, fakeDao)

        fakeCustom.saveCustomFood(
            CustomFoodDraft(
                name = "My Custom Shake",
                category = "Custom",
                servingGrams = 100.0,
                enteredNutrients = mapOf("energy_kcal" to 200.0)
            ),
            existingId = "CUSTOM:shake-1"
        )

        // Blank query skips custom foods
        val emptyResults = router.searchFoods("").first()
        assertEquals(1, emptyResults.size)
        assertEquals("1001", emptyResults[0].id)

        val whitespaceResults = router.searchFoods("   ").first()
        assertEquals(1, whitespaceResults.size)
        assertEquals("1001", whitespaceResults[0].id)
    }

    @Test
    fun getFoodById_routesByCustomPrefix() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDefault = FakeDefaultFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val router = RoutingFoodsRepository(fakeDefault, fakeCustom, fakeDao)

        fakeCustom.saveCustomFood(
            CustomFoodDraft(name = "Custom Bar", category = "Custom"),
            existingId = "CUSTOM:bar-1"
        )

        val customFood = router.getFoodById("CUSTOM:bar-1").first()
        assertNotNull(customFood)
        assertEquals("CUSTOM:bar-1", customFood?.id)
        assertEquals("Custom Bar", customFood?.description)
        assertEquals("CUSTOM", customFood?.source)

        val usdaFood = router.getFoodById("1001").first()
        assertNotNull(usdaFood)
        assertEquals("1001", usdaFood?.id)
        assertEquals("USDA Butter", usdaFood?.description)
    }

    @Test
    fun getNutrients_includesHasDataFalseNutrientWhenCustomFoodReportsIt() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDefault = FakeDefaultFoodsRepository()
        val catalog = listOf(
            NutrientEntity(key = "energy_kcal", name = "Energy", unit = "kcal", group = "General", displayOrder = 1, hasData = true),
            NutrientEntity(key = "protein_g", name = "Protein", unit = "g", group = "General", displayOrder = 2, hasData = true),
            NutrientEntity(key = "taurine_g", name = "Taurine", unit = "g", group = "Amino Acids", displayOrder = 50, hasData = false),
            NutrientEntity(key = "fluoride_ug", name = "Fluoride", unit = "µg", group = "Minerals", displayOrder = 60, hasData = false)
        )
        val fakeDao = FakeFoodDao(catalog)
        val router = RoutingFoodsRepository(fakeDefault, fakeCustom, fakeDao)

        fakeCustom.saveCustomFood(
            CustomFoodDraft(
                name = "Energy Drink with Taurine",
                category = "Beverages",
                servingGrams = 100.0,
                enteredNutrients = mapOf(
                    "energy_kcal" to 45.0,
                    "taurine_g" to 0.4
                )
            ),
            existingId = "CUSTOM:energy-1"
        )

        val nutrients = router.getNutrients("CUSTOM:energy-1").first()

        // Should include:
        // 1. energy_kcal (hasData=true, amount = 45.0)
        // 2. protein_g (hasData=true, amount = null because unrecorded)
        // 3. taurine_g (hasData=false, but custom food has value 0.4, so included!)
        // 4. fluoride_ug should NOT be included (hasData=false AND unrecorded)
        assertEquals(3, nutrients.size)
        assertEquals("energy_kcal", nutrients[0].nutrientKey)
        assertEquals(45.0, nutrients[0].amountPer100g ?: 0.0, 0.001)

        assertEquals("protein_g", nutrients[1].nutrientKey)
        assertNull(nutrients[1].amountPer100g)

        assertEquals("taurine_g", nutrients[2].nutrientKey)
        assertEquals(0.4, nutrients[2].amountPer100g ?: 0.0, 0.001)
    }

    @Test
    fun getMacrosAndNutrientsForFoodIds_partitionsAndMergesCorrectly() = runBlocking {
        val fakeCustom = FakeCustomFoodsRepository()
        val fakeDefault = FakeDefaultFoodsRepository()
        val fakeDao = FakeFoodDao(emptyList())
        val router = RoutingFoodsRepository(fakeDefault, fakeCustom, fakeDao)

        fakeCustom.saveCustomFood(
            CustomFoodDraft(
                name = "Custom Whey",
                category = "Supplements",
                servingGrams = 100.0,
                enteredNutrients = mapOf(
                    "energy_kcal" to 380.0,
                    "protein_g" to 80.0,
                    "carbs_g" to 5.0,
                    "fat_g" to 3.0
                )
            ),
            existingId = "CUSTOM:whey-1"
        )

        // getMacrosForFoodIds
        val macros = router.getMacrosForFoodIds(listOf("1001", "CUSTOM:whey-1"))
        assertEquals(2, macros.size)
        assertEquals(717.0, macros["1001"]?.energyKcal ?: 0.0, 0.001)
        assertEquals(380.0, macros["CUSTOM:whey-1"]?.energyKcal ?: 0.0, 0.001)
        assertEquals(80.0, macros["CUSTOM:whey-1"]?.proteinG ?: 0.0, 0.001)

        // getFoodsByIds
        val foods = router.getFoodsByIds(listOf("1001", "CUSTOM:whey-1"))
        assertEquals(2, foods.size)
        assertEquals("USDA Butter", foods["1001"]?.description)
        assertEquals("Custom Whey", foods["CUSTOM:whey-1"]?.description)

        // getNutrientsForFoodIds
        val nutrientAmounts = router.getNutrientsForFoodIds(listOf("1001", "CUSTOM:whey-1"))
        assertTrue(nutrientAmounts.any { it.foodId == "1001" && it.nutrientKey == "energy_kcal" })
        assertTrue(nutrientAmounts.any { it.foodId == "CUSTOM:whey-1" && it.nutrientKey == "protein_g" })
    }

    @Test
    fun getAllReportableNutrients_returnsAllCatalogNutrientsIncludingHasDataFalse() = runBlocking {
        val catalog = listOf(
            NutrientEntity(key = "energy_kcal", name = "Energy", unit = "kcal", group = "General", displayOrder = 1, hasData = true),
            NutrientEntity(key = "taurine_g", name = "Taurine", unit = "g", group = "Amino Acids", displayOrder = 50, hasData = false)
        )
        val router = RoutingFoodsRepository(FakeDefaultFoodsRepository(), FakeCustomFoodsRepository(), FakeFoodDao(catalog))
        val reportable = router.getAllReportableNutrients()

        assertEquals(2, reportable.size)
        assertEquals("energy_kcal", reportable[0].key)
        assertEquals("taurine_g", reportable[1].key)
    }

    @Test
    fun dayReportAggregator_customFoodWithHasDataFalseNutrientAppearsInReport() = runBlocking {
        // User correction 1:
        // "Add a test showing that a custom food with a value for a has_data = 0 nutrient (for example taurine_g)
        // is listed by the Day Report aggregator, while nutrients no logged food reports still do not appear."
        val catalog = listOf(
            NutrientEntity(key = "energy_kcal", name = "Energy", unit = "kcal", group = "General", displayOrder = 1, hasData = true),
            NutrientEntity(key = "protein_g", name = "Protein", unit = "g", group = "General", displayOrder = 2, hasData = true),
            NutrientEntity(key = "taurine_g", name = "Taurine", unit = "g", group = "Amino Acids", displayOrder = 50, hasData = false),
            NutrientEntity(key = "fluoride_ug", name = "Fluoride", unit = "µg", group = "Minerals", displayOrder = 60, hasData = false)
        )

        // Logged foods report: energy_kcal, protein_g, taurine_g. Fluoride is reported by NO food.
        val nutrientAmounts = listOf(
            FoodNutrientAmount(foodId = "CUSTOM:energy-1", nutrientKey = "energy_kcal", amountPer100g = 45.0),
            FoodNutrientAmount(foodId = "CUSTOM:energy-1", nutrientKey = "taurine_g", amountPer100g = 0.4),
            FoodNutrientAmount(foodId = "1001", nutrientKey = "energy_kcal", amountPer100g = 717.0),
            FoodNutrientAmount(foodId = "1001", nutrientKey = "protein_g", amountPer100g = 0.85)
        )

        val entries = listOf(
            DiaryEntryEntity(
                date = 1000L,
                meal = "BREAKFAST",
                foodId = "CUSTOM:energy-1",
                foodName = "Energy Drink with Taurine",
                grams = 100.0,
                servingLabel = "1 can",
                servingAmount = 1.0
            ),
            DiaryEntryEntity(
                date = 1000L,
                meal = "BREAKFAST",
                foodId = "1001",
                foodName = "USDA Butter",
                grams = 100.0,
                servingLabel = "1 serving",
                servingAmount = 1.0
            )
        )
        val existingFoods = mapOf(
            "CUSTOM:energy-1" to FoodEntity(id = "CUSTOM:energy-1", description = "Energy Drink with Taurine", category = "Beverages", source = "CUSTOM"),
            "1001" to FoodEntity(id = "1001", description = "USDA Butter", category = "Dairy", source = "USDA_SR_LEGACY")
        )

        val result = aggregateDayNutrients(
            entries = entries,
            existingFoods = existingFoods,
            amountsByFood = nutrientAmounts,
            nutrients = catalog
        )
        val allAggregatedNutrients = result.categories.flatMap { it.nutrients }
        val aggregatedByKey = allAggregatedNutrients.associateBy { it.nutrientKey }

        // Assert taurine_g (hasData=false) is listed because custom food reported it
        assertTrue(aggregatedByKey.containsKey("taurine_g"))
        assertEquals(0.4, aggregatedByKey["taurine_g"]?.totalAmount ?: 0.0, 0.001)

        // Assert energy_kcal and protein_g are listed
        assertTrue(aggregatedByKey.containsKey("energy_kcal"))
        assertTrue(aggregatedByKey.containsKey("protein_g"))

        // Assert fluoride_ug is NOT listed (no logged food reported it)
        assertFalse(aggregatedByKey.containsKey("fluoride_ug"))
    }

    @Test
    fun searchFoods_all_with_blank_query_returns_empty_list() = runBlocking {
        // In production DefaultFoodsRepository.searchFoods("") returns emptyList()
        val defaultRepo = object : FoodsRepository by FakeDefaultFoodsRepository() {
            override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
                return if (query.isBlank()) flowOf(emptyList()) else flowOf(listOf(FoodEntity(id = "1001", description = "USDA Butter", category = "Dairy", source = sourceFilter ?: "USDA_SR_LEGACY")))
            }
        }
        val customRepo = FakeCustomFoodsRepository()
        val dao = FakeFoodDao()
        val repo = RoutingFoodsRepository(defaultRepo, customRepo, dao)

        val result = repo.searchFoods("", "ALL").first()
        assertTrue(result.isEmpty())
    }

    @Test
    fun searchFoods_custom_filter_with_blank_query_lists_all_custom_foods_sorted_by_name() = runBlocking {
        val defaultRepo = FakeDefaultFoodsRepository()
        val customRepo = FakeCustomFoodsRepository()
        val dao = FakeFoodDao()

        customRepo.foods["CUSTOM:2"] = CustomFoodEntity(id = "CUSTOM:2", name = "Zucchini Bread", category = "Custom")
        customRepo.foods["CUSTOM:1"] = CustomFoodEntity(id = "CUSTOM:1", name = "Apple Tart", category = "Custom")

        val repo = RoutingFoodsRepository(defaultRepo, customRepo, dao)
        val result = repo.searchFoods("", "CUSTOM").first()
        assertEquals(2, result.size)
        assertEquals("Apple Tart", result[0].description)
        assertEquals("Zucchini Bread", result[1].description)
        assertEquals("CUSTOM", result[0].source)
        assertEquals("CUSTOM", result[1].source)
    }
}
