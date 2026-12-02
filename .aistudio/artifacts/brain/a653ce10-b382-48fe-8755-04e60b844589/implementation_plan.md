# Phase 18C (Part 2) — "Estimate" Label for Bundled Dishes and Editor Notice

Adds visual indicators for bundled estimate recipes across My Foods list, Food Detail screen, and the Recipe Editor, ensuring users clearly understand that bundled dishes have estimated nutritional values and that editing them converts them into user-owned recipes.

## 1. Scope & Architecture

### a) Data Layer Additions
- **`RecipeDao`**: Add `observeEstimateFoodIds(): Flow<List<String>>` querying `SELECT food_id FROM recipes WHERE is_estimate = 1`.
- **`RecipeRepository`**: Add `observeEstimateFoodIds(): Flow<Set<String>>` with a default implementation returning `flowOf(emptySet())`, overridden in `DefaultRecipeRepository`.
- **`LoadedRecipe`**: Add `source: String = "USER"` and `isEstimate: Boolean = false` with default arguments at the end of the constructor. `DefaultRecipeRepository.loadRecipe` populates these from `RecipeEntity`.

### b) UI & ViewModel Additions
- **`MyFoodsViewModel` & `MyFoodsScreen`**: Observe estimate food IDs from `RecipeRepository` (via optional/additive flow) and render a small "Estimate" badge (`recipe_label_estimate`) next to category text. Wrapped cleanly to prevent truncation at 360 dp width and font scale 2.0.
- **`FoodDetailViewModel` & `FoodDetailScreen`**: When `isCustomId` is true and food is an estimate recipe, expose `isEstimateRecipe` and display the explanatory note (`recipe_detail_estimate_note`) under the food title.
- **`RecipeEditorViewModel` & `RecipeEditorScreen`**: When loaded recipe has `source == "BUNDLED"`, expose `showBundledNotice = true` and display the persistent notice (`recipe_editor_bundled_notice`) above the form, in addition to existing history notices and confirmation dialogs.

## 2. Strings (`strings.xml`)
- `recipe_label_estimate`: "Estimate"
- `recipe_detail_estimate_note`: "Estimated values from typical ingredients and amounts. Edit the recipe to match yours."
- `recipe_editor_bundled_notice`: "This dish came with the app and its values are estimates. Saving your changes makes it your own recipe."

## 3. Test Plan
1. `RecipeEditorViewModelTest` (Pure JVM): `bundledRecipeSetsNoticeFlag`, `userRecipeOmitsBundledNotice`
2. `MyFoodsEstimateLabelTest` (Robolectric): `estimateLabelShownForEstimateIdsAtScale2`
3. `FoodDetailEstimateNoteTest` (Robolectric): `estimateNoteShownForEstimateRecipeOnly`
4. `RecipeEstimateRepoTest` (Robolectric): `observeEstimateFoodIdsEmitsAfterImportAndEdit`
