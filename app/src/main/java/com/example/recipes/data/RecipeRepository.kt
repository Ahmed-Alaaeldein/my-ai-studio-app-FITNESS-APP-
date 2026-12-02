package com.example.recipes.data

import androidx.room.withTransaction
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomFoodValidationError
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G
import com.example.customfoods.domain.MAX_CUSTOM_FOOD_MACROS_G_PER_100G
import com.example.customfoods.domain.NUTRIENT_KEY_CARBS_G
import com.example.customfoods.domain.NUTRIENT_KEY_ENERGY_KCAL
import com.example.customfoods.domain.NUTRIENT_KEY_FAT_G
import com.example.customfoods.domain.NUTRIENT_KEY_PROTEIN_G
import com.example.customfoods.domain.PORTION_LABEL_ONE_SERVING
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ServingBasis
import com.example.customfoods.domain.validateCustomFood
import com.example.foods.data.FoodEntity
import com.example.foods.data.FoodNutrientAmount
import com.example.foods.data.FoodsRepository
import com.example.recipes.domain.RECIPE_CATEGORY
import com.example.recipes.domain.RecipeIngredientCalculationInput
import com.example.recipes.domain.RecipeRuleIngredient
import com.example.recipes.domain.RecipeRuleValidationError
import com.example.recipes.domain.calculateRecipeNutrients
import com.example.recipes.domain.validateRecipeDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock

data class RecipeIngredientDraft(
    val foodId: String,
    val name: String,
    val grams: Double
)

data class RecipeDraft(
    val name: String,
    val ingredients: List<RecipeIngredientDraft>,
    val servings: Int,
    val cookedWeightG: Double? = null
)

data class LoadedRecipe(
    val foodId: String,
    val name: String,
    val servings: Int,
    val cookedWeightG: Double?,
    val ingredients: List<RecipeIngredientDraft>,
    val unavailableIngredientIds: Set<String>,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String = "USER",
    val isEstimate: Boolean = false
)

sealed interface SaveRecipeResult {
    data class Success(val foodId: String) : SaveRecipeResult
    data object InvalidName : SaveRecipeResult
    data object EmptyIngredients : SaveRecipeResult
    data object TooManyIngredients : SaveRecipeResult
    data class InvalidGrams(val foodId: String, val grams: Double) : SaveRecipeResult
    data class InvalidServings(val servings: Int) : SaveRecipeResult
    data class InvalidCookedWeight(val cookedWeightG: Double) : SaveRecipeResult
    data class DuplicateIngredient(val foodId: String) : SaveRecipeResult
    data class SelfReference(val foodId: String) : SaveRecipeResult
    data class UnavailableIngredients(val foodIds: List<String>) : SaveRecipeResult
    data object RecipeNotFound : SaveRecipeResult
    data object NoEnergyData : SaveRecipeResult
    data object EnergyTooHigh : SaveRecipeResult
    data object MacrosExceed100g : SaveRecipeResult
    data class RejectedByCustomFoodRules(val errors: List<CustomFoodValidationError>) : SaveRecipeResult
    data object SaveFailed : SaveRecipeResult
}

/**
 * Manages persisted user recipes backed by [CustomFoodDatabase].
 *
 * Snapshot & composition semantics:
 * - Saving a recipe snapshots ingredient metadata and computed per-100 g nutrients into
 *   `custom_foods`, `custom_food_nutrients`, `custom_food_portions`, `recipes`, and `recipe_ingredients`.
 *   Subsequent edits to an ingredient food do NOT propagate automatically to existing saved recipes.
 * - Because every saved recipe stores its computed nutrients in `custom_food_nutrients`, nested recipes
 *   are read directly through [FoodsRepository.getNutrientsForFoodIds] without recursive traversal.
 *
 * Edit semantics:
 * - Updating an existing recipe preserves its `foodId` and original `createdAt` timestamp, updates its
 *   nutrients/portions in place (which affects diary entries referencing that `foodId`), and replaces
 *   its `recipe_ingredients` rows atomically.
 * - Passing an `existingFoodId` that is missing or refers to a non-recipe custom food returns
 *   [SaveRecipeResult.RecipeNotFound].
 */
