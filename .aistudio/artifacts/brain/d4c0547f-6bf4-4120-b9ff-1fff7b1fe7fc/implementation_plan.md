# Phase 18B — Part 1 of 2: Recipes Data Layer, Calculator and Backup (Step 0 Plan)

## Title & Summary
Implementation plan for **Phase 18B Part 1: Recipes Data Layer, Calculator, and Backup**, introducing recipe storage in `CustomFoodDatabase` (v3 -> v4), pure ingredient nutrition calculation and validation rules, repository operations wrapped in a single Room transaction, and backup/restore backwards compatibility with v3.

---

## a) Exact New and Edited File List

### New Files
1. `app/src/main/java/com/example/recipes/data/RecipeEntity.kt` — Entity definitions for `RecipeEntity` and `RecipeIngredientEntity`.
2. `app/src/main/java/com/example/recipes/data/RecipeDao.kt` — Room DAO for recipe and ingredient persistence.
3. `app/src/main/java/com/example/recipes/data/RecipeRepository.kt` — Interface and `DefaultRecipeRepository` implementation.
4. `app/src/main/java/com/example/recipes/domain/RecipeCalculator.kt` — Pure nutrition calculator with 4-decimal rounding and macro calculations.
5. `app/src/main/java/com/example/recipes/domain/RecipeRules.kt` — Pure validation rules and result types.
6. `app/src/test/java/com/example/recipes/domain/RecipeCalculatorTest.kt` — Pure JVM tests for recipe nutrient calculations.
7. `app/src/test/java/com/example/recipes/domain/RecipeRulesTest.kt` — Pure JVM tests for recipe validation rules.
8. `app/src/test/java/com/example/recipes/data/RecipeDaoTest.kt` — Robolectric tests for DAO and cascade deletes.
9. `app/src/test/java/com/example/recipes/data/CustomDbMig3To4Test.kt` — Robolectric migration test for CustomFoodDatabase v3 -> v4.
10. `app/src/test/java/com/example/recipes/data/RecipeRepositoryTest.kt` — Robolectric repository tests with in-memory DBs and failure rollback.
11. `app/src/test/java/com/example/recipes/data/RecipeBackupTest.kt` — Robolectric backup/restore compatibility tests.

### Edited Files
1. `app/src/main/java/com/example/workouts/ui/VideoMediaDisplay.kt` — Housekeeping: wrap `BoxWithConstraints` in `key(assetPath) { ... }`.
2. `app/src/main/java/com/example/customfoods/data/CustomFoodDatabase.kt` — Bump to version 4, add entities, AutoMigration(3, 4), and `recipeDao()`.
3. `app/src/main/java/com/example/backup/data/BackupRestoreEngine.kt` — Add `KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES` and validate historical hashes for `custom_foods.db`.
4. `app/src/main/java/com/example/di/AppContainer.kt` — Expose `recipeRepository: RecipeRepository` in `AppContainer` and `DefaultAppContainer`.
5. `app/src/test/java/com/example/backup/BackupRoundTripTest.kt` — Line 210: resolve highest schema version fixture for `CustomFoodDatabase` dynamically.

---

## b) Entities, DAO Signatures, and AutoMigration Diff

### Entities
```kotlin
package com.example.recipes.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.customfoods.data.CustomFoodEntity

@Entity(
    tableName = "recipes",
    foreignKeys = [
        ForeignKey(
            entity = CustomFoodEntity::class,
            parentColumns = ["id"],
            childColumns = ["food_id"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class RecipeEntity(
    @PrimaryKey
    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "servings")
    val servings: Int,

    @ColumnInfo(name = "cooked_weight_g")
    val cookedWeightG: Double? = null,

    @ColumnInfo(name = "source", defaultValue = "USER")
    val source: String = "USER",

    @ColumnInfo(name = "is_estimate", defaultValue = "0")
    val isEstimate: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["food_id"],
            childColumns = ["recipe_food_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["recipe_food_id"], name = "index_recipe_ingredients_recipe_food_id")
    ]
)
data class RecipeIngredientEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "recipe_food_id")
    val recipeFoodId: String,

    @ColumnInfo(name = "position")
    val position: Int,

    @ColumnInfo(name = "ingredient_food_id")
    val ingredientFoodId: String,

    @ColumnInfo(name = "ingredient_name")
    val ingredientName: String,

    @ColumnInfo(name = "grams")
    val grams: Double
)
```

