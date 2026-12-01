# Phase 18A — Saved Meals (Step 0 Plan)

## Title & Summary
Implementation plan for **Phase 18A: Saved Meals**, enabling users to save logged meals as named templates (1–60 chars, case-insensitively unique, max 50 items) and insert them into any meal on any day in one tap with Undo.

---

## 1. File List

### New Files
1. `app/src/main/java/com/example/savedmeals/data/SavedMealEntities.kt` — Entity definitions for `SavedMealEntity`, `SavedMealItemEntity`, and `SavedMealWithItems`.
2. `app/src/main/java/com/example/savedmeals/data/SavedMealDao.kt` — Room DAO with transactions, ordering, cascade deletes, and unique checks.
3. `app/src/main/java/com/example/savedmeals/data/SavedMealsRepository.kt` — Repository interface and DefaultSavedMealsRepository.
4. `app/src/main/java/com/example/savedmeals/domain/SavedMealRules.kt` — Pure validation rules (1–60 chars name trimming, 50-item cap).
5. `app/src/main/java/com/example/savedmeals/ui/SavedMealsViewModel.kt` — ViewModel managing saved meals list, batch macro calculations, rename, delete, and save actions.
6. `app/src/main/java/com/example/savedmeals/ui/SaveMealDialog.kt` — Composable dialog to save a meal with name validation.
7. `app/src/main/java/com/example/savedmeals/ui/SavedMealsBottomSheet.kt` — Composable bottom sheet displaying saved meals, empty state, and item actions.
8. `app/src/test/java/com/example/savedmeals/domain/SavedMealRulesTest.kt` — Pure JVM tests for validation rules.
9. `app/src/test/java/com/example/savedmeals/data/SavedMealsDaoTest.kt` — Robolectric DAO tests for Room operations.
10. `app/src/test/java/com/example/savedmeals/data/UserDbMig4To5Test.kt` — Migration test (v4 -> v5).
11. `app/src/test/java/com/example/savedmeals/ui/SavedMealsVmTest.kt` — ViewModel unit tests.
12. `app/src/test/java/com/example/savedmeals/ui/SavedMealsLayoutTest.kt` — Layout matrix tests at 320dp 2.0x.
13. `app/src/test/java/com/example/savedmeals/data/SavedMealsBackupTest.kt` — Backup and restore compatibility tests.

### Edited Files
1. `app/src/main/java/com/example/diary/data/UserDatabase.kt` — Bump to version 5, add entities, AutoMigration(4, 5), and `savedMealDao()`.
2. `app/src/main/java/com/example/diary/ui/DiaryViewModel.kt` — Add single public method:
   ```kotlin
   fun addSavedMealEntries(mealType: MealType, items: List<SavedMealItemEntity>)
   ```
3. `app/src/main/java/com/example/diary/ui/DiaryScreen.kt` — Add "Save as meal…" and "Add saved meal…" menu items, and compose dialog/sheet conditionally.
4. `app/src/main/java/com/example/di/AppContainer.kt` — Add `savedMealsRepository: SavedMealsRepository`.
5. `app/src/main/java/com/example/di/AppViewModelProvider.kt` — Register `SavedMealsViewModel` initializer.
6. `app/src/main/java/com/example/backup/data/BackupRestoreEngine.kt` — Update `KNOWN_USER_DB_SCHEMA_HASHES` with v5 hash.
7. `app/src/main/res/values/strings.xml` — Add user-facing strings for Phase 18A.
8. `app/src/test/java/com/example/backup/BackupRoundTripTest.kt` — Line 209: dynamically resolve highest schema version fixture.

---

## 2. Migration & Entity Definitions

### Entities
```kotlin
package com.example.savedmeals.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "saved_meals",
    indices = [
        Index(value = ["name"], unique = true, name = "index_saved_meals_name")
    ]
)
data class SavedMealEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "last_used_at")
    val lastUsedAt: Long? = null
)

@Entity(
    tableName = "saved_meal_items",
    foreignKeys = [
        ForeignKey(
            entity = SavedMealEntity::class,
            parentColumns = ["id"],
            childColumns = ["meal_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["meal_id"], name = "index_saved_meal_items_meal_id")
    ]
)
data class SavedMealItemEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "meal_id")
    val mealId: Long,

    @ColumnInfo(name = "position")
    val position: Int,

    @ColumnInfo(name = "food_id")
    val foodId: String,

    @ColumnInfo(name = "food_name")
    val foodName: String,

    @ColumnInfo(name = "serving_amount")
    val servingAmount: Double,

    @ColumnInfo(name = "serving_label")
    val servingLabel: String,

    @ColumnInfo(name = "grams")
    val grams: Double
)

data class SavedMealWithItems(
    @Embedded val meal: SavedMealEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "meal_id"
    )
    val items: List<SavedMealItemEntity>
)
```

### Database Migration
In `UserDatabase.kt`:
```kotlin
@Database(
    entities = [
        DiaryEntryEntity::class,
        WorkoutSessionEntity::class,
        WorkoutExerciseEntity::class,
        WorkoutSetEntity::class,
        RoutineEntity::class,
        RoutineExerciseEntity::class,
        WeightEntryEntity::class,
        SavedMealEntity::class,
        SavedMealItemEntity::class
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5)
    ],
    exportSchema = true
)
```

---

## 3. Kcal Batching & Sheet Loading State

### Batch Computation
1. Observe all saved meals with items from `SavedMealsRepository`.
2. Collect distinct `foodId`s across all items of all saved meals:
   ```kotlin
   val allFoodIds = savedMeals.flatMap { it.items }.map { it.foodId }.distinct()
   ```
