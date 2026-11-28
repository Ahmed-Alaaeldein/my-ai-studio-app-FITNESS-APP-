package com.example.foods.data

import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.isCustomId
import com.example.foods.domain.FoodSourceCount
import com.example.foods.domain.FoodSourceFilterLogic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class RoutingFoodsRepository(
    private val defaultFoodsRepository: FoodsRepository,
    private val customFoodsRepository: CustomFoodsRepository,
    private val foodDao: FoodDao
) : FoodsRepository {

    override val importState: StateFlow<ImportState>
        get() = defaultFoodsRepository.importState

    override fun searchFoods(query: String): Flow<List<FoodEntity>> {
        return searchFoods(query, null)
    }

    override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
        val decision = FoodSourceFilterLogic.decideSearchRouting(sourceFilter, query)

        val customFlow: Flow<List<FoodEntity>> = when {
            decision.listAllCustomWhenBlank -> {
                customFoodsRepository.getAllCustomFoods().map { list ->
                    list.sortedBy { it.name.lowercase() }.map { customFood ->
                        FoodEntity(
                            id = customFood.id,
                            description = customFood.name,
                            category = customFood.category,
                            source = "CUSTOM"
                        )
                    }
                }
            }
            decision.queryCustom -> {
                val trimmed = query.trim()
                if (trimmed.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    customFoodsRepository.searchCustomFoods(trimmed).map { list ->
                        list.map { customFood ->
                            FoodEntity(
                                id = customFood.id,
                                description = customFood.name,
                                category = customFood.category,
                                source = "CUSTOM"
                            )
                        }
                    }
                }
            }
            else -> flowOf(emptyList())
        }

        val defaultFlow: Flow<List<FoodEntity>> = if (decision.queryDefault) {
            defaultFoodsRepository.searchFoods(query.trim(), decision.defaultSourceKey)
        } else {
            flowOf(emptyList())
        }

        return combine(customFlow, defaultFlow) { customEntities, defaultEntities ->
            (customEntities + defaultEntities).take(100)
        }
    }

    override fun getFoodSourceCounts(): Flow<List<FoodSourceCount>> {
        return defaultFoodsRepository.getFoodSourceCounts()
    }

    override fun getFoodById(id: String): Flow<FoodEntity?> {
        return if (isCustomId(id)) {
            customFoodsRepository.getCustomFoodById(id).map { custom ->
                custom?.let {
                    FoodEntity(
                        id = it.id,
                        description = it.name,
                        category = it.category,
                        source = "CUSTOM"
                    )
                }
            }
        } else {
            defaultFoodsRepository.getFoodById(id)
        }
    }

    override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> {
        return if (isCustomId(foodId)) {
            customFoodsRepository.getPortions(foodId).map { portions ->
                portions.map { portion ->
                    FoodPortionEntity(
                        id = portion.id,
                        foodId = portion.foodId,
                        label = portion.label,
                        gramWeight = portion.gramWeight,
                        sortOrder = portion.sortOrder
                    )
                }
            }
        } else {
            defaultFoodsRepository.getPortions(foodId)
        }
    }

    override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> {
        return if (isCustomId(foodId)) {
            customFoodsRepository.getNutrients(foodId).map { customNutrients ->
                val nutrientMap = customNutrients.associateBy { it.nutrientKey }
                val catalog = foodDao.getAllCatalogNutrients()

                catalog.mapNotNull { nutrient ->
                    val customVal = nutrientMap[nutrient.key]?.amountPer100g
                    if (nutrient.hasData || customVal != null) {
                        FoodNutrientDetail(
                            nutrientKey = nutrient.key,
                            nutrientName = nutrient.name,
                            unit = nutrient.unit,
                            group = nutrient.group,
                            displayOrder = nutrient.displayOrder,
                            amountPer100g = customVal
                        )
                    } else {
                        null
                    }
                }.sortedBy { it.displayOrder }
            }
        } else {
            defaultFoodsRepository.getNutrients(foodId)
        }
    }

    override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
        if (foodIds.isEmpty()) return emptyMap()
        val (customIds, usdaIds) = foodIds.partition { isCustomId(it) }

        val usdaMacros = if (usdaIds.isNotEmpty()) {
            defaultFoodsRepository.getMacrosForFoodIds(usdaIds)
        } else emptyMap()

        val customMacros = if (customIds.isNotEmpty()) {
            customFoodsRepository.getMacrosForFoodIds(customIds)
        } else emptyMap()

        return usdaMacros + customMacros
    }

    override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> {
        if (foodIds.isEmpty()) return emptyMap()
        val (customIds, usdaIds) = foodIds.partition { isCustomId(it) }

        val usdaFoods = if (usdaIds.isNotEmpty()) {
            defaultFoodsRepository.getFoodsByIds(usdaIds)
        } else emptyMap()

        val customFoods = if (customIds.isNotEmpty()) {
            customFoodsRepository.getCustomFoodsByIds(customIds).mapValues { (_, food) ->
                FoodEntity(
                    id = food.id,
                    description = food.name,
                    category = food.category,
                    source = "CUSTOM"
                )
            }
        } else emptyMap()

        return usdaFoods + customFoods
    }

    override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> {
        if (foodIds.isEmpty()) return emptyList()
        val (customIds, usdaIds) = foodIds.partition { isCustomId(it) }

        val usdaNutrients = if (usdaIds.isNotEmpty()) {
            defaultFoodsRepository.getNutrientsForFoodIds(usdaIds)
        } else emptyList()

        val customNutrients = if (customIds.isNotEmpty()) {
            customFoodsRepository.getNutrientsForFoodIds(customIds).map {
                FoodNutrientAmount(
                    foodId = it.foodId,
                    nutrientKey = it.nutrientKey,
                    amountPer100g = it.amountPer100g
                )
            }
        } else emptyList()

        return usdaNutrients + customNutrients
    }

    override suspend fun getAllReportableNutrients(): List<NutrientEntity> {
        // Return all 96 catalog nutrients in display order so custom foods
        // reporting has_data = 0 nutrients (e.g. taurine) can appear in day reports
        return foodDao.getAllCatalogNutrients()
    }

    override suspend fun getSupplementFoodIds(foodIds: List<String>): Set<String> {
        if (foodIds.isEmpty()) return emptySet()
        val customIds = foodIds.filter { isCustomId(it) }
        return if (customIds.isNotEmpty()) {
            customFoodsRepository.getSupplementFoodIds(customIds)
        } else {
            emptySet()
        }
    }

    override suspend fun findByBarcode(barcode: String): FoodEntity? {
        val normalized = com.example.customfoods.domain.BarcodeNormalizer.normalize(barcode) ?: return null
        val custom = customFoodsRepository.findByBarcode(normalized) ?: return null
        return FoodEntity(
            id = custom.id,
            description = custom.name,
            category = custom.category,
            source = "CUSTOM"
        )
    }

    override suspend fun initializeDatabase() {
        defaultFoodsRepository.initializeDatabase()
    }

    override suspend fun seedIfEmpty() {
        defaultFoodsRepository.seedIfEmpty()
    }
}
