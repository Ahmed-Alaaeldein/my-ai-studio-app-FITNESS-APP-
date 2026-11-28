PHASE 9D — Muscle map: tap a muscle to filter the exercise library, and show trained muscles on the exercise detail screen

MODE: Plan mode. STEP 0: list every file you will create, change or delete and how each check passes. Write NO code and touch NO workspace file until I reply APPROVED.
RULES: no new dependencies (no SVG library: use androidx.compose.ui.graphics.vector.PathParser which is already part of Compose), no INTERNET permission, no material-icons-extended, do not touch signingConfigs, do not change any version in gradle/libs.versions.toml, build.gradle.kts or settings.gradle.kts. ALL FOUR databases keep their versions (FoodDatabase 3, UserDatabase 3, CustomFoodDatabase 2, ExerciseDatabase 2): NO schema change in this phase. Edit existing files at their real paths; never create a duplicate. All user-visible text in strings.xml. Plurals only through plurals resources. Light and Dark both work. Colors from theme tokens only. Keep everything already built working (Diary, Targets, Foods, library and its filters, 9B logging, 9C routines). Use MY check letters; do not relabel them.

LESSONS THAT APPLY (do not repeat these bugs)
  L1. Every value a screen shows is an INPUT of the combine that builds uiState; never read a MutableStateFlow with .value inside the combine lambda.
  L2. Every showSnackbar with an actionLabel uses duration = SnackbarDuration.Short, withDismissAction = true and dismisses the current snackbar first.
  L3. Tests use the real repository and an in-memory database with the production callbacks; no fake that hides the real behaviour.
  L4. Errors and states are typed enums or sealed classes, never plain strings compared in two files.
  L5. The AI Studio project must stay small: the full figure data is added only in my local copy (see DATA).

GOAL
A body figure (male or female, front or back) shown in the Workouts Library. The user taps a muscle region and the exercise list is filtered to exercises that train that region. The exercise detail screen shows a small figure with the exercise's primary muscles in one color and secondary muscles in another. Weekly-volume shading of trained muscles from logged workouts is NOT in this phase (it comes later). No invented numbers anywhere.

DATA (figure geometry)
  Source: the MIT-licensed project react-native-body-highlighter (Copyright (c) 2022 ELABBASSI Hicham). I converted its four SVG path files into four JSON files that I will put into the project:
    app/src/main/assets/bodymap/male_front.json, male_back.json, female_front.json, female_back.json
    app/src/main/assets/licenses/body-highlighter-LICENSE.txt (the MIT license text; MUST ship with the app)
  JSON format of each figure file:
    {"source": "...", "gender": "male|female", "side": "front|back", "viewBox": "x y w h", "regions": [{"slug": "chest", "left": ["<svg path d>", ...], "right": ["..."], "common": ["..."]}, ...]}
  The viewBox differs per file (male front 0 0 724 1448, male back 724 0 724 1448, female front -50 -40 734 1538, female back 756 0 774 1448); always read it from the file.
  The slugs that exist: front: chest, obliques, abs, biceps, triceps, neck, trapezius, deltoids, adductors, quadriceps, knees, tibialis, calves, forearm, hands, ankles, feet, head, hair. Back: neck, trapezius, deltoids, upper-back, triceps, lower-back, forearm, gluteal, adductors, hamstring, calves, ankles, feet, hands, head, hair (the female back file has no ankles). NOT drawn at all in this source: hip flexors, serratus, rhomboids as separate shapes, abductors, rear/front delts as separate shapes, lats as a separate shape.
  AI STUDIO vs LOCAL (L5): in the AI Studio workspace the four JSON files are SMALL STUBS (same slugs, each region is one simple rectangle, field "stub": true) so the project stays small. My local Android Studio copy gets the real files. Your code must work with both: no hard-coded region count, no assumption about path shapes. The licence file is real in both.
  Do NOT create or edit these asset files yourself except to read them. If a file is missing or malformed the figure shows a friendly fallback (the existing dropdown filters keep working) and nothing crashes; test it.

