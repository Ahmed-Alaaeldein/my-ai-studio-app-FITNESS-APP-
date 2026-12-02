package com.example.recipes.bundled.data

import android.content.res.AssetManager
import android.util.Log
import androidx.room.withTransaction
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.foods.data.FoodsRepository
import com.example.recipes.bundled.domain.BundledImportAction
import com.example.recipes.bundled.domain.BundledPackManifest
import com.example.recipes.bundled.domain.BundledPackParser
import com.example.recipes.bundled.domain.BundledRecipeInput
import com.example.recipes.bundled.domain.decideBundledImportAction
import com.example.recipes.data.PreparedRecipeSave
import com.example.recipes.data.RecipeDao
import com.example.recipes.data.RecipeDraft
import com.example.recipes.data.RecipeEntity
import com.example.recipes.data.RecipeIngredientDraft
import com.example.recipes.data.RecipeIngredientEntity
import com.example.recipes.data.prepareRecipeSavePayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.Clock

data class ImportReport(
    val packsScanned: Int = 0,
    val created: Int = 0,
    val updated: Int = 0,
    val skippedUpToDate: Int = 0,
    val skippedUserOwned: Int = 0,
    val skippedDeleted: Int = 0,
    val skippedCollision: Int = 0,
    val skippedInvalidOrMissing: Int = 0,
    val failed: Int = 0
)

