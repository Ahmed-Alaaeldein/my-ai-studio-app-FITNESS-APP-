# Phase 12G — Landscape Support Implementation Plan (Split: 12G-A & 12G-B Preview)

Make every screen, modal sheet, dialog, dropdown, and snackbar usable in phone landscape (~`800x360 dp` to `915x412 dp`) at `fontScale 1.0–2.0` in Light and Dark modes, while keeping all portrait (`320 dp`) layouts, insets, test tags, and behavior byte-for-byte identical.

> [!IMPORTANT]
> **Two-Delivery Split (`12G-A` vs `12G-B`)**:
> - **Phase `12G-A` (this approval scope)**: `MainScreen` shell + `NavigationRail` + landscape-only inset fix, `FoodsScreen` landscape (pinned search + single `LazyColumn`), `QuickAddSheet` width/cutout safety, and scroll/dialog/dropdown/clamp fixes across Diary, Day Report, Food Detail, My Foods, Custom Food, Barcode Scanner, Online Food Preview, Workouts, Workout Log, Routines, Routine Editor, Targets, Settings, and Initial Setup.
> - **Phase `12G-B` (deferred — do not start until `12G-A` ZIP + report are approved)**: Two-pane side-by-side landscape layouts for **Exercise Detail** and **Muscle 3D Lab**, reviewed under a separate Step 0.

---

## User Review & Confirmed Conditions (`A1–A9`)

- **A1 (Portrait Identical + Double-Inset Evidence)**:
  - **Evidence of double top inset in portrait**: Today `MainScreen` wraps `NavHost` inside `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` with `Modifier.padding(innerPadding)` but **does not call** `consumeWindowInsets(innerPadding)`. Consequently, all nested `Scaffold` / `TopAppBar` destinations (`ExerciseDetailScreen`, `Muscle3dLabScreen`, `RoutinesScreen`, `RoutineEditorScreen`, `TargetsScreen`, `CustomFoodScreen`, `MyFoodsScreen`, `BarcodeScannerScreen`, `OnlineFoodPreviewScreen`, `LicensesScreen`) re-read unconsumed top `statusBars`/`displayCutout` insets and apply top inset padding twice in portrait as well.
  - **12G-A Rule**: Per `A1`, portrait is **NOT** modified (`NavHost` keeps `Modifier.padding(innerPadding)` untouched). `.consumeWindowInsets(innerPadding)` is applied **ONLY** in the landscape-compact branch.
- **A2 (Rail Condition & Multi-Window Behavior)**:
  - Switch to the start-side `NavigationRail` **only when** `maxHeight < 480.dp && maxWidth >= 480.dp` (`isLandscapeCompact`).
  - **Multi-window / split-screen behavior**:
    - Landscape phone or wide short split (`height < 480.dp`, `width >= 480.dp`) -> `MainNavigationRail` + landscape layout rules apply.
    - Short narrow split (`height < 480.dp`, `width < 480.dp`) -> keeps `MainBottomBar` so horizontal screen width is not eaten by an 80 dp rail.
    - Tall split or portrait (`height >= 480.dp`) -> keeps `MainBottomBar` unchanged.
- **A3 (Actual-Fit Icon-Only vs Labeled Rail)**:
  - Decide labeled vs icon-only by **measuring actual fit** (via `SubcomposeLayout` in `MainNavigationRail`): measure the vertical height of `[Quick Add FAB + 4 NavigationRailItems with labels]` under current `LocalDensity` (`fontScale`) and available rail height inside vertical `safeDrawing` insets, **and** verify label widths do not ellipsize inside the rail width (`maxIntrinsicWidth` <= rail item text width). If it fits without clipping (`measuredHeight <= constraints.maxHeight` and labels do not truncate), show icon + label; otherwise switch the four tabs cleanly to **icon-only** (keep Quick Add FAB). `400.dp` / `fontScale 1.3f` act only as expected boundary outcomes, never a hard override over actual measurement. Never scroll the rail; never clip any destination.