1. DOMAIN (pure Kotlin in workouts/domain or a new bodymap/domain package; no Android imports)
  a. enum MuscleRegion (the regions the user can tap), exactly: CHEST, ABS, OBLIQUES, BICEPS, TRICEPS, DELTOIDS, FOREARM, TRAPEZIUS, UPPER_BACK, LOWER_BACK, GLUTEAL, QUADRICEPS, HAMSTRING, CALVES, ADDUCTORS, TIBIALIS, NECK. Each has the figure slug(s) it is drawn with (for example UPPER_BACK -> "upper-back", GLUTEAL -> "gluteal", FOREARM -> "forearm"), and a string resource for its display name (strings.xml, no hard-coded English).
  b. normalizeMuscleToRegion(raw: String): MuscleRegion? : trims, lower-cases, then maps with ONE table (the table is data, easy to edit later; unmapped returns null and means "not shown on the map"). The table:
     abs, abdominals, core, lower abs -> ABS
     obliques -> OBLIQUES; serratus anterior -> OBLIQUES (approximation, comment it)
     pectorals, chest, upper chest -> CHEST
     biceps, brachialis -> BICEPS
     triceps -> TRICEPS
     delts, deltoids, shoulders, rear deltoids, rotator cuff -> DELTOIDS
     forearms, wrist flexors, wrist extensors, grip muscles, wrists -> FOREARM
     traps, trapezius -> TRAPEZIUS
     upper back, middle back, rhomboids, back, lats, latissimus dorsi -> UPPER_BACK
     lower back, spine -> LOWER_BACK
     glutes, abductors -> GLUTEAL
     quads, quadriceps -> QUADRICEPS
     hamstrings -> HAMSTRING
     calves, soleus -> CALVES
     adductors, groin, inner thighs -> ADDUCTORS
     shins -> TIBIALIS
     neck, levator scapulae, sternocleidomastoid -> NECK
     NOT mapped (return null): cardiovascular system, hip flexors, ankle stabilizers, ankles, feet, hands.
     Every distinct muscle string that exists in my two data sets is listed above. Add a test that normalizes this complete list (copy it into the test) and asserts every one is either mapped as above or in the explicit "not mapped" list, so a typo cannot hide.
  c. regionsOf(primary: List<String>, secondary: List<String>): the primary region set and the secondary region set; a region that is primary stays primary and is removed from the secondary set. Test with hand-computed examples, for example primary ["pectorals"], secondary ["triceps","shoulders","chest"] -> primary {CHEST}, secondary {TRICEPS, DELTOIDS}.
  d. rawNamesFor(region: MuscleRegion): the raw (lower-case) muscle names from the table that map to a region, used for filtering. Test: rawNamesFor(QUADRICEPS) contains "quads" and "quadriceps".
  e. Figure parser (pure): parseBodyFigure(json: String): ParsedFigure (gender, side, viewBox numbers, regions with their path strings). Malformed JSON, a missing viewBox or an empty regions list returns a typed error (sealed class), never an exception. Tests with valid, stub-like, malformed and empty input.
  f. Hit-testing and drawing helpers that need android.graphics.Path/Region stay outside domain (in the ui package), covered by Robolectric tests with simple rectangle paths.

2. FILTERING (no schema change)
  The existing Muscle filter in the Library stays as built (a dropdown of raw muscle values). Add a SEPARATE region filter driven by the map: selectedRegion: MuscleRegion? plus a switch "Include secondary muscles" (default OFF). When a region is selected the list shows exercises whose PRIMARY muscle normalizes to that region (or, when the switch is ON, whose primary OR secondary muscles do). It combines with the existing Source, Muscle, Equipment and search filters (AND). Implement it with queries over the existing tables (raw names from rawNamesFor), no new column. The result count, "Clear filters" and the remembered Source filter keep working; Clear filters also clears the region. Selecting a region while the Muscle dropdown has a value keeps both (AND) and the empty result state is shown when nothing matches; do not silently clear either.
  Test through the real repository and in-memory ExerciseDatabase with the two stub packs: region CHEST returns pectorals/chest exercises from both sets; secondary switch adds more; combined with Source and with search; empty result.

