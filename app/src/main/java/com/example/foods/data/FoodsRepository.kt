package com.example.foods.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

data class FoodMacros(
    val energyKcal: Double = 0.0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0
)

sealed interface ImportState {
    data object Idle : ImportState
    data class Importing(val progress: Float? = null) : ImportState
    data object Success : ImportState
    data class Error(val message: String) : ImportState
}

data class ParsedFoodLine(
    val food: FoodEntity,
    val fts: FoodFtsEntity,
    val portions: List<FoodPortionEntity>,
    val nutrients: List<FoodNutrientEntity>
)

/**
 * Pure function parsing one line of foods.jsonl.
 * - input: line string, nutrient keys, valueCount
 * - output: food + nutrient rows + portion rows, or null for a malformed line
 * - null nutrient entries are skipped (no food_nutrients row inserted)
 * - an n array longer than valueCount is truncated
 * - an n array shorter than valueCount is accepted
 * - portions are parsed into FoodPortionEntity
 */
fun parseFoodJsonLine(
    line: String,
    nutrientKeys: List<String>,
    valueCount: Int
): ParsedFoodLine? {
    val trimmed = line.trim()
    if (trimmed.isEmpty()) return null
    return try {
        val json = JSONObject(trimmed)
        val id = json.getString("id")
        val desc = json.getString("d")
        val category = json.optString("c", "")
        val source = json.optString("s", "USDA_SR_LEGACY")

        val food = FoodEntity(
            id = id,
            description = desc,
            category = category,
            source = source
        )
        val fts = FoodFtsEntity(description = desc, foodId = id)

        val nutrientEntities = mutableListOf<FoodNutrientEntity>()
        val nArray = json.optJSONArray("n")
        if (nArray != null) {
            val maxLen = minOf(nArray.length(), valueCount, nutrientKeys.size)
            for (i in 0 until maxLen) {
                if (!nArray.isNull(i)) {
                    val value = nArray.getDouble(i)
                    nutrientEntities.add(
                        FoodNutrientEntity(
                            foodId = id,
                            nutrientKey = nutrientKeys[i],
                            amountPer100g = value
                        )
                    )
                }
            }
        }

        val portionEntities = mutableListOf<FoodPortionEntity>()
        val pArray = json.optJSONArray("p")
        if (pArray != null) {
            for (i in 0 until pArray.length()) {
                val portionItem = pArray.optJSONArray(i)
                if (portionItem != null && portionItem.length() >= 2) {
                    val label = portionItem.getString(0)
                    val grams = portionItem.getDouble(1)
                    portionEntities.add(
                        FoodPortionEntity(
                            foodId = id,
                            label = label,
                            gramWeight = grams,
                            sortOrder = i
                        )
                    )
                }
            }
        }

        ParsedFoodLine(
            food = food,
            fts = fts,
            portions = portionEntities,
            nutrients = nutrientEntities
        )
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }
}

interface FoodsRepository {
    val importState: StateFlow<ImportState>
    fun searchFoods(query: String): Flow<List<FoodEntity>> = searchFoods(query, null)
    fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>>
    fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>>
    fun getFoodById(id: String): Flow<FoodEntity?>
    fun getPortions(foodId: String): Flow<List<FoodPortionEntity>>
    fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>>
    suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros>
    suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity>
    suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount>
    suspend fun getAllReportableNutrients(): List<NutrientEntity>
    suspend fun getSupplementFoodIds(foodIds: List<String>): Set<String> = emptySet()
    suspend fun findByBarcode(barcode: String): FoodEntity? = null
    suspend fun initializeDatabase()
    suspend fun seedIfEmpty()
}