- **A4 (Single `NavHost` Call Site + Configuration Survival)**:
  - Keep **one single `NavHost` call site** shared by both the rail layout and bottom-bar layout (single outer `Row` with conditional `MainNavigationRail` + single `Scaffold` hosting conditional `MainBottomBar` and the single `NavHost`), so resizing a multi-window pane across `480.dp` never tears down or resets the navigation destination.
  - Activity still recreates on orientation change (`AndroidManifest.xml` unchanged); `NavController` back stack, `rememberSaveable` states (`activeDiaryEpochDay`, `activeWorkoutEpochDay`, `showQuickAddSheet`, expanded UI toggles), and ViewModels survive configuration changes as today.
- **A5 (Keep Standard `TopAppBar` Everywhere in `12G-A`)**:
  - Do NOT shrink `TopAppBar` to `48.dp` in `12G-A`; keep existing M3 `TopAppBar` everywhere and fix only the double insets in landscape-compact.
  - **Tightness Audit**: Under `360.dp` height with standard `TopAppBar` (~64 dp) + single inset fix (~24 dp status), ~272 dp remains:
    - `MyFoodsScreen`, `CustomFoodScreen`, `TargetsScreen`, `LicensesScreen`, `RoutineEditorScreen` -> scrollable body works comfortably.
    - `OnlineFoodPreviewScreen` (~64 dp `TopAppBar` + ~72 dp horizontal bottom bar -> ~136 dp–160 dp scroll slot at 360 dp) and `BarcodeScannerScreen` (~64 dp `TopAppBar` + ~76 dp horizontal manual bar -> ~140–170 dp camera slot) remain usable in tests; flagged in report if user later wants compact bars.
    - `ExerciseDetailScreen` and `Muscle3dLabScreen` -> deliberately deferred to `12G-B`.
- **A6 (`FoodsScreen` `F1–F5`)**:
  - Landscape-compact (`maxHeight < 480.dp && maxWidth >= 480.dp`) only: pin single-line compact `OutlinedTextField` (`foods_search_field`, `>= 48.dp`), and move Title + Create Food button, optional add-mode banner, Source filter dropdown button, My foods row/hint, and recent/search/empty items into **one single `LazyColumn`**. Portrait tree stays byte-for-byte identical. Preserve all `testTag`s, import/error gates, and `imePadding()` handling.
- **A7 (Lean Test Matrix & Zero Existing Test Edits)**:
  - Rail + Foods tests: `w800dp-h360dp` and `w915dp-h412dp`, `fontScale 1.0` and `2.0`, Light and Dark.
  - Every other fixed `12G-A` screen/dialog: `w800dp-h360dp`, `fontScale 2.0`, Light.
  - Each new test class < 2 min alone, `withTimeout` bounds, inline fixtures only, zero edits to any existing test file.
- **A8 (Zero ViewModel Edits)**:
  - Zero ViewModel changes required in `12G-A`.
- **A9 (Completion Report + Targeted Test Runs)**:
  - Deliver updated code + ZIP + completion report with: files changed, `"screen / defect / fix / test"` table, isolated test counts (`< 3 min` cap) for new classes + related existing classes (`QuickAddAndBottomNavTest`, `SingleLineHardcodedUiStringsGuardTest`, Foods/CustomFoods/Diary/Workouts/Scanner classes), and explicit `12G-B` deferrals. Never run the full suite.

---

## 1. Overview & Core Concept (`12G-A`)

- **Problem Solved**: Eliminates chrome height bloat (~110 dp raised bottom bar), landscape double `WindowInsets` on nested `Scaffold`/`TopAppBar` screens, `FoodsScreen` fixed-header squeeze + dead scroll region, and vertical clipping across unscrollable empty states, 3D clamps, and modal dialogs at `360–412 dp` height and `fontScale 2.0`.
- **Portrait Preservation**: All portrait paths (`!isLandscapeCompact`) preserve existing modifier chains, layout hierarchies, spacing, `MainBottomBar` 16 dp crown geometry, and `w320dp-h800dp` test matrices untouched.

---

## 2. Technical Architecture & Spatial Mechanics (`12G-A`)

### Shell & Single-NavHost Diagram