3. Fetch macro data in a single batch call via `foodsRepository.getMacrosForFoodIds(allFoodIds)`.
4. Compute total kcal for each saved meal using:
   ```kotlin
   val mealCalories = meal.items.sumOf { item ->
       val macros = macroMap[item.foodId]
       if (macros != null) (macros.energyKcal * item.grams / 100.0) else 0.0
   }
   ```
5. Zero individual per-item queries.

### Sheet Loading State
- `SavedMealsUiState`:
  - `isLoading: Boolean = true` while initial meals and macro batches are loading.
  - `meals: List<SavedMealUiModel> = emptyList()` once ready.
- Loading indicator displayed when `isLoading == true`.
- Empty state displayed when `!isLoading && meals.isEmpty()`.
- Populated `LazyColumn` with `items(meals, key = { it.id })` when items exist.

---

## 4. Reusing 15B Copy/Undo Without Constructor Change

`DiaryViewModel` retains its exact constructor. We add a single additive public method:
```kotlin
fun addSavedMealEntries(mealType: MealType, items: List<SavedMealItemEntity>) {
    viewModelScope.launch {
        val mappedEntries = items.map { item ->
            DiaryEntryEntity(
                id = 0,
                date = _selectedEpochDay.value,
                meal = mealType.name,
                foodId = item.foodId,
                foodName = item.foodName,
                grams = item.grams,
                servingLabel = item.servingLabel,
                servingAmount = item.servingAmount,
                loggedAt = 0L
            )
        }
        executeCopy(
            sourceEntries = mappedEntries,
            destEpochDay = _selectedEpochDay.value,
            overrideMeal = mealType.name
        )
    }
}
```
`executeCopy` handles resolving foods, skipping deleted custom foods, timestamp generation via injected `Clock`, transaction insertion via `diaryRepository.copyEntries`, setting `_activeUndoSession`, and sending `DiaryUiEvent.ShowCopyResult`. When Undo is clicked, existing `undoCopy()` deletes the created IDs.

---

## 5. Test List & Script-Counted Name Lengths

- **SavedMealRulesTest** (pure JVM, 18 chars)
  - `trimLeadingAndTrailingWhitespaceFromName` (40 chars)
  - `rejectBlankOrEmptyMealName` (26 chars)
  - `rejectNameExceedingSixtyCharacters` (34 chars)
  - `acceptNameBetweenOneAndSixtyCharacters` (38 chars)
  - `caseInsensitiveDuplicateNameComparison` (38 chars)
  - `rejectSavingWhenItemsExceedFifty` (32 chars)
  - `acceptSavingWhenItemsUpToFifty` (30 chars)
  - `preserveItemOrderPositionsSequentially` (38 chars)

- **SavedMealsDaoTest** (Robolectric, 17 chars)
  - `insertMealWithItemsAndQueryFlow` (31 chars)
  - `cascadeDeleteRemovesItemsWhenMealDeleted` (40 chars)
  - `caseInsensitiveUniqueConstraintFailsOnDuplicate` (47 chars)
  - `orderingPlacesRecentlyUsedFirstThenByName` (41 chars)
  - `renameUpdatesMealNameSuccessfully` (33 chars)
  - `renameConflictWithExistingNameFails` (35 chars)

- **UserDbMig4To5Test** (Robolectric, 17 chars)
  - `v4DataSurvivesAndNewTablesExistAndEmpty` (39 chars)

- **SavedMealsVmTest** (Robolectric, 16 chars)
  - `saveMealValidatesAndInsertsThroughRepo` (38 chars)
  - `saveMealFailsWhenItemCountExceedsFifty` (38 chars)
  - `renameMealUpdatesNameSuccessfully` (33 chars)
  - `deleteMealRemovesMealAndCascadesItems` (37 chars)
  - `addSavedMealInsertsEntriesInTransaction` (39 chars)
  - `addSavedMealSkipsMissingFoodsAndReportsCount` (44 chars)
  - `undoAddSavedMealDeletesCreatedIds` (33 chars)
  - `cancellationDuringAddDoesNotProduceErrorState` (45 chars)

- **SavedMealsLayoutTest** (Robolectric/Compose, 20 chars)
  - `mealOverflowMenuContainsTwoNewActions` (37 chars)
  - `saveAsMealDisabledWhenMealHasNoEntries` (38 chars)
  - `saveAsMealEnabledWhenMealHasEntries` (35 chars)
  - `savedMealsSheetDisplaysItemsAt320dpFont2x` (41 chars)
  - `savedMealsSheetShowsEmptyStateWhenNoMeals` (41 chars)
  - `renameDialogValidatesInputAt320dpFont2x` (39 chars)
  - `deleteConfirmationDialogAt320dpFont2x` (37 chars)

- **SavedMealsBackupTest** (Robolectric, 20 chars)
  - `realV4DatabaseRestoresAndMigratesToV5` (37 chars)
  - `v5BackupIncludesBothNewTablesInManifest` (39 chars)

**Longest Path Computation:**
- 34 (temp prefix) + 12 (`robolectric-`) + 20 (longest class name) + 1 (`_`) + 47 (longest method name) + 1 (`_`) + 20 (timestamp) + 1 (`/`) + 22 (subpath) = **158 characters** (well below the 230 character limit).

---

## 6. Review of Decided Behaviour
- **Analysis**: None of the decided behaviours are flawed; they fit the existing 15B copy architecture and database conventions cleanly.
- **Note on Sorting**: For sorting by `last_used_at DESC then name`, SQLite queries should use `ORDER BY (last_used_at IS NULL), last_used_at DESC, name COLLATE NOCASE ASC` so un-used meals appear gracefully after used meals rather than sorted at the top.
