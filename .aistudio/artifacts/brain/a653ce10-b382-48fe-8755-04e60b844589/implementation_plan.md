# Phase 18B (Part 2) — Recipe Editor UI & Repository Finalization

Adds the end-to-end Recipe Editor experience so users can compose multi-ingredient recipes, inspect live per-serving and per-100g nutrition previews, edit existing recipes safely with past-entry warnings, and launch recipe creation and editing from **My foods** and **Food detail**—backed by targeted repository hardening fixes.

## Confirmed Decisions & Conditions

1. **Navigation Chrome Visibility**: Hide the bottom navigation bar and navigation rail on `recipe_editor` (`hideBottomBar` / `hideNavChrome`).
2. **My Foods & Food Detail Routing**: Tapping a recipe card in **My foods** opens **Food detail**; tapping the card's **Edit** icon or **Food detail**'s **Edit food** button routes IDs present in `observeRecipeFoodIds()` to `recipe_editor`.
3. **My Foods Action Row**: Place **Create food** and **Create recipe** in a wrapped action row above the search bar so labels never truncate at `360 dp` and `fontScale = 2.0`. Recipe rows keep their existing layout and category text untouched.
4. **Ingredient Search**: No debounce (`0 ms`), same minimum query length as Foods search, backed by `flatMapLatest` so stale results never overwrite newer queries.
5. **Transaction Rollback Placement (Q1)**: Wrap the entire `database.withTransaction` call outside in `RecipeRepository.saveRecipe` so unexpected exceptions propagate through Room's rollback and map to `SaveRecipeResult.SaveFailed` (`CancellationException` always rethrown). Update the two negative-path tests in `RecipeRepositoryTest` to expect `SaveFailed` while keeping all full-rollback table assertions.
6. **History Warning Without Diary Dependency (Q2)**: `RecipeEditorViewModel` takes no diary or saved-meals repository. Edit mode always shows the persistent notice (`"Changing this recipe also changes past diary entries and saved meals that use it."`) and always prompts for confirmation on Save. New recipes show neither.
7. **Shared Decimal Parser (Q3)**: Pure move of `parseFlexibleDouble` (byte-identical body) to a shared top-level function with `CustomFoodFormUiState` delegating to it; used by both ingredient grams and cooked-weight fields, while servings accept digits only.
8. **Picker Back & Focus Behavior (Q5)**: Ingredient picker opens in a full-screen dialog whose Back closes only the picker (editor `BackHandler` disabled while picker is open). Newly added ingredient grams fields are auto-focused and text-selected, and stay reachable above the IME via `imePadding()` in landscape.

---

## 1. Overview & Core Concept

- **What It Does**: Users create or edit multi-ingredient recipes (1–40 ingredients across USDA, custom foods, and nested recipes), enter decimal grams (`12.5` or `12,5`), set servings (`1–100`) and optional cooked weight, inspect live per-serving and per-100 g nutrition previews, and save atomically.
- **Key Value**: Live in-memory nutrition recalculation per keystroke paired with atomic multi-table persistence and clear, actionable error handling.

---

## 2. User Experience & Visual Design

- **Key User Flows**: Create from **My foods** → add ingredients via full-screen searchable picker dialog → adjust auto-focused grams & servings/cooked weight → inspect inline preview → save and see snackbar confirmation. Edit via **My foods** Edit icon or **Food detail** Edit button → see persistent history notice, any missing-ingredient warning, and confirmation dialog on save.
- **Responsive & Accessible Design**: Uses Material 3 tokens (`MaterialTheme.colorScheme`), `ScreenMaxWidth`, `imePadding()`, `bringIntoViewRequester`, non-sticky inline preview card, scrollable `Dialog` confirmations (`widthIn(max = 480.dp)`), and disabled controls while `isSaving`.

---

## 3. Technical Architecture & Verification Strategy

```
┌───────────────────────────┐       ┌──────────────────────────┐
│       MyFoodsScreen       │       │     FoodDetailScreen     │
│  [Create food][+ Recipe]  │       │       [Edit food]        │
│   (row UI unchanged)      │       │ (observes ids if custom) │
└─────────────┬─────────────┘       └────────────┬─────────────┘
              │ foodId in observeRecipeFoodIds() │
              └──────────────┬───────────────────┘
                             ▼
┌──────────────────────────────────────────────────────────────┐
│               Navigation Host (recipe_editor)                │
│           hideNavChrome = true · optional foodId             │
└────────────────────────────┬─────────────────────────────────┘
                             ▼
┌──────────────────────────────────────────────────────────────┐
│                    RecipeEditorViewModel                     │
│  • State survives rotation; unsaved drafts lost on process   │
│    death (no SavedStateHandle draft serialization)           │
│  • Cached ingredient nutrients + calculateRecipeNutrients    │
│  • Picker search (flatMapLatest, 0 ms) + RecipePickerLogic   │
│  • Exhaustive SaveRecipeResult -> distinct message keys      │
└──────────────┬───────────────────────────────┬───────────────┘
               ▼                               ▼
┌──────────────────────────────┐ ┌─────────────────────────────┐
│       RecipeRepository       │ │       FoodsRepository       │
│  • observeRecipeFoodIds()    │ │  • searchFoods              │
│  • loadRecipe / saveRecipe   │ │  • getNutrientsForFoodIds   │
│  • deleteRecipe(): Boolean   │ └─────────────────────────────┘
│  • SaveFailed outside tx     │
└──────────────┬───────────────┘
               ▼
┌──────────────────────────────┐
│  CustomFoodDatabase (Room)   │
│  recipes + recipe_ingredients│
└──────────────────────────────┘
```

- **Pure-JVM Tests**: `RecipeEditorViewModelTest` (covers clean init, caching, zero-repo-call preview recomputation, partial-energy/cooked-weight notices, blocking rules, exhaustive `SaveRecipeResult` mapping, unavailable ingredients, double-submit guard, dirty/clean back, edit load & missing recipe, edit confirmation), `RecipePickerLogicTest` (self/already-added exclusion, 40-ingredient cap), and `ResourceWhitespaceTest`.
- **Robolectric Tests (compile & verify in Android Studio)**: `RecipeRepositoryTest` (updated rollback assertions), `RecipeRepoFixesTest` (delete plain custom food `false`, `SaveFailed` rollback, `observeRecipeFoodIds`), `RecipeEditorScreenTest` (create/save portrait & landscape, picker Back isolation, dirty/edit confirm dialogs, auto-focus + selection + IME reachability, `fontScale = 2.0`, `isSaving` disabled controls), and `MyFoodsRecipeRoutingTest` (routing for recipes vs plain custom foods, no `observeRecipeFoodIds` subscription on USDA `FoodDetail`).