3. SCREENS
  a. Library screen: a collapsible "Muscle map" section at the top of the Library (collapsed state remembered in AppSettings with a new key; default expanded on first run). It shows the figure for the profile's sex (Male/Female from the existing Profile setting; default male when unset), a Front | Back toggle, the selected region highlighted in the theme primary color, other muscles in a neutral container color, non-muscle parts (head, hair, hands, feet, ankles, knees) neutral and NOT tappable. Tapping a muscle region selects it (tap again to deselect); a chip under the figure shows the selected region name with a clear button and the "Include secondary muscles" switch. A region that exists only on the other side (for example gluteal on the back) is still selectable from the toggle; selecting a region does not change the side automatically.
  b. Hit-testing: the tap point is converted from screen coordinates to the figure's viewBox coordinates, then tested against each region's paths using android.graphics.Region (or equivalent); the topmost region wins; when no path contains the point nothing happens. Parsed Path objects are built once per figure (remember/cached), never per frame. Left and right paths of one slug are one region.
  c. Exercise detail screen: a small, non-interactive figure (front and back side by side, or the side with more highlighted regions plus a toggle) with primary regions in the primary color and secondary regions in the secondary/tertiary theme color, and a legend (two colored dots with strings). When an exercise has no mappable muscle the section is hidden.
  d. Accessibility and size: contentDescription from strings (for example "Muscle map, front view, chest selected"); the figure scales with the available width, keeps the 724:1448 aspect ratio from the viewBox, never overflows at 320 dp width or font scale 1.3 and 2.0; Light and Dark both readable (check contrast of selected vs neutral).
  e. Settings (or About): a row "Open-source licenses" opening a simple screen that shows the text of assets/licenses/body-highlighter-LICENSE.txt read from assets (name of the project and author in strings, the license text as data). It must work offline. Test the loader with a fake asset reader.
  f. Every interactive element has a testTag. State flags (selected region, side, secondary switch, collapsed section) are inputs of the uiState combine (L1).

4. WHAT MUST NOT CHANGE
  The Library list, thumbnails, GIF playback (do not touch the GIF attach listener), source/muscle/equipment filters and their layout from 9A.2, the Workout screen, routines, Diary and everything else behave exactly as before.

TESTS (mandatory; no new dependencies)
  T1 normalizeMuscleToRegion table and the complete-list test. T2 regionsOf and rawNamesFor. T3 figure parser (valid, stub, malformed, missing viewBox, empty). T4 region filter through the real repository and in-memory ExerciseDatabase (include-secondary switch, combination with Source/Muscle/Equipment/search, empty state, Clear filters clears the region). T5 ViewModel: selecting, deselecting, switching side, secondary switch, collapsed state, each updating uiState immediately with a background collector and no other state change (L1). T6 hit-testing with simple rectangle paths on a stub figure (inside, outside, overlap -> topmost, left+right of one slug). T7 license loader and missing/malformed figure fallback (no crash). T8 the detail screen's primary/secondary region sets for one GIF-set and one photo-set exercise.

CHECKS (for each write "verified by test <name>", "needs phone test" or "needs preview test"; never PASS on compilation alone; paste outputs where asked)
  A. Mapping table: T1 passes; paste the complete list test input. Unmapped names are listed.
  B. Parser and fallbacks work with stub and malformed data (T3, T7).
  C. Region filter combined with the other filters, include-secondary switch, Clear filters (T4, T5).
  D. Hit-testing (T6). On-screen tapping accuracy is "needs phone test" (I will test with the real figure files locally).
  E. Detail screen primary/secondary regions (T8); drawing is "needs phone test".
  F. Licence screen shows the MIT text and the project/author (T7); the licence file is in the ZIP.
  G. L1/L2: paste every .value read inside any uiState combine in the new and changed ViewModels (expected none) and every showSnackbar with actionLabel with final parameters.
  H. Versions: paste `grep -rn "version = "` for the four @Database annotations (expected 3, 3, 2, 2) and `ls -R app/schemas` (no new schema file expected); no Gradle or dependency version changed.
  I. No hard-coded user-visible text and no English plural logic in the new ui code: paste the searches (Text(", contentDescription = ", if ( patterns returning quoted text, string literals in Composables, StringBuilder and format( calls, `== 1`) and explain each hit.
  J. Full test run result line (real numbers, no predictions); no INTERNET permission and no material-icons-extended anywhere in the project (paste both searches); no new dependency (paste the diff of the dependencies block, expected empty).

If the work is too large for one reply, stop at a clean boundary (domain + parser + filter + tests first, then screens) and tell me exactly what remains; do not hand me half-wired screens as finished.

Reply first with the STEP 0 checklist only.

BEFORE STEP 0: list the files you can actually see under app/src/main/assets/bodymap/ and app/src/main/assets/licenses/ (names and sizes), and say whether they are the stub files. If any are missing, say so plainly and do not create them.