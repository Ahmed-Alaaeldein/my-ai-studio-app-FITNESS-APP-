# Phase 15B — Recent & Frequent Foods, Copy Meal, Copy Day (Implementation Plan with S1–S8)

**Baseline:** **fitapp-phase_15A** (`895` tests passing in Android Studio).  
**Standing Constraints:** Standing rules R1–R5, lessons L1–L5, checks A–H, 100% `strings.xml` compliance, zero schema changes (`user_data.db` v3, `custom_foods.db` v3), zero new permissions/dependencies, zero manifest changes, 0 existing test files edited.

---

## 1. Audited Baseline & Header Space (S8)

### Diary Screen Header Structure
- **Row 1 (`diary_title_header`, `DiaryScreen.kt:258-283`):**
  - Contains `diary_screen_title` (`Text("Diary", headlineMedium)`) and trailing `settings_button` (`IconButton` with gear icon).
  - Adding the new `diary_overflow_menu_button` (`IconButton` with 3-dot vertical icon) next to `settings_button`.
  - At `320.dp` width with `fontScale = 2.0`:
    - "Diary" title takes ~80–90dp.
    - Two 48.dp icon buttons take 96dp total.
    - Remaining width > 130dp ensures zero truncation, clipping, or overlap.
- **Row 2 (`date_navigation_header`, `DiaryScreen.kt:287-340`):**
  - Contains `previous_day_button`, centered date selector, and `next_day_button`. Remains untouched.
- **Meal Cards Header (`DiaryScreen.kt:556-575`):**
  - Contains `mealTitle` (`weight(1f, fill = false)`), `mealCalories` (`maxLines = 1`), and new 3-dot overflow `IconButton` (`minimumInteractiveComponentSize()`, >= 48.dp, `testTag = "meal_actions_${meal.name.lowercase()}"`).
  - Tested at 320dp, fontScale 2.0, light and dark, portrait and landscape rail.

---

## 2. Technical Architecture & Database Design (S1–S7)

### S1 & S2: Deterministic Recent & Frequent Queries
- **Recent Foods Query (`DiaryDao.kt`):**
  ```sql
  SELECT * FROM diary_entries
  WHERE date <= :maxEpochDay
  ORDER BY logged_at DESC, id DESC
  LIMIT 200
  ```
  - Ordered deterministically by `logged_at DESC, id DESC`.
  - Future dates (`date > today`) are strictly excluded.
  - De-duplicated in Kotlin on `Dispatchers.IO` keeping the first occurrence per `food_id`.
  - If two entries have the same `logged_at`, tie-breaker is `id DESC` (newest row wins).
- **Frequent Foods Query (`DiaryDao.kt`):**
  ```sql
  SELECT food_id, COUNT(*) AS log_count, MAX(logged_at) AS max_logged_at, MAX(id) AS max_id
  FROM diary_entries
  WHERE date BETWEEN :minEpochDay AND :maxEpochDay
  GROUP BY food_id
  ORDER BY log_count DESC, max_logged_at DESC, max_id DESC
  LIMIT 100
  ```
  - `minEpochDay = todayEpochDay - 60`, `maxEpochDay = todayEpochDay`.
  - Excludes future dates.
  - Injected `Clock` / today provider for deterministic testing.
- **S3: Source Filter & Window Over-fetching:**
  - Over-fetches 200 rows in SQL before Kotlin filtering.
  - Filters by active source filter (`CUSTOM` via `isCustomId`, USDA via `FoodEntity.source`), drops deleted custom foods, and takes up to 10 items.
- **S4: Last Serving for Frequent Foods:**
  - For each Frequent food, if its latest entry is in the 200 recent rows, use it.
  - Otherwise, query `diaryDao.getLatestEntryForFood(foodId, maxEpochDay)` (`WHERE food_id = :foodId AND date <= :maxEpochDay ORDER BY logged_at DESC, id DESC LIMIT 1`).
- **S5: Backward-Compatible Prefill Navigation Arguments:**
  - `Screen.FoodDetail.createRoute(foodId, meal = null, epochDay = null, amount = null, unit = null)` preserves existing 3-argument call signature.
  - `amount` formatted via `String.format(Locale.ROOT, "%.4f", amount).trimEnd('0').trimEnd('.')`.
  - `unit` encoded via `Uri.encode(unit)`.
  - In `FoodDetailViewModel`: if prefilled unit does not match any existing portion, fall back to `"100"` and `"g"`.
- **S6: Room Flow-Backed Reactive State:**
  - `observeRecentEntries` and `observeFrequentFoodCounts` return Room `Flow`.
  - Combined in `FoodsViewModel` on `Dispatchers.IO`.
  - Stable initial state prevents empty-screen flicker.
- **S7: Copy Result Messaging & Undo:**
  - If all entries skipped (deleted foods): shows only skip message, no 0-copy snackbar, no Undo.
  - If partial copy with skips: `"Copied 3 entries, 1 skipped: food no longer exists"`.
  - `SnackbarDuration.Long` with `"Undo"` action.

---

## 3. Production Files Touched & Created

### Modified Existing Files (8 files)
1. `app/src/main/java/com/example/diary/data/DiaryDao.kt`
2. `app/src/main/java/com/example/diary/data/DiaryRepository.kt`
3. `app/src/main/java/com/example/foods/ui/FoodsViewModel.kt`
4. `app/src/main/java/com/example/foods/ui/FoodsScreen.kt`
5. `app/src/main/java/com/example/foods/ui/FoodDetailViewModel.kt`
6. `app/src/main/java/com/example/ui/navigation/Screen.kt`
7. `app/src/main/java/com/example/diary/ui/DiaryViewModel.kt`
8. `app/src/main/java/com/example/diary/ui/DiaryScreen.kt`
9. `app/src/main/res/values/strings.xml`

### New Production Files (2 files)
1. `app/src/main/java/com/example/diary/domain/DiaryCopyModels.kt`
2. `app/src/main/java/com/example/diary/ui/DiaryCopyDialogs.kt`

### New Test Files (5 files — 0 Existing Tests Edited)
1. `app/src/test/java/com/example/diary/data/DiaryCopyAndRecentDaoTest.kt`
2. `app/src/test/java/com/example/foods/ui/FoodsRecentFrequentViewModelTest.kt`
3. `app/src/test/java/com/example/diary/ui/DiaryCopyViewModelTest.kt`
4. `app/src/test/java/com/example/diary/ui/DiaryCopyLayoutAndMenuTest.kt`
5. `app/src/test/java/com/example/foods/ui/FoodsRecentFrequentLayoutTest.kt`