### DAO Signatures
```kotlin
package com.example.recipes.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface RecipeDao {
    @Query("SELECT * FROM recipes WHERE food_id = :foodId LIMIT 1")
    suspend fun getRecipeByFoodId(foodId: String): RecipeEntity?

    @Query("SELECT * FROM recipe_ingredients WHERE recipe_food_id = :recipeFoodId ORDER BY position ASC")
    suspend fun getIngredientsForRecipe(recipeFoodId: String): List<RecipeIngredientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredients(ingredients: List<RecipeIngredientEntity>)

    @Query("DELETE FROM recipe_ingredients WHERE recipe_food_id = :recipeFoodId")
    suspend fun deleteIngredientsForRecipe(recipeFoodId: String)

    @Query("DELETE FROM recipes WHERE food_id = :foodId")
    suspend fun deleteRecipe(foodId: String)

    @Query("SELECT COUNT(*) FROM recipes")
    suspend fun getRecipeCount(): Int

    @Query("SELECT COUNT(*) FROM recipe_ingredients")
    suspend fun getIngredientCount(): Int
}
```

### AutoMigration Diff (`CustomFoodDatabase.kt`)
```kotlin
@Database(
    entities = [
        CustomFoodEntity::class,
        CustomFoodNutrientEntity::class,
        CustomFoodPortionEntity::class,
        RecipeEntity::class,
        RecipeIngredientEntity::class
    ],
    version = 4,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4)
    ],
    exportSchema = true
)
abstract class CustomFoodDatabase : RoomDatabase() {
    abstract fun customFoodDao(): CustomFoodDao
    abstract fun recipeDao(): RecipeDao
    // ...
```

---

## c) CustomFoodDraft Building, Validation, and Transaction Management

### CustomFoodDraft Building
```kotlin
val portionGramWeight = result.totalWeightG / draft.servings
val customFoodDraft = CustomFoodDraft(
    name = draft.name.trim(),
    category = RECIPE_CATEGORY, // "Recipe"
    note = null,
    barcode = null,
    isSupplement = false,
    supplementForm = null,
    servingBasis = ServingBasis.PER_100G,
    servingGrams = 100.0,
    enteredNutrients = result.nutrientsPer100g,
    exactPer100gNutrients = result.nutrientsPer100g,
    portions = listOf(CustomPortionInput(label = PORTION_LABEL_ONE_SERVING, gramWeight = portionGramWeight))
)
```

### Validation Requirements
The draft passes `validateCustomFood(draft)`:
1. Non-empty food name (`EMPTY_NAME`).
2. Serving size > 0 (100.0 g).
3. No negative nutrient amounts or portion gram weights (`NEGATIVE_VALUE`).
4. `energy_kcal` present and >= 0 (`MISSING_ENERGY`).
5. Energy per 100g <= 900.0 kcal (`ENERGY_EXCEEDS_MAXIMUM`).
6. Sum of macros per 100g (`protein_g + carbs_g + fat_g`) <= 100.0 g (`MACROS_EXCEED_100G`).
7. Exactly one portion with label `"1 serving"`, gram weight > 0, and no duplicates (`INVALID_PORTION`, `DUPLICATE_PORTION_LABEL`).

### Wrapping in ONE Room Transaction
- `CustomFoodDatabase` is owned by `DefaultAppContainer` and injected directly into `DefaultRecipeRepository(database, customFoodsRepository, ...)`.
- In `saveRecipe`, `database.withTransaction` wraps:
  1. `customFoodsRepository.saveCustomFood(customFoodDraft, existingId)`
  2. `recipeDao.insertRecipe(recipeEntity)`
  3. `recipeDao.deleteIngredientsForRecipe(foodId)`
  4. `recipeDao.insertIngredients(ingredientEntities)`
- Because `customFoodsRepository` operates on the exact same database instance, all operations participate in this single SQLite transaction. Any failure or exception immediately rolls back all table writes.

---

## d) BackupRestoreEngine Audit and v3 -> v4 Changes

### Audit of Current Engine Validation for `custom_foods.db`
- During restore validation:
  1. Compares SQLite `PRAGMA user_version` against `manifest.schemaVersion`.
  2. Verifies `1 <= version <= liveSqlite.version`.
  3. If version == live version: checks `identityHash == live.identityHash` and `tableRowCounts.keys.containsAll(live.tableRowCounts.keys)`.
  4. If version < live version:
     - For `ENTRY_USER_DB`, checks `KNOWN_USER_DB_SCHEMA_HASHES[version]`.
     - For `ENTRY_CUSTOM_FOODS_DB`, it currently checks that `backupSqlite.identityHash.isNotBlank() && backupSqlite.identityHash == manifestDb.identityHash`.

### Changes Needed for v3 -> v4
1. Define `KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES` in `BackupRestoreEngine.Companion`:
   ```kotlin
   internal val KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES: Map<Int, String> = mapOf(
       1 to "cad008619a35fa3f48caf183aaecf7fc",
       2 to "1885d446bec44bb2476478166d2dc5c8",
       3 to "85949e1d60bbe1ac041275e5e67e2d37",
       4 to "<v4_identity_hash>"
   )
   ```
2. In `validateDatabaseAgainstLiveAndManifest`, when `entryName == BackupArchiveSpec.ENTRY_CUSTOM_FOODS_DB` and `backupSqlite.version < liveSqlite.version`, validate against `KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES[backupSqlite.version]`.
3. In `BackupRoundTripTest.kt:210`, replace hardcoded version 3 with dynamic schema fixture resolution:
   `val expectedCustomSchema = readLatestSchemaFixture("com.example.customfoods.data.CustomFoodDatabase")`.
4. Tables `recipes` and `recipe_ingredients` are automatically collected by `SqliteSchemaInspector.inspectCopy` during backup creation and recorded in `manifest.databases["custom_foods.db"].tableRowCounts`.

---

## e) Calculator Function Signatures

```kotlin
package com.example.recipes.domain

const val RECIPE_CATEGORY = "Recipe"
const val PORTION_LABEL_ONE_SERVING = "1 serving"
const val MACRO_KEY_ENERGY = "energy_kcal"
const val MACRO_KEY_PROTEIN = "protein_g"
const val MACRO_KEY_CARBS = "carbs_g"
const val MACRO_KEY_FAT = "fat_g"

data class RecipeIngredientCalculationInput(
    val foodId: String,
    val grams: Double,
    val nutrientsPer100g: Map<String, Double>
)

data class RecipeCalculationResult(
    val totalWeightG: Double,
    val servingGrams: Double,
    val nutrientsPer100g: Map<String, Double>,
    val perServingMacros: Map<String, Double>
) {
    val energyKcalPerServing: Double get() = perServingMacros[MACRO_KEY_ENERGY] ?: 0.0
    val proteinGPerServing: Double get() = perServingMacros[MACRO_KEY_PROTEIN] ?: 0.0
    val carbsGPerServing: Double get() = perServingMacros[MACRO_KEY_CARBS] ?: 0.0
    val fatGPerServing: Double get() = perServingMacros[MACRO_KEY_FAT] ?: 0.0
}

fun calculateRecipeNutrients(
    ingredients: List<RecipeIngredientCalculationInput>,
    servings: Int,
    cookedWeightG: Double? = null
): RecipeCalculationResult
```

---

## f) Test List and Script-Counted Name Lengths

### Test Classes (All <= 30 chars)
- `RecipeCalculatorTest` (20 chars)
- `RecipeRulesTest` (15 chars)
- `RecipeDaoTest` (13 chars)
- `CustomDbMig3To4Test` (19 chars)
- `RecipeRepositoryTest` (20 chars)
- `RecipeBackupTest` (16 chars)

