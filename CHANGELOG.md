# Changelog
Newest phase first. Seeded from phase reviews; earlier phases (before 12H) are not listed.

## Phase 20A — Rest timer
Added
- In-app rest timer on Workout with auto-start when logging sets, manual header timer button, bottom bar (`m:ss`, `-15`, `+15`, `Skip`), and `Rest over` / `Dismiss` state
- Rest timer settings card (`Auto-start after set`, `Default duration` `-15`/`+15` stepper from 15 to 600 s defaulting to 90 s, `Vibrate when finished`)
- One-shot vibration alert when a running timer finishes while the app is resumed (gated via `VIBRATE` permission)
Fixed
- Vibration now also fires when another tab or screen is open
- Add-set failures are logged
Technical
- Added `TimeSource`, `RestTimerState`, `RestTimerController`, `RestTimerVibrator`, `RestTimerBar`, `RestTimerAlertHost`, and `ic_timer`
- Updated `AppSettings`, `BackupPreferenceRegistry`, `SettingsViewModel`, `SettingsScreen`, `WorkoutViewModel`, `WorkoutScreen`, `MainScreen`, `AppContainer`, `AppViewModelProvider`, `strings.xml`, and `AndroidManifest.xml`
- Added settings keys: `rest_timer_auto_start`, `rest_timer_default_seconds`, `rest_timer_vibrate`
- Added normal `android.permission.VIBRATE` permission
- Timer state is in-memory only, lost on process death
- Tests needing Android Studio run: `RestTimerBarLayoutTest`, `RestTimerSettingsUiTest`, `MergedManifestPermissionTest`, `BackupZipCodecAndValidationTest`

## Phase 18D — Test repair
Fixed
- Stale schema-version assertions replaced with dynamic exported-schema lookup
- Recipe editor now scrolls newly added off-screen ingredients into view before focusing their grams field
- `SavedMealsLayoutTest` and `MyFoodsEstimateLabelTest` assertions repaired
Technical
- Unit-test JVM configured with 2 GB heap and `forkEvery = 200`

## Phase 18C — Bundled recipes (labels)
Added
- An "Estimate" label on ready-made dishes in My foods
- An explanation under the title on Food detail
- A notice in the recipe editor when you edit a ready-made dish
Technical
- `observeEstimateFoodIds`, `LoadedRecipe` `source` and `isEstimate`

## Phase 18C — Bundled recipes (loader)
Added
- The app can import a bundled pack of ready-made dishes, marked as estimates, on startup (no dishes included yet)
Changed
- Editing a bundled dish makes it your own recipe
Fixed
- The recipe editor no longer crashes if loading a recipe fails
- A recipe save that fails before writing now shows the save-failed message
Technical
- `bundled_recipe_log` table, `CustomFoodDatabase` v4 to v5, and backup accepts v4 and v5

## Phase 18B — Recipes (editor)
Added
- Create recipe from My foods
- Ingredient picker with search
- Live nutrition preview (servings, cooked weight)
- Edit an existing recipe with a warning that past diary entries change
Changed
- Edit on a recipe opens the recipe editor (My foods and Food detail)
Fixed
- Deleting a recipe never deletes a normal custom food
- A failed recipe save now shows a clear message and leaves nothing half-saved
Technical
- Added `observeRecipeFoodIds` and `SaveFailed` result

## Phase 18B — Recipes (data layer)
Added
- `recipes` and `recipe_ingredients` tables in `CustomFoodDatabase`
- Recipe calculator and recipe validation rules
- Recipe repository for atomic create, load, update, and delete operations
Changed
- `CustomFoodDatabase` migrated from schema v3 to v4
- Backup restore engine accepts and validates historical v3 `custom_foods.db` archives
Fixed
- Exercise video display keys `BoxWithConstraints` by `assetPath` so `TextureView` recreates cleanly across video changes
Technical
- Exported `CustomFoodDatabase` schema v4 JSON and added `KNOWN_CUSTOM_FOOD_DB_SCHEMA_HASHES` (v1–v4)

## Phase 19A — Exercise media formats
Added
- Exercise demos can now be GIF, animated WebP or MP4 (silent looping video), mixed in the same set
- MP4 exercises show a first-frame thumbnail in the exercise list
Technical
- No schema change; MP4 assets are stored uncompressed; docs/EXERCISE_MEDIA.md explains how to add media

## Phase 18A — Saved meals
Added
- Save any logged meal as a named saved meal from the meal menu
- Add a saved meal to any meal on any day in one tap, with Undo
- Rename and delete saved meals; each shows its item count and calories
Technical
- UserDatabase schema 4 to 5 (saved_meals, saved_meal_items); backup and restore cover v4 and v5

## Phase 17A — Text cleanup
Changed
- All remaining on-screen texts moved into translatable resources (no visible change)
Fixed
- Percent sign and spacing in macro labels, step numbers and diagnostics text
Technical
- Diagnostics texts marked non-translatable; neutral dash placeholder keys added

## Phase 16B — Nutrition trends
Added
- Nutrition trends screen with 7-day and 30-day averages (today not counted)
- Daily calorie bar chart with a target line when a target exists
- Average protein, carbs and fat with a macro split bar
- Average fiber, with how many days had fiber data
- Entry row on the Progress tab
Technical
- No schema change; 50 new tests

## Phase 16A — Body weight log and trend
Added
- Body weight log: one entry per day, edit, delete with undo
- 7-day moving-average trend chart with 30d, 90d, and All views
- Card on the Progress tab with 7-day change indicator
- Optional update of profile body weight and calorie target
Technical
- Room schema 3 to 4 migration adding weight_entries table
- 51 new tests covering upsert, smoothing, migration, and export

## Phase 15B — Recent and frequent foods
Added
- Recent and frequent food suggestions when logging meals
- Copy meal and copy whole day features
Technical
- Room queries for recent and frequent foods; 0 schema change

## Phase 15A — Backup and restore
Added
- Full zip backup and restore of app data
- Validation and integrity checks for imported backups
Technical
- Zip archive codec, manifest hash validation, and schema migration checks

## Phase 14E — Tab-switch diagnostics
Added
- Developer tab-switch performance diagnostics screen
Technical
- Frame time and jank tracking during navigation

## Phase 14B — Muscle tap feedback
Added
- Emissive glow and visual feedback for tapped muscle regions on Progress body map
Technical
- Tuning constant for selected volume band emissive boost

## Phase 14A — Health Connect
Added
- Health Connect read-only status and integration toggle
Technical
- Health Connect permission checks and availability detection

## Phase 13A — Data export
Added
- CSV export for diary food logs and workout history
Technical
- Pure CSV formatters with localized number and date formats

## Phase 12H — Diagnostics and stability
Added
- Diagnostics dashboard and stability improvements
Technical
- Internal performance metrics and stability monitoring
