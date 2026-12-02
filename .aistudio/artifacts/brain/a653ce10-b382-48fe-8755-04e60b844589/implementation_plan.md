# Phase 18C (Part 1) — Bundled Recipes Loader (Data Layer)

Adds an automated bundled recipes loader that ingests packed dish assets (`packId="egypt"`, `dataVersion=1`) on app startup once USDA food import completes, persisting them atomically as estimate recipes (`source = "BUNDLED"`, `is_estimate = 1`) with deterministic stable IDs (`custom_bundled_<key>`).

## User Review & Critical Decisions

> [!IMPORTANT]
> The plan below follows all specifications. Since the user prompt sets all design parameters and no questions are pending, execution begins upon saying `"go"` (or directly in the implementation phase).

---

## 1. Overview & Core Concept

- **What It Does**: Reads packed recipe assets (`assets/recipes/egypt/manifest.json` and `recipes.jsonl`), runs an idempotent import decision engine against the `bundled_recipe_log` and `recipes` tables, and creates/updates bundled recipes without overwriting user-edited (`source = "USER"`) or user-deleted dishes.
- **Key Value**: Delivers curated starter recipes to users out-of-the-box while preserving user autonomy (edits turn dishes into user recipes; deletions are permanent).

---

## 2. Technical Architecture & Step 0 Details

### a) Exact New and Edited File List
- **New Files**:
  - `app/src/main/java/com/example/recipes/bundled/data/BundledRecipeLogEntity.kt` (Room entity for `bundled_recipe_log`)
  - `app/src/main/java/com/example/recipes/bundled/data/BundledRecipeDao.kt` (DAO for tombstone/log queries)
  - `app/src/main/java/com/example/recipes/bundled/domain/BundledPackParser.kt` (Pure asset manifest & JSONL parser)
  - `app/src/main/java/com/example/recipes/bundled/domain/BundledImportPlan.kt` (Pure decision function & action enum)
  - `app/src/main/java/com/example/recipes/bundled/data/BundledRecipeImporter.kt` (Mutex-guarded background importer)
  - `app/schemas/com.example.customfoods.data.CustomFoodDatabase/5.json` (Exported schema JSON v5)
  - `app/src/test/java/com/example/recipes/bundled/BundledPackParserTest.kt` (Pure-JVM parser tests)
  - `app/src/test/java/com/example/recipes/bundled/BundledImportPlanTest.kt` (Pure-JVM decision logic tests)
  - `app/src/test/java/com/example/recipes/bundled/BundledImporterTest.kt` (Robolectric importer tests)
  - `app/src/test/java/com/example/recipes/data/CustomDbMig4To5Test.kt` (Migration test helper test v4→v5)
  - `app/src/test/java/com/example/recipes/data/BundledBackupTest.kt` (Backup round-trip test for v5 schema and log retention)
  - `app/src/main/assets/recipes/egypt/manifest.json` (Stub manifest)
  - `app/src/main/assets/recipes/egypt/recipes.jsonl` (Stub recipes jsonl using `usda_oats` and `usda_water`)
- **Edited Files**:
  - `app/src/main/java/com/example/customfoods/data/CustomFoodDatabase.kt` (Increment version to 5, add `BundledRecipeLogEntity`, add AutoMigration `4->5`, add `bundledRecipeDao()`)
  - `app/src/main/java/com/example/backup/data/BackupRestoreEngine.kt` (Add v5 schema hash to `KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES`)
  - `app/src/main/java/com/example/recipes/data/RecipeRepository.kt` (Extract shared helper method for rule validation, calculation, and custom food draft creation without altering public interface)
  - `app/src/main/java/com/example/di/AppContainer.kt` & `DefaultAppContainer` (Add `bundledRecipeImporter` property)
  - `app/src/main/java/com/example/WorkoutFitnessApplication.kt` (Trigger `bundledRecipeImporter.importAllPacks()` upon `foodsRepository.initializeDatabase()` success)
  - `app/src/test/java/com/example/recipes/data/CustomDbHashesTest.kt` (Verifies v5 hash)

### b) Entity, DAO & AutoMigration Diff
- **`BundledRecipeLogEntity`**:
  ```kotlin
  @Entity(tableName = "bundled_recipe_log")
  data class BundledRecipeLogEntity(
      @PrimaryKey @ColumnInfo(name = "recipe_key") val recipeKey: String,
      @ColumnInfo(name = "pack_id") val packId: String,
      @ColumnInfo(name = "food_id") val foodId: String,
      @ColumnInfo(name = "imported_version") val importedVersion: Int,
      @ColumnInfo(name = "imported_at") val importedAt: Long
  )
  ```