```
┌───────────────────────────────────────────────────────────────────────────┐
│ MainScreen + BoxWithConstraints (Single-NavHost Adaptive Shell)           │
│   val isLandscapeCompact = maxHeight < 480.dp && maxWidth >= 480.dp       │
├───────────────────────────────────────────────────────────────────────────┤
│ Row(Modifier.fillMaxSize())                                               │
│  ├─ if (isLandscapeCompact && !hideNavChrome):                            │
│  │    MainNavigationRail                                                  │
│  │     • safeDrawing (Vertical + Start) insets                            │
│  │     • SubcomposeLayout measures FAB + 4 labeled items (zero scroll):   │
│  │         fits height & no label truncation -> icon + label tabs         │
│  │         else -> icon-only tabs (semantic names + contentDesc kept)     │
│  │     • Order: QuickAdd FAB -> Diary -> Foods -> Workouts -> Progress    │
│  └─ Scaffold(                                                             │
│       modifier = weight(1f).fillMaxHeight(),                              │
│       contentWindowInsets =                                               │
│         if (isLandscapeCompact && !hideNavChrome)                         │
│           safeDrawing.only(Vertical + End)  // start cleared by rail      │
│         else WindowInsets.safeDrawing,      // portrait untouched         │
│       bottomBar = { if (!isLandscapeCompact && !hideNavChrome)            │
│                       MainBottomBar(...) }                                │
│     ) { innerPadding ->                                                   │
│       val navMod = if (isLandscapeCompact)                                │
│         Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)  │
│       else                                                                │
│         Modifier.padding(innerPadding)      // A1: portrait untouched     │
│       NavHost(navController, ..., modifier = navMod)                      │
│     }                                                                     │
└───────────────────────────────────────────────────────────────────────────┘
```

### Foods Landscape Architecture (`F1–F5`, `A6`)

- **Predicate**: `isLandscapeCompact = maxHeight < 480.dp && maxWidth >= 480.dp` (same predicate as `A2`).
- **Portrait (`!isLandscapeCompact`)**: Exact existing composable tree in `FoodsScreen.kt` untouched (`A6`, `F3`).
- **Landscape-Compact (`isLandscapeCompact`)**:
  - `Column(Modifier.fillMaxSize().widthIn(max = ScreenMaxWidth).imePadding().padding(horizontal = Spacing16))`:
    1. **Pinned top slot**: `OutlinedTextField` (`foods_search_field`, `singleLine = true`, `heightIn(min = MinTouchTarget)`, top/bottom `Spacing4`/`Spacing8` compact vertical margin). Because `MainScreen` uses `consumeWindowInsets(innerPadding)` in landscape-compact (whose `safeDrawing` already includes `ime` when inside `MainScreen`), AND standalone `FoodsScreen` uses `.imePadding()`, neither in-app nor standalone mounts double-pad IME; the list slot below shrinks above the keyboard while `foods_search_field` remains unobstructed and visible (`F4`).
    2. **Body slot (`weight(1f)`)**:
       - `ImportState.Importing` / `Error`: wrapped in scrollable container (`verticalScroll`) so progress text / retry button never clip at `360.dp` + `fontScale = 2.0`.
       - Active list (`LazyColumn`, `fillMaxSize()`, `contentPadding(bottom = Spacing24)`): preserves `testTag = "recent_foods_list"` when showing recent mode and `"foods_results_list"` when searching or in Custom source mode (note: when `searchResults.isEmpty()`, the empty state card lives inside the same `LazyColumn` so the user can always reach the Title/Create Food/Source filter above it by scrolling!).
       - Items order (`F2`): `foods_title_row` (title + Create button, `FlowRow`/flexible width) -> `foods_add_mode_banner` (if active) -> `food_source_filter_button` (with height-capped `DropdownMenu`) -> `search_in_source_hint` / `my_foods_row` / `my_foods_empty_hint_card` -> `recent_foods_header` + recent items or `foods_prompt_card` (or search results / empty search card).

---

## 3. Screen-by-Screen Audit Table (`12G-A` vs `12G-B`)

| Screen / Component | Defect in Landscape (`w800dp-h360dp`, `w915dp-h412dp`, `fontScale 2.0`) | Fix in `12G-A` (or `12G-B` Deferral) | Files |
|---|---|---|---|
| **App Shell (`MainScreen` + Nav)** | `MainBottomBar` + 16 dp crown steals ~110 dp; nested `Scaffold`/`TopAppBar` screens get double insets because `NavHost` doesn't consume `innerPadding`. | Shared single `NavHost`; start-side `MainNavigationRail` when `maxHeight < 480.dp && maxWidth >= 480.dp` (`A2`) with `SubcomposeLayout` actual-fit label fallback (`A3`); `consumeWindowInsets(innerPadding)` **only** in landscape-compact (`A1`). | `AdaptiveLayout.kt` (new), `MainNavigationRail.kt` (new), `MainScreen.kt`, `MainBottomBar.kt`, `strings.xml` |
| **Quick Add Sheet** | Needs wide-screen centering and horizontal cutout safety so options never collide with display cutouts in landscape. | Add `widthIn(max = ScreenMaxWidth)` and `displayCutoutPadding()` safe horizontal padding on `QuickAddSheetContent`. | `QuickAddSheet.kt` |
| **Initial Profile Setup** | Non-scrollable centered `Column` clips buttons/copy at `360.dp` + `fontScale = 2.0`. | Wrap body `Column` in `verticalScroll(rememberScrollState())` + `widthIn(max = ScreenMaxWidth)` + horizontal cutout safety. | `InitialProfileSetupScreen.kt` |
| **Diary** | `ImportState.Importing` / `Error` `Box`es do not scroll; `EditEntryDialog` lacks `verticalScroll` & wrapping buttons. | Add `verticalScroll` to Importing/Error `Box`es; wrap `EditEntryDialog` text `Column` in `verticalScroll` + `FlowRow` dialog buttons. | `DiaryScreen.kt`, `EditEntryDialog.kt` |
| **Day Report** | Loading / error or tight chart states in landscape; no `verticalScroll` on loading fallback. | Wrap loading fallback in `verticalScroll`; verify existing `verticalScroll` report body clears landscape bounds. | `DayReportScreen.kt` |
| **Foods** | Fixed ~210 dp header squeezes `LazyColumn` to bottom sliver; unscrollable empty search & import/error boxes. | Portrait untouched (`F3`). Landscape-compact (`F1–F5`): pinned `foods_search_field` + single `LazyColumn` for title/create/banner/source/my-foods/list; `heightIn(max = 220.dp)` source menu; `verticalScroll` import/error; `imePadding()`. | `FoodsScreen.kt` |
| **Food Detail** | Serving unit `DropdownMenu` has no compact max-height bound and can clip in `360.dp` landscape. | Cap unit `DropdownMenu` `heightIn(max = 220.dp)` when `maxHeight < 480.dp`. | `FoodDetailScreen.kt` |
| **My Foods** | Landscape double inset (fixed via A1); fixed search + FilterChips above `LazyColumn` / non-scrollable `EmptyStateCard` squeeze list; delete dialog text doesn't scroll. | Landscape-compact: put search + filter chips into top `LazyColumn` items (so entire content + `EmptyStateCard` scroll together cleanly), `verticalScroll` on delete dialog body. Portrait unchanged. | `MyFoodsScreen.kt` |
| **Custom Food** | Landscape double inset (fixed via A1); verify IME clearance & Portions row at `fontScale = 2.0`. | Add `imePadding()` safety on body `LazyColumn` and ensure portion label/grams/delete row wraps cleanly (`FlowRow` or adaptive widths) when cramped at `fontScale = 2.0`. | `CustomFoodScreen.kt` |
| **Barcode Scanner** | Landscape double inset (fixed via A1); `ManualBarcodeEntryPanel` stacks at `fontScale >= 1.3f` shrinking preview at `800dp` width; `LookingUpOverlayModal` lacks `verticalScroll`. | Keep `ManualBarcodeEntryPanel` horizontal when `maxWidth >= 480.dp` (even at `fontScale = 2.0`); add `verticalScroll` to `LookingUpOverlayModal`. | `BarcodeScannerScreen.kt` |
| **Online Food Preview** | Landscape double inset (fixed via A1); `bottomBar` stacks Save + Scan Again vertically when `fontScale >= 1.3f` (~130 dp tall) squeezing scroll window. | Keep Save + Scan Again horizontal in `bottomBar` whenever `maxWidth >= 480.dp` in compact height (`fontScale = 2.0` still fits in 800 dp with concise wrapping). | `OnlineFoodPreviewScreen.kt` |
| **Workouts (Library / Pick)** | 200 dp minimum clamp on 2D/3D viewport fills too much of `360.dp`; filter `DropdownMenu` `320.dp` cap can clip cleanly near bottom. | Lower `computeMuscle3dViewportHeight` compact-height min clamp (`140.dp` when `availableHeight < 480.dp`, portrait `>= 480.dp` unchanged at `200.dp`) + Workouts `figureHeight` compact min `140.dp`; cap filter `DropdownMenu` `heightIn(max = 220.dp)` in compact height. | `WorkoutsScreen.kt`, `Muscle3dMapToggle.kt` |
| **Workout Log** | `EmptyWorkoutState` is a non-scrollable `Box` (clips at `360.dp` + `fontScale = 2.0`); 5 AlertDialogs clip (`StartRoutineDialog` unbounded list, `SaveRoutineDialog`, `StartConflictDialog`, `Delete` dialogs). | Wrap `EmptyWorkoutState` in `verticalScroll(rememberScrollState())`; bound `StartRoutineDialog` list `heightIn(max = 200.dp)` when compact; wrap `SaveRoutineDialog`, `StartConflictDialog`, and `Delete` dialog bodies in `verticalScroll` + `FlowRow` buttons. | `WorkoutScreen.kt` |
| **Routines** | Landscape double vertical inset (fixed via A1); `EmptyRoutinesState` non-scrollable; FAB overlaps bottom of last `RoutineCard`; 4 dialogs unscrollable / un-wrapped. | Wrap `EmptyRoutinesState` in `verticalScroll`; set `RoutinesList` `contentPadding(bottom = Spacing88)`; add `verticalScroll` + `FlowRow` confirm buttons on Create, Rename, Delete, and Start Conflict dialogs. | `RoutinesScreen.kt` |
| **Routine Editor** | Landscape double inset (fixed via A1); `RoutinePlanDialog` puts 4 `OutlinedTextField`s in non-scrollable `Column` -> clips and hides Save/Cancel in `360.dp`. | Wrap `RoutinePlanDialog` body in `verticalScroll(rememberScrollState())` and `FlowRow` dismiss/confirm actions; verify editor delete dialog also scrolls. | `RoutineEditorScreen.kt` |
| **Targets** | Landscape double inset (fixed via A1); `HighlightedNutrientsDialog` uses `heightIn(max = 350.dp)` + search + title + Done > `360.dp`! `NutrientHelpSheetContent` lacks `verticalScroll`. | Make `HighlightedNutrientsDialog` list `heightIn(max = ...)` adapt to `BoxWithConstraints`/window height (e.g., `(screenHeight * 0.36f).coerceIn(110.dp, 350.dp)` in compact height); wrap `NutrientHelpSheetContent` in `verticalScroll` + `navigationBarsPadding()`. | `TargetsScreen.kt`, `HighlightedNutrientsDialog.kt` |
| **Settings** | Theme / MuscleMapping / Units / Gender / Activity selection dialogs use non-scrollable `Column`s that clip at `360.dp` + `fontScale = 2.0`. | Wrap Settings dialog option lists in `verticalScroll(rememberScrollState())`. | `SettingsScreen.kt` |
| **Progress** | Already has wide two-pane layout; left untouched in `12G-A` per condition (rail restores ~100 dp height automatically). | Untouched in `12G-A`. | — |
| **Licenses, ProfileEnergy, FoodDetail** | Landscape double inset on Licenses fixed via A1; all 3 already `verticalScroll`. | Only Licenses benefits automatically from `consumeWindowInsets`; `FoodDetail` dropdown height cap noted above. | — |
| **Exercise Detail & Muscle 3D Lab** | Oversized `420.dp` square media / `42%/58%` vertical split in landscape. | **Deliberately deferred to `12G-B`** (landscape two-pane step 0 reviewed separately; note `consumeWindowInsets` in `MainScreen` already removes double top gap when navigated in landscape!). | Deferred to `12G-B` |