interface RecipeRepository {
    suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String? = null): SaveRecipeResult
    suspend fun loadRecipe(foodId: String): LoadedRecipe?
    suspend fun deleteRecipe(foodId: String): Boolean
    fun observeRecipeFoodIds(): Flow<Set<String>>
    fun observeEstimateFoodIds(): Flow<Set<String>> = flowOf(emptySet())
}

private class RecipeRollbackSignal(
    val result: SaveRecipeResult,
    cause: Throwable? = null
) : RuntimeException(cause)

internal sealed interface PreparedRecipeSave {
    data class Ready(
        val customFoodDraft: CustomFoodDraft,
        val resolvedFoods: Map<String, FoodEntity>
    ) : PreparedRecipeSave

    data class Rejected(val error: SaveRecipeResult) : PreparedRecipeSave
}

internal suspend fun prepareRecipeSavePayload(
    draft: RecipeDraft,
    existingFoodId: String?,
    foodsRepository: FoodsRepository
): PreparedRecipeSave {
    val ruleErrors = validateRecipeDraft(
        name = draft.name,
        ingredients = draft.ingredients.map { RecipeRuleIngredient(it.foodId, it.grams) },
        servings = draft.servings,
        cookedWeightG = draft.cookedWeightG,
        selfFoodId = existingFoodId
    )
    if (ruleErrors.isNotEmpty()) {
        return PreparedRecipeSave.Rejected(mapRecipeRuleErrorToSaveResult(ruleErrors.first()))
    }

    val distinctIngredientIds = draft.ingredients.map { it.foodId }.distinct()
    val resolvedFoods = fetchRecipeFoodsChunked(distinctIngredientIds, foodsRepository)
    val missingFoodIds = distinctIngredientIds.filterNot { resolvedFoods.containsKey(it) }
    if (missingFoodIds.isNotEmpty()) {
        return PreparedRecipeSave.Rejected(SaveRecipeResult.UnavailableIngredients(missingFoodIds))
    }

    val nutrientRows = fetchRecipeNutrientsChunked(distinctIngredientIds, foodsRepository)
    val nutrientsByFood = HashMap<String, MutableMap<String, Double>>()
    for (row in nutrientRows) {
        if (!row.amountPer100g.isFinite() || row.amountPer100g < 0.0) continue
        nutrientsByFood.getOrPut(row.foodId) { LinkedHashMap() }[row.nutrientKey] = row.amountPer100g
    }

    val calculation = calculateRecipeNutrients(
        ingredients = draft.ingredients.map { ing ->
            RecipeIngredientCalculationInput(
                foodId = ing.foodId,
                grams = ing.grams,
                nutrientsPer100g = nutrientsByFood[ing.foodId] ?: emptyMap()
            )
        },
        servings = draft.servings,
        cookedWeightG = draft.cookedWeightG
    )

    val energyPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_ENERGY_KCAL]
    if (energyPer100g == null || energyPer100g < 0.0) {
        return PreparedRecipeSave.Rejected(SaveRecipeResult.NoEnergyData)
    }
    if (energyPer100g > MAX_CUSTOM_FOOD_ENERGY_KCAL_PER_100G) {
        return PreparedRecipeSave.Rejected(SaveRecipeResult.EnergyTooHigh)
    }
    val proteinPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_PROTEIN_G] ?: 0.0
    val carbsPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_CARBS_G] ?: 0.0
    val fatPer100g = calculation.nutrientsPer100g[NUTRIENT_KEY_FAT_G] ?: 0.0
    if ((proteinPer100g + carbsPer100g + fatPer100g) > MAX_CUSTOM_FOOD_MACROS_G_PER_100G) {
        return PreparedRecipeSave.Rejected(SaveRecipeResult.MacrosExceed100g)
    }

    val customFoodDraft = CustomFoodDraft(
        name = draft.name.trim(),
        category = RECIPE_CATEGORY,
        note = null,
        barcode = null,
        isSupplement = false,
        supplementForm = null,
        servingBasis = ServingBasis.PER_100G,
        servingGrams = 100.0,
        enteredNutrients = calculation.nutrientsPer100g,
        exactPer100gNutrients = calculation.nutrientsPer100g,
        portions = listOf(
            CustomPortionInput(
                label = PORTION_LABEL_ONE_SERVING,
                gramWeight = calculation.servingGrams
            )
        )
    )

    val customValidation = validateCustomFood(customFoodDraft)
    if (!customValidation.isValid) {
        return PreparedRecipeSave.Rejected(
            SaveRecipeResult.RejectedByCustomFoodRules(customValidation.errors)
        )
    }

    return PreparedRecipeSave.Ready(
        customFoodDraft = customFoodDraft,
        resolvedFoods = resolvedFoods
    )
}