class BundledImporter(
    private val database: CustomFoodDatabase,
    private val recipeDao: RecipeDao,
    private val bundledRecipeDao: BundledRecipeDao,
    private val customFoodsRepository: CustomFoodsRepository,
    private val foodsRepository: FoodsRepository,
    private val listPacks: () -> List<String>,
    private val openAsset: (String) -> InputStream?,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val beforeCommitHook: ((recipeKey: String) -> Unit)? = null
) {

    constructor(
        assetManager: AssetManager,
        database: CustomFoodDatabase,
        recipeDao: RecipeDao,
        bundledRecipeDao: BundledRecipeDao,
        customFoodsRepository: CustomFoodsRepository,
        foodsRepository: FoodsRepository,
        clock: Clock = Clock.systemUTC(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        beforeCommitHook: ((recipeKey: String) -> Unit)? = null
    ) : this(
        database = database,
        recipeDao = recipeDao,
        bundledRecipeDao = bundledRecipeDao,
        customFoodsRepository = customFoodsRepository,
        foodsRepository = foodsRepository,
        listPacks = {
            try {
                assetManager.list(RECIPES_ASSETS_ROOT)?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }
        },
        openAsset = { path ->
            try {
                assetManager.open(path)
            } catch (_: Exception) {
                null
            }
        },
        clock = clock,
        ioDispatcher = ioDispatcher,
        beforeCommitHook = beforeCommitHook
    )

    private val importMutex = Mutex()

    suspend fun importAllPacks(): ImportReport = importMutex.withLock {
        withContext(ioDispatcher) {
            var packsScanned = 0
            var created = 0
            var updated = 0
            var skippedUpToDate = 0
            var skippedUserOwned = 0
            var skippedDeleted = 0
            var skippedCollision = 0
            var skippedInvalidOrMissing = 0
            var failed = 0

            val packDirs = try {
                listPacks().distinct().sorted()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }

            for (packDir in packDirs) {
                val manifestText = readTextAsset("$RECIPES_ASSETS_ROOT/$packDir/$FILE_MANIFEST")
                if (manifestText == null) {
                    skippedInvalidOrMissing++
                    continue
                }
                val manifest = BundledPackParser.parseManifest(manifestText)
                if (manifest == null) {
                    skippedInvalidOrMissing++
                    continue
                }

                val jsonlStream = try {
                    openAsset("$RECIPES_ASSETS_ROOT/$packDir/$FILE_RECIPES")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (jsonlStream == null) {
                    skippedInvalidOrMissing++
                    continue
                }

                val parseResult = jsonlStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    BundledPackParser.parseRecipesJsonl(reader)
                }

                packsScanned++
                skippedInvalidOrMissing += parseResult.skippedCount

                for (dish in parseResult.recipes) {
                    try {
                        when (importSingleDish(manifest, dish)) {
                            BundledImportAction.CREATE -> created++
                            BundledImportAction.UPDATE -> updated++
                            BundledImportAction.SKIP_UP_TO_DATE -> skippedUpToDate++
                            BundledImportAction.SKIP_USER_OWNED -> skippedUserOwned++
                            BundledImportAction.SKIP_DELETED -> skippedDeleted++
                            BundledImportAction.SKIP_COLLISION -> skippedCollision++
                            null -> skippedInvalidOrMissing++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed++
                    }
                }
            }

            val report = ImportReport(
                packsScanned = packsScanned,
                created = created,
                updated = updated,
                skippedUpToDate = skippedUpToDate,
                skippedUserOwned = skippedUserOwned,
                skippedDeleted = skippedDeleted,
                skippedCollision = skippedCollision,
                skippedInvalidOrMissing = skippedInvalidOrMissing,
                failed = failed
            )

            Log.i(
                TAG,
                "Bundled recipes import summary: packs=${report.packsScanned}, " +
                    "created=${report.created}, updated=${report.updated}, " +
                    "skippedUpToDate=${report.skippedUpToDate}, skippedUserOwned=${report.skippedUserOwned}, " +
                    "skippedDeleted=${report.skippedDeleted}, skippedCollision=${report.skippedCollision}, " +
                    "skippedInvalidOrMissing=${report.skippedInvalidOrMissing}, failed=${report.failed}"
            )

            report
        }
    }

    private suspend fun importSingleDish(
        manifest: BundledPackManifest,
        dish: BundledRecipeInput
    ): BundledImportAction? {
        val stableId = dish.stableId
        val preAction = decideBundledImportAction(
            manifestVersion = manifest.dataVersion,
            logRow = bundledRecipeDao.getLogByKey(dish.key),
            existingRecipe = recipeDao.getRecipeByFoodId(stableId),
            existingCustomFood = customFoodsRepository.getCustomFoodByIdDirect(stableId)
        )
        if (preAction != BundledImportAction.CREATE && preAction != BundledImportAction.UPDATE) {
            return preAction
        }

        val draft = RecipeDraft(
            name = dish.name,
            ingredients = dish.ingredients.map { ing ->
                RecipeIngredientDraft(
                    foodId = ing.foodId,
                    name = ing.name,
                    grams = ing.grams
                )
            },
            servings = dish.servings,
            cookedWeightG = dish.cookedWeightG
        )

        val prepared = when (
            val payload = prepareRecipeSavePayload(
                draft = draft,
                existingFoodId = stableId,
                foodsRepository = foodsRepository
            )
        ) {
            is PreparedRecipeSave.Ready -> payload
            is PreparedRecipeSave.Rejected -> return null
        }

        return database.withTransaction {
            val txLog = bundledRecipeDao.getLogByKey(dish.key)
            val txExistingRecipe = recipeDao.getRecipeByFoodId(stableId)
            val txExistingFood = customFoodsRepository.getCustomFoodByIdDirect(stableId)

            val txAction = decideBundledImportAction(
                manifestVersion = manifest.dataVersion,
                logRow = txLog,
                existingRecipe = txExistingRecipe,
                existingCustomFood = txExistingFood
            )
            if (txAction != BundledImportAction.CREATE && txAction != BundledImportAction.UPDATE) {
                return@withTransaction txAction
            }

            val customSaveOutcome = customFoodsRepository.saveCustomFoodWithResult(
                draft = prepared.customFoodDraft,
                existingId = stableId
            )
            if (customSaveOutcome !is SaveCustomFoodResult.Success) {
                throw IllegalStateException("Unexpected custom food save outcome for $stableId")
            }

            val now = clock.millis()
            val recipeEntity = RecipeEntity(
                foodId = stableId,
                servings = dish.servings,
                cookedWeightG = dish.cookedWeightG,
                source = "BUNDLED",
                isEstimate = 1,
                createdAt = txExistingRecipe?.createdAt ?: txExistingFood?.createdAt ?: now,
                updatedAt = now
            )
            recipeDao.insertRecipe(recipeEntity)

            recipeDao.deleteIngredientsForRecipe(stableId)
            val ingredientEntities = dish.ingredients.mapIndexed { index, ing ->
                val resolvedName = ing.name.trim().ifEmpty {
                    prepared.resolvedFoods[ing.foodId]?.description.orEmpty()
                }
                RecipeIngredientEntity(
                    recipeFoodId = stableId,
                    position = index,
                    ingredientFoodId = ing.foodId,
                    ingredientName = resolvedName,
                    grams = ing.grams
                )
            }
            if (ingredientEntities.isNotEmpty()) {
                recipeDao.insertIngredients(ingredientEntities)
            }

            bundledRecipeDao.upsertLog(
                BundledRecipeLogEntity(
                    recipeKey = dish.key,
                    packId = manifest.packId,
                    foodId = stableId,
                    importedVersion = manifest.dataVersion,
                    importedAt = now
                )
            )

            beforeCommitHook?.invoke(dish.key)
            txAction
        }
    }

    private fun readTextAsset(path: String): String? {
        val stream = try {
            openAsset(path)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "BundledImporter"
        const val RECIPES_ASSETS_ROOT = "recipes"
        const val FILE_MANIFEST = "manifest.json"
        const val FILE_RECIPES = "recipes.jsonl"
    }
}