### Test Methods (All <= 50 chars)
- **RecipeCalculatorTest**:
  - `twoIngredientsWithDifferentKeysAreSummed` (40 chars)
  - `cookedWeightOverridesSumOfGrams` (31 chars)
  - `servingsSplitPortionWeightEvenly` (32 chars)
  - `keyReportedByOnlyOneIngredientIsPreserved` (41 chars)
  - `nutrientsPer100gAreRoundedToFourDecimals` (40 chars)
  - `zeroTotalWeightReturnsZeroWithoutDividing` (41 chars)
  - `verySmallGramsCalculateAccurately` (33 chars)
  - `perServingMacrosMatchPer100gMultiplication` (42 chars)
  - `largeRecipeWithFortyIngredientsCalculates` (41 chars)
- **RecipeRulesTest**:
  - `validRecipeDraftPassesValidation` (32 chars)
  - `emptyNameIsRejected` (19 chars)
  - `blankNameWithWhitespaceIsRejected` (33 chars)
  - `emptyIngredientsListIsRejected` (30 chars)
  - `moreThanFortyIngredientsIsRejected` (34 chars)
  - `ingredientGramsBelowMinimumIsRejected` (37 chars)
  - `ingredientGramsAboveMaximumIsRejected` (37 chars)
  - `servingsBelowMinimumIsRejected` (30 chars)
  - `servingsAboveMaximumIsRejected` (30 chars)
  - `cookedWeightBelowMinimumIsRejected` (34 chars)
  - `cookedWeightAboveMaximumIsRejected` (34 chars)
  - `duplicateIngredientFoodIdIsRejected` (35 chars)
  - `selfReferencingIngredientIsRejected` (35 chars)
  - `boundaryGramsAcceptedAtLimits` (29 chars)
  - `boundaryServingsAcceptedAtLimits` (32 chars)
  - `boundaryCookedWeightAcceptedAtLimits` (36 chars)
- **RecipeDaoTest**:
  - `insertRecipeAndIngredientsAndQueryDirectly` (42 chars)
  - `cascadeDeleteCustomFoodRemovesRecipeRows` (40 chars)
  - `ingredientsAreLoadedInPositionOrder` (35 chars)
- **CustomDbMig3To4Test**:
  - `v3DataSurvivesAndNewTablesExistAndEmpty` (39 chars)
- **RecipeRepositoryTest**:
  - `saveRecipeProducesCustomFoodAndRecipeRows` (41 chars)
  - `updateRecipeKeepsIdAndReplacesNutrients` (39 chars)
  - `nutrientsMatchCalculatorForMixedSources` (39 chars)
  - `unavailableIngredientRejectsAndWritesNothing` (44 chars)
  - `injectedFailureRollsBackAllDatabaseWrites` (41 chars)
  - `deleteRecipeRemovesFoodAndRecipeCascades` (40 chars)
- **RecipeBackupTest**:
  - `realV3CustomDatabaseRestoresAndMigratesToV4` (43 chars)
  - `v4BackupIncludesNewTablesInManifestCounts` (41 chars)

### Conservative Longest Path Arithmetic
- Prefix: 34
- Subprefix: 12 (`robolectric-`)
- Longest Class: 20 (`RecipeCalculatorTest` / `RecipeRepositoryTest`)
- Separator: 1 (`_`)
- Longest Method: 44 (`unavailableIngredientRejectsAndWritesNothing`)
- Suffix: 19
- Separator: 1 (`/`)
- Subpath: 65
- **Total: 34 + 12 + 20 + 1 + 44 + 19 + 1 + 65 = 196 characters (<= 230)**

---

## g) Review of Decided Behaviour
- **Analysis**:
  All decided behaviours are sound. Storing recipes in `CustomFoodDatabase` ensures that custom food rows, nutrient rows, portion rows, recipe rows, and ingredient rows reside in the same database file and are written atomically in one Room transaction. Producing an ordinary custom food with `category = "Recipe"` enables Diary logging, Search, Day Report, and Nutrition Trends to work out of the box with zero changes.