class DefaultFoodsRepository(
    private val context: Context,
    private val foodDatabase: FoodDatabase
) : FoodsRepository {

    private val foodDao: FoodDao = foodDatabase.foodDao()

    private val _importState = MutableStateFlow<ImportState>(ImportState.Importing())
    override val importState: StateFlow<ImportState> = _importState.asStateFlow()

    companion object {
        fun buildFtsMatchQuery(query: String): String = com.example.foods.data.buildFtsMatchQuery(query)
    }

    override fun searchFoods(query: String, sourceFilter: String?): Flow<List<FoodEntity>> {
        val ftsMatch = buildFtsMatchQuery(query)
        if (ftsMatch.isEmpty()) {
            return flowOf(emptyList())
        }

        val trimmed = query.trim()
        // Escape % and _ in LIKE prefix
        val escapedPrefix = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val prefixMatch = "$escapedPrefix%"

        return if (sourceFilter != null && !sourceFilter.equals("ALL", ignoreCase = true)) {
            foodDao.searchFoodsFtsBySource(ftsQuery = ftsMatch, prefixQuery = prefixMatch, source = sourceFilter)
        } else {
            foodDao.searchFoodsFts(ftsQuery = ftsMatch, prefixQuery = prefixMatch)
        }
    }

    override fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>> {
        return foodDao.getFoodSourceCounts()
    }

    override fun getFoodById(id: String): Flow<FoodEntity?> {
        return foodDao.getFoodById(id)
    }

    override fun getPortions(foodId: String): Flow<List<FoodPortionEntity>> {
        return foodDao.getPortionsForFood(foodId)
    }

    override fun getNutrients(foodId: String): Flow<List<FoodNutrientDetail>> {
        return foodDao.getNutrientsForFood(foodId)
    }

    override suspend fun getMacrosForFoodIds(foodIds: List<String>): Map<String, FoodMacros> {
        if (foodIds.isEmpty()) return emptyMap()
        val entities = foodDao.getMacrosForFoodIds(foodIds.distinct())
        val resultMap = mutableMapOf<String, MutableMap<String, Double>>()

        entities.forEach { entity ->
            val macroMap = resultMap.getOrPut(entity.foodId) { mutableMapOf() }
            if (entity.amountPer100g != null) {
                macroMap[entity.nutrientKey] = entity.amountPer100g
            }
        }

        return resultMap.mapValues { (_, values) ->
            FoodMacros(
                energyKcal = values["energy_kcal"] ?: 0.0,
                proteinG = values["protein_g"] ?: 0.0,
                carbsG = values["carbs_g"] ?: 0.0,
                fatG = values["fat_g"] ?: 0.0
            )
        }
    }

    override suspend fun getFoodsByIds(foodIds: List<String>): Map<String, FoodEntity> {
        if (foodIds.isEmpty()) return emptyMap()
        return foodDao.getFoodsByIds(foodIds.distinct()).associateBy { it.id }
    }

    override suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount> {
        val distinct = foodIds.distinct()
        if (distinct.isEmpty()) return emptyList()
        // Query in chunks of at most 900 ids
        return distinct.chunked(900).flatMap { chunk ->
            foodDao.getNutrientsForFoodIds(chunk)
        }
    }

    override suspend fun getAllReportableNutrients(): List<NutrientEntity> {
        return foodDao.getAllReportableNutrients()
    }

    override suspend fun initializeDatabase() {
        withContext(Dispatchers.IO) {
            try {
                // Find asset paths
                val assetManager = context.assets
                val manifestPath = findAssetPath("manifest.json")
                val nutrientsPath = findAssetPath("nutrients.json")
                val foodsPath = findAssetPath("foods.jsonl")

                if (manifestPath == null || nutrientsPath == null || foodsPath == null) {
                    Log.w("FoodsRepository", "Foods data assets not found. Falling back to sample seeding if empty.")
                    seedFallbackIfEmpty()
                    _importState.value = ImportState.Success
                    return@withContext
                }

                // Read manifest.json
                val manifestString = assetManager.open(manifestPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val manifestJson = JSONObject(manifestString)
                val targetVersion = manifestJson.getInt("dataVersion")
                val expectedFoodCount = manifestJson.optInt("foodCount", -1)

                val currentVersionStr = foodDao.getDataMeta("data_version")
                val currentCount = foodDao.getFoodCount()

                if (currentVersionStr == targetVersion.toString() && currentCount > 0) {
                    Log.i("FoodsRepository", "Food database already at version $targetVersion with $currentCount items. Skipping import.")
                    _importState.value = ImportState.Success
                    return@withContext
                }

                Log.i("FoodsRepository", "Starting USDA food import to version $targetVersion (current version: $currentVersionStr, current count: $currentCount)")
                _importState.value = ImportState.Importing(0f)

                // Read nutrients.json
                val nutrientsString = assetManager.open(nutrientsPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val nutrientsJson = JSONObject(nutrientsString)
                val orderArray = nutrientsJson.getJSONArray("order")
                val nutrientEntities = ArrayList<NutrientEntity>(orderArray.length())
                val nutrientKeys = ArrayList<String>(orderArray.length())

                for (i in 0 until orderArray.length()) {
                    val obj = orderArray.getJSONObject(i)
                    val key = obj.getString("key")
                    val name = obj.getString("name")
                    val unit = obj.getString("unit")
                    val group = obj.getString("group")
                    val hasData = obj.optBoolean("hasData", false)
                    val note = if (obj.has("note") && !obj.isNull("note")) obj.getString("note") else null
                    nutrientKeys.add(key)
                    nutrientEntities.add(
                        NutrientEntity(
                            key = key,
                            name = name,
                            unit = unit,
                            group = group,
                            displayOrder = i + 1,
                            hasData = hasData,
                            note = note
                        )
                    )
                }

                // Validation rule: nutrients with hasData=true must be the first valueCount entries of nutrients.json
                val valueCount = nutrientEntities.count { it.hasData }
                var validOrder = true
                for (i in 0 until valueCount) {
                    if (!nutrientEntities[i].hasData) {
                        validOrder = false
                        break
                    }
                }
                if (validOrder) {
                    for (i in valueCount until nutrientEntities.size) {
                        if (nutrientEntities[i].hasData) {
                            validOrder = false
                            break
                        }
                    }
                }

                if (!validOrder) {
                    val errorMsg = "Invalid nutrient order: hasData=true nutrients must be the first $valueCount entries."
                    Log.e("FoodsRepository", errorMsg)
                    _importState.value = ImportState.Error(errorMsg)
                    seedFallbackIfEmpty()
                    return@withContext
                }

                // Open foods.jsonl for streaming line-by-line
                val foodsInputStream = assetManager.open(foodsPath)
                val reader = BufferedReader(InputStreamReader(foodsInputStream, Charsets.UTF_8))

                try {
                    // Single atomic transaction
                    foodDatabase.withTransaction {
                        // 1. Delete all existing reference tables
                        foodDao.deleteAllFoodPortions()
                        foodDao.deleteAllFoodNutrients()
                        foodDao.deleteAllFoodsFts()
                        foodDao.deleteAllNutrients()
                        foodDao.deleteAllFoods()
                        foodDao.deleteAllDataMeta()

                        // 2. Insert nutrients reference table
                        foodDao.insertNutrients(nutrientEntities)

                        // 3. Stream foods.jsonl line-by-line
                        val foodsBatch = ArrayList<FoodEntity>(500)
                        val ftsBatch = ArrayList<FoodFtsEntity>(500)
                        val portionsBatch = ArrayList<FoodPortionEntity>(1000)
                        val nutrientsBatch = ArrayList<FoodNutrientEntity>(20000)

                        var insertedFoodCount = 0
                        var skippedLinesCount = 0

                        var line: String? = reader.readLine()
                        while (line != null) {
                            val parsed = parseFoodJsonLine(line, nutrientKeys, valueCount)
                            if (parsed != null) {
                                foodsBatch.add(parsed.food)
                                ftsBatch.add(parsed.fts)
                                portionsBatch.addAll(parsed.portions)
                                nutrientsBatch.addAll(parsed.nutrients)
                                insertedFoodCount++

                                if (insertedFoodCount % 500 == 0) {
                                    val progress = if (expectedFoodCount > 0) {
                                        (insertedFoodCount.toFloat() / expectedFoodCount).coerceIn(0f, 1f)
                                    } else {
                                        null
                                    }
                                    _importState.value = ImportState.Importing(progress)
                                }

                                if (foodsBatch.size >= 500) {
                                    foodDao.insertFoods(foodsBatch)
                                    foodDao.insertFoodsFts(ftsBatch)
                                    foodsBatch.clear()
                                    ftsBatch.clear()
                                }

                                if (portionsBatch.size >= 1000) {
                                    foodDao.insertPortions(portionsBatch)
                                    portionsBatch.clear()
                                }

                                if (nutrientsBatch.size >= 20000) {
                                    foodDao.insertFoodNutrients(nutrientsBatch)
                                    nutrientsBatch.clear()
                                }
                            } else if (line.trim().isNotEmpty()) {
                                skippedLinesCount++
                            }
                            line = reader.readLine()
                        }

                        // Flush remaining items
                        if (foodsBatch.isNotEmpty()) {
                            foodDao.insertFoods(foodsBatch)
                            foodDao.insertFoodsFts(ftsBatch)
                            foodsBatch.clear()
                            ftsBatch.clear()
                        }
                        if (portionsBatch.isNotEmpty()) {
                            foodDao.insertPortions(portionsBatch)
                            portionsBatch.clear()
                        }
                        if (nutrientsBatch.isNotEmpty()) {
                            foodDao.insertFoodNutrients(nutrientsBatch)
                            nutrientsBatch.clear()
                        }

                        // Write data_meta version inside the same transaction
                        foodDao.insertDataMeta(DataMetaEntity(key = "data_version", value = targetVersion.toString()))

                        Log.i("FoodsRepository", "USDA import committed. Inserted $insertedFoodCount foods, skipped $skippedLinesCount lines. Expected from manifest: $expectedFoodCount")
                    }
                    _importState.value = ImportState.Success
                } finally {
                    reader.close()
                    foodsInputStream.close()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e("FoodsRepository", "Error during food database import: ${e.message}", e)
                _importState.value = ImportState.Error(e.message ?: "Failed to import foods data")
                seedFallbackIfEmpty()
            }
        }
    }

    override suspend fun seedIfEmpty() {
        initializeDatabase()
    }

    private suspend fun seedFallbackIfEmpty() {
        if (foodDao.getFoodCount() == 0) {
            FoodDatabaseCallback.seedDatabaseIfEmpty(foodDao)
        }
    }

    private fun findAssetPath(fileName: String): String? {
        val assetManager = context.assets
        val subPath = "foodsdata/$fileName"
        return try {
            assetManager.open(subPath).close()
            subPath
        } catch (_: Exception) {
            try {
                assetManager.open(fileName).close()
                fileName
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Builds a sanitized FTS4 MATCH query string.
 * - Strips double quotes from user tokens first so they cannot break the query syntax.
 * - Replaces hyphens, colons, parentheses, and any non-alphanumeric/non-whitespace symbols with spaces.
 * - Filters out empty tokens and FTS boolean operators (AND, OR, NOT).
 * - Each sanitized token becomes "token*" (quotes around token + asterisk inside).
 * - Empty or symbol-only queries return an empty string. Never throws on invalid inputs.
 */
fun buildFtsMatchQuery(query: String): String {
    if (query.isBlank()) return ""

    val withoutQuotes = query.replace("\"", "")

    val cleaned = buildString {
        for (ch in withoutQuotes) {
            if (ch.isLetterOrDigit() || ch.isWhitespace()) {
                append(ch)
            } else {
                append(' ')
            }
        }
    }

    val tokens = cleaned
        .split("\\s+".toRegex())
        .filter { it.isNotBlank() && it.uppercase() !in listOf("OR", "AND", "NOT") }

    if (tokens.isEmpty()) return ""

    return tokens.joinToString(" ") { "\"$it*\"" }
}