---

## 4. Existing Test Inventory & Lean `12G-A` Test Plan

### Existing Tests Touching `FoodsScreen` / `MainScreen` / `MainBottomBar` (0 Edited)
- `QuickAddAndBottomNavTest.kt`: tests `MainBottomBar` (`bottom_navigation_container`, `bottom_navigation_bar`, `bottom_bar_add_button`, `16.dp` crown clearance), `QuickAddNavigator`, `QuickAddSheetContent`, tab pop/restore. Does NOT instantiate `MainScreen` directly; stays **100% untouched**.
- `FoodsViewModelTest.kt`: pure ViewModel tests; stays **100% untouched**.
- `FoodDiaryAddFlowTest.kt`: tests `DiaryScreen` + `FoodDetailScreen` + route round-trips; stays **100% untouched**.
- `CustomFoodScreensAndFlowTest.kt`, `CustomFoodBarcodeFormTest.kt`, `CustomFoodSaltHelperTest.kt`: test custom food VMs / `CustomFoodScreen` / `MyFoods`; stay **100% untouched**.
- Note: **No** existing UI test instantiates `FoodsScreen` or `MainScreen` directly.
- `SingleLineHardcodedUiStringsGuardTest.kt`: scans `app/src/main/java` for single-line hardcoded strings; every new UI label/contentDescription goes strictly into `strings.xml`.