internal suspend fun fetchRecipeFoodsChunked(
    foodIds: List<String>,
    foodsRepository: FoodsRepository
): Map<String, FoodEntity> {
    if (foodIds.isEmpty()) return emptyMap()
    val combined = LinkedHashMap<String, FoodEntity>(foodIds.size)
    foodIds.distinct().chunked(DefaultRecipeRepository.SQL_BIND_CHUNK_SIZE).forEach { chunk ->
        combined.putAll(foodsRepository.getFoodsByIds(chunk))
    }
    return combined
}

internal suspend fun fetchRecipeNutrientsChunked(
    foodIds: List<String>,
    foodsRepository: FoodsRepository
): List<FoodNutrientAmount> {
    if (foodIds.isEmpty()) return emptyList()
    val combined = ArrayList<FoodNutrientAmount>()
    foodIds.distinct().chunked(DefaultRecipeRepository.SQL_BIND_CHUNK_SIZE).forEach { chunk ->
        combined.addAll(foodsRepository.getNutrientsForFoodIds(chunk))
    }
    return combined
}

private fun mapRecipeRuleErrorToSaveResult(error: RecipeRuleValidationError): SaveRecipeResult = when (error) {
    RecipeRuleValidationError.EmptyName -> SaveRecipeResult.InvalidName
    RecipeRuleValidationError.EmptyIngredients -> SaveRecipeResult.EmptyIngredients
    RecipeRuleValidationError.TooManyIngredients -> SaveRecipeResult.TooManyIngredients
    is RecipeRuleValidationError.InvalidIngredientGrams ->
        SaveRecipeResult.InvalidGrams(error.foodId, error.grams)
    is RecipeRuleValidationError.InvalidServings ->
        SaveRecipeResult.InvalidServings(error.servings)
    is RecipeRuleValidationError.InvalidCookedWeight ->
        SaveRecipeResult.InvalidCookedWeight(error.cookedWeightG)
    is RecipeRuleValidationError.DuplicateIngredient ->
        SaveRecipeResult.DuplicateIngredient(error.foodId)
    is RecipeRuleValidationError.SelfReferencingIngredient ->
        SaveRecipeResult.SelfReference(error.foodId)
}