- **`BundledRecipeDao`**:
  ```kotlin
  @Dao
  interface BundledRecipeDao {
      @Query("SELECT * FROM bundled_recipe_log WHERE recipe_key = :key LIMIT 1")
      suspend fun getLogByKey(key: String): BundledRecipeLogEntity?

      @Insert(onConflict = OnConflictStrategy.REPLACE)
      suspend fun upsertLog(log: BundledRecipeLogEntity)
  }
  ```
- **AutoMigration**: `AutoMigration(from = 4, to = 5)` in `CustomFoodDatabase`.

### c) Pure Decision Function & Action Enum
- **Action Enum**:
  ```kotlin
  enum class BundledImportAction {
      CREATE, UPDATE, SKIP_UP_TO_DATE, SKIP_USER_OWNED, SKIP_DELETED, SKIP_COLLISION
  }
  ```
- **Pure Function Signature**:
  ```kotlin
  fun decideBundledImportAction(
      recipe: BundledRecipeInput,
      manifestVersion: Int,
      logRow: BundledRecipeLogEntity?,
      existingRecipe: RecipeEntity?,
      existingCustomFood: CustomFoodEntity?,
      stableId: String
  ): BundledImportAction
  ```

### d) Helper Extraction & ID Verification
- **Shared Helper**: Extract validation, nutrient calculation, and `CustomFoodDraft` building from `DefaultRecipeRepository.saveRecipe` into a private/internal helper `prepareRecipeSavePayload(...)` called by both `saveRecipe` and `BundledRecipeImporter`. `RecipeRepository` public interface remains untouched.
- **`saveCustomFoodWithResult` Verification**: Confirmed that calling `customFoodsRepository.saveCustomFoodWithResult(draft, existingId = stableId)` when `stableId` (`custom_bundled_<key>`) does not exist inserts a new custom food with exactly that `stableId`.

### e) Startup Trigger & Ordering
- **Trigger**: In `WorkoutFitnessApplication.onCreate`, inside the background coroutine scope after `container.foodsRepository.initializeDatabase()` completes successfully, call `container.bundledRecipeImporter.importAllPacks()`.
- **Concurrency & Robustness**: Guarded with a `Mutex` in `BundledRecipeImporter` so multiple calls never overlap. Uses `Dispatchers.IO`, catches errors per dish so one failure does not abort others, and rethrows `CancellationException`.

### f) Test List & Name Lengths
1. `BundledPackParserTest` (Pure JVM, 21 chars):
   - `validManifestAndJsonlParsedCorrectly` (34)
   - `malformedJsonLineSkippedAndCounted` (35)
   - `invalidKeyFormatSkipped` (25)
   - `missingFieldsOrOptionalCookedWeight` (35)
2. `BundledImportPlanTest` (Pure JVM, 21 chars):
   - `decisionCreateWhenNoLogAndNoFood` (31)
   - `decisionUpdateWhenVersionOlder` (29)
   - `decisionSkipUpToDateWhenVersionEqual` (33)
   - `decisionSkipUserOwnedWhenSourceUser` (33)
   - `decisionSkipDeletedWhenLogExistsButNoRecipe` (41)
   - `decisionSkipCollisionWhenFoodExistsWithoutLog` (44)
3. `BundledImporterTest` (Robolectric, 19 chars):
   - `importerCreatesDishAndLogAtomically` (35)
   - `importerIsIdempotentOnSecondRun` (31)
   - `importerUpdatesVersionButPreservesCreatedTimestamp` (49)
   - `importerSkipsUserEditedDish` (29)
   - `importerNeverResurrectsDeletedDish` (34)
   - `importerRollsBackSingleDishFailureAndContinues` (44)
4. `CustomDbMig4To5Test` (Robolectric, 19 chars):
   - `migratesVersion4To5AndInitializesTombstoneTable` (45)
5. `BundledBackupTest` (Robolectric, 19 chars):
   - `v4BackupRestoresIntoV5AppAndRetainsLog` (38)

*Longest test path*: `com.example.recipes.bundled.BundledImporterTest.importerRollsBackSingleDishFailureAndContinues` (104 chars, well within 230 limit).