### New `12G-A` Test Classes (Lean Matrix, Inline Fixtures Only, `withTimeout(10_000)`, `< 2 min` Each)
1. **`LandscapeNavigationAndShellTest.kt`** (`@Config(qualifiers = "w800dp-h360dp")` & `"w915dp-h412dp"` + narrow split `"w420dp-h360dp"` + portrait `"w320dp-h800dp"`):
   - Rail appears at `w800dp-h360dp` and `w915dp-h412dp` across `fontScale 1.0` & `2.0`, Light & Dark; FAB + all 4 tabs inside root bounds, `>= 48.dp` targets, non-scrolling, zero clipping; icon-only mode engages dynamically when labeled rail cannot fit while semantic destination names remain; bottom bar absent (`bottom_navigation_container` count == 0).
   - Short narrow split (`w420dp-h360dp`) keeps `MainBottomBar` (`landscape_navigation_rail` count == 0) per `A2`.
   - `MainScreen` dynamic layout toggle (`BoxWithConstraints` width change across `480.dp`) preserves active navigation route (`A4`).
   - Nested `TopAppBar`/`Scaffold` inside `MainScreen` landscape-compact consumes outer `safeDrawing` insets (no duplicate top inset padding); portrait (`w320dp-h800dp`) leaves portrait `NavHost` behavior identical (`A1`).
2. **`LandscapeFoodsAndDialogsTest.kt`** (Rail & Foods full lean matrix `w800dp-h360dp` + `w915dp-h412dp` × `1.0/2.0` × `Light/Dark`; remaining fixed screens/dialogs `w800dp-h360dp`, `fontScale 2.0`, Light):
   - **Foods (`F1–F5`, `A6`)**: pinned `foods_search_field` stays visible at top before and after scrolling to last item; title/create/source/my-foods scroll as first items and remain reachable on scroll-up; last item clears bottom & rail bounds; `EmptySearch` + `Importing`/`Error` states scroll cleanly; IME padding keeps search bar visible; portrait (`w320dp-h800dp`) keeps fixed header unchanged.
   - **Dialogs & Scroll Fixes (`w800dp-h360dp`, `fontScale 2.0`, Light)**:
     - `EmptyWorkoutState` & `EmptyRoutinesState` scroll to action buttons without clipping.
     - `RoutinePlanDialog` (4 fields + Save), `EditEntryDialog`, `HighlightedNutrientsDialog` (search + list + Done inside window bounds), `NutrientHelpSheetContent`, Settings selection dialog, `InitialProfileSetupScreen`, `MyFoodsScreen` (search + empty/list), `BarcodeScannerScreen` (horizontal manual bar + lookup modal), `OnlineFoodPreviewScreen` (horizontal action bar + scroll body), and `WorkoutsScreen` (compact 2D/3D clamp + list reachable).

### Verification Protocol (`A9`)
- Run each new class and related existing class **individually** (`3-minute` Gradle cap; never run the full suite):
  - New: `LandscapeNavigationAndShellTest`, `LandscapeFoodsAndDialogsTest`
  - Existing: `QuickAddAndBottomNavTest`, `SingleLineHardcodedUiStringsGuardTest`, `FoodsViewModelTest`, `FoodDiaryAddFlowTest`, `CustomFoodBarcodeFormTest`, `BarcodeScannerViewModelAndUiTest`, `OnlineBarcodeIntegrationAndUiTest`, `Phase9FIntegrationAndUiTest`, `DetailedMuscleDropdownUiTest`, `DayReportSaltAndCoverageTest` (relevant sanity checks).
- Deliver completion report + ZIP before starting `12G-B`.