class DefaultRecipeRepository(
    private val database: CustomFoodDatabase,
    private val recipeDao: RecipeDao,
    private val customFoodsRepository: CustomFoodsRepository,
    private val foodsRepository: FoodsRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val beforeCommitHook: (() -> Unit)? = null
) : RecipeRepository {

    companion object {
        const val SQL_BIND_CHUNK_SIZE = 500
    }

    override suspend fun saveRecipe(draft: RecipeDraft, existingFoodId: String?): SaveRecipeResult =
        withContext(ioDispatcher) {
            try {
                val existingRecipe = if (existingFoodId != null) {
                    recipeDao.getRecipeByFoodId(existingFoodId)
                        ?: return@withContext SaveRecipeResult.RecipeNotFound
                } else {
                    null
                }

                val prepared = when (
                    val payload = prepareRecipeSavePayload(draft, existingFoodId, foodsRepository)
                ) {
                    is PreparedRecipeSave.Ready -> payload
                    is PreparedRecipeSave.Rejected -> return@withContext payload.error
                }
                val customFoodDraft = prepared.customFoodDraft
                val resolvedFoods = prepared.resolvedFoods

                val savedId = database.withTransaction {
                    val now = clock.millis()
                    val verifiedExistingRecipe = if (existingFoodId != null) {
                        recipeDao.getRecipeByFoodId(existingFoodId)
                            ?: throw RecipeRollbackSignal(SaveRecipeResult.RecipeNotFound)
                    } else {
                        null
                    }

                    val customSaveOutcome = customFoodsRepository.saveCustomFoodWithResult(
                        customFoodDraft,
                        existingFoodId
                    )

                    val resolvedFoodId = when (customSaveOutcome) {
                        is SaveCustomFoodResult.Success -> customSaveOutcome.foodId
                        is SaveCustomFoodResult.DuplicateBarcode -> throw RecipeRollbackSignal(
                            SaveRecipeResult.SaveFailed
                        )
                    }

                    val recipeEntity = RecipeEntity(
                        foodId = resolvedFoodId,
                        servings = draft.servings,
                        cookedWeightG = draft.cookedWeightG,
                        source = "USER",
                        isEstimate = 0,
                        createdAt = verifiedExistingRecipe?.createdAt ?: existingRecipe?.createdAt ?: now,
                        updatedAt = now
                    )
                    recipeDao.insertRecipe(recipeEntity)

                    beforeCommitHook?.invoke()

                    recipeDao.deleteIngredientsForRecipe(resolvedFoodId)
                    val ingredientEntities = draft.ingredients.mapIndexed { index, ing ->
                        val resolvedName = ing.name.trim().ifEmpty {
                            resolvedFoods[ing.foodId]?.description.orEmpty()
                        }
                        RecipeIngredientEntity(
                            recipeFoodId = resolvedFoodId,
                            position = index,
                            ingredientFoodId = ing.foodId,
                            ingredientName = resolvedName,
                            grams = ing.grams
                        )
                    }
                    if (ingredientEntities.isNotEmpty()) {
                        recipeDao.insertIngredients(ingredientEntities)
                    }

                    resolvedFoodId
                }
                SaveRecipeResult.Success(savedId)
            } catch (e: CancellationException) {
                throw e
            } catch (signal: RecipeRollbackSignal) {
                signal.result
            } catch (_: Exception) {
                SaveRecipeResult.SaveFailed
            }
        }

    override suspend fun loadRecipe(foodId: String): LoadedRecipe? = withContext(ioDispatcher) {
        val recipe = recipeDao.getRecipeByFoodId(foodId) ?: return@withContext null
        val customFood = customFoodsRepository.getCustomFoodByIdDirect(foodId) ?: return@withContext null
        val ingredientRows = recipeDao.getIngredientsForRecipe(foodId)
        val ingredientIds = ingredientRows.map { it.ingredientFoodId }.distinct()
        val availableFoods = fetchFoodsChunked(ingredientIds)
        val unavailableIds = ingredientIds.filterNot { availableFoods.containsKey(it) }.toSet()

        LoadedRecipe(
            foodId = recipe.foodId,
            name = customFood.name,
            servings = recipe.servings,
            cookedWeightG = recipe.cookedWeightG,
            ingredients = ingredientRows.map { row ->
                RecipeIngredientDraft(
                    foodId = row.ingredientFoodId,
                    name = row.ingredientName,
                    grams = row.grams
                )
            },
            unavailableIngredientIds = unavailableIds,
            createdAt = recipe.createdAt,
            updatedAt = recipe.updatedAt,
            source = recipe.source,
            isEstimate = recipe.isEstimate != 0
        )
    }

    override suspend fun deleteRecipe(foodId: String): Boolean = withContext(ioDispatcher) {
        if (recipeDao.getRecipeByFoodId(foodId) == null) {
            return@withContext false
        }
        customFoodsRepository.deleteCustomFood(foodId)
        true
    }

    override fun observeRecipeFoodIds(): Flow<Set<String>> =
        recipeDao.observeRecipeFoodIds().map { it.toSet() }

    override fun observeEstimateFoodIds(): Flow<Set<String>> =
        recipeDao.observeEstimateFoodIds().map { it.toSet() }

    private suspend fun fetchFoodsChunked(foodIds: List<String>): Map<String, FoodEntity> =
        fetchRecipeFoodsChunked(foodIds, foodsRepository)
}
