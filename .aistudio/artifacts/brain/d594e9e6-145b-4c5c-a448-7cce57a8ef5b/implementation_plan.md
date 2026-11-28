# Phase 15A — Backup & Restore (Revised Step 0 Plan: P1–P11)

**Baseline:** **fitapp-phase_14F** (`855 / 855` unit & Robolectric tests passing on GitHub `main` and local workspace).

**Standing Constraints:**
- Standing rules R1–R5, lessons L1–L5, checks A–H remain in force.
- **Zero new permissions, zero new Gradle dependencies** (use `java.util.zip`, `java.security.MessageDigest`, `org.json.JSONObject`, `android.os.StatFs`, Android SAF `CreateDocument` / `OpenDocument` — NO encryption library, NO cloud SDK, NO `INTERNET` calls).
- **100% `strings.xml` compliance:** Every new user-visible text and `contentDescription` lives in `res/values/strings.xml`. `SingleLineHardcodedUiStringsGuardTest` already scans all `.kt` files under `app/src/main/java/`, and a new guard test class covers multi-line `Text(...)` / `contentDescription` literals in new/touched UI files without editing existing test files.
- **Existing test files edited: 0** (all new unit, Robolectric, migration, rollback, XML, layout, and guard tests go into new test classes).
- **Out of scope:** Scheduled/auto backups, encryption/passphrases, merging backups, Drive SDK/sign-in, backing up reference databases (`exercise_reference.db`, `food_reference.db`) or bundled media assets, weight log, recipes, Arabic, tab-switch performance.
- **Zero source/test code written in Step 0.**

---

## 1. Audited Store Inventory & Fresh-Install Behavior

A full scan (`getSharedPreferences`, `databaseBuilder`, `openOrCreateDatabase`, `DataStore`) confirms **4 Room databases**, **2 `SharedPreferences` stores**, and **0 DataStore instances**.

| Store / State | File & Line Evidence | Contents | 15A Action | Key / Migration / Reset Handling |
| :--- | :--- | :--- | :--- | :--- |
| **`user_data.db`** (`UserDatabase` v3) | `UserDatabase.kt:17-64` (`"user_data.db"` line 55; `AutoMigration` `1->2`, `2->3`; `identityHash`: `674f8962d1e214dac769fc40ad347fa7`) | `diary_entries`, `workout_sessions`, `workout_exercises`, `workout_sets`, `routines`, `routine_exercises` | **INCLUDE** | All user diary logs, workout sessions/sets, and routines. Untouched `.kt` file. |
| **`custom_foods.db`** (`CustomFoodDatabase` v3) | `CustomFoodDatabase.kt:10-52` (`"custom_foods.db"` line 43; `AutoMigration` `1->2`, `2->3`; `identityHash`: `85949e1d60bbe1ac041275e5e67e2d37`) | `custom_foods` (`is_supplement`, `barcode`), `custom_food_nutrients`, `custom_food_portions` | **INCLUDE** | All custom foods, supplements, barcodes, and saved OFF products. Untouched `.kt` file. |
| **`app_settings`** (`SharedPreferences`, `MODE_PRIVATE`) | `AppSettings.kt:113, 232-370` (`DefaultAppSettings`) | Audited allow-list of 23 typed keys (see §2 below) | **INCLUDE (Allow-list + Type-checked)** | **Explicit exclusions:** `workouts_tab_mode` (`AppSettings.kt:352`, transient sub-tab), `profile_activity_scale` (`AppSettings.kt:289-291, 364`, obsolete key deleted by `AppSettings` on load), plus unknown or wrong-typed keys. |
| **`nutrient_targets`** (`SharedPreferences`, `MODE_PRIVATE`) | `NutrientTargetsRepository.kt:27, 34` (`"nutrient_targets"`) | `targets_data` (`String` JSON: macro %, highlighted nutrients, per-nutrient targets) | **INCLUDE (Allow-list + Type-checked)** | Only `targets_data` (`String`) is accepted; unknown or non-string keys dropped. |
| **`backup_restore_meta`** (`SharedPreferences`, `MODE_PRIVATE`) | New dedicated prefs store in `backup/data/` | `last_backup_timestamp_ms`, `startup_restore_result` (one-time snackbar flag) | **EXCLUDE (Device-local)** | Stored separately from `app_settings` so neither travels inside backups nor gets wiped during `app_settings` restore. |
| **`exercise_reference.db`** (`ExerciseDatabase` v2) | `ExerciseDatabase.kt:18-40` (`"exercise_reference.db"` line 31) | Reference exercises, muscles, media links, `exercise_pack_meta` | **EXCLUDE** | Rebuilt deterministically from `assets/` by `ExerciseImporter`. |
| **`food_reference.db`** (`FoodDatabase` v3) | `FoodDatabase.kt:20-42` (`"food_reference.db"` line 33) | Reference USDA foods, nutrients, portions, `food_fts`, `data_meta` (`FoodsRepository.kt:251`) | **EXCLUDE** | Rebuilt deterministically from `assets/` on startup (`WorkoutFitnessApplication.kt:21-23`). |
| **In-memory / Media assets** | `WorkoutsViewModel.kt:109` (`hasImportedInProcess`), `DiagnosticsScreen.kt` (`TabSwitchDiagnosticsTracker`), `AppContainer.kt:136-156` | Import flag, in-memory tab-switch toggle/records, `.glb`/GIF assets | **EXCLUDE / RESET** | Because restore restarts the process (`P1`), `hasImportedInProcess` and `TabSwitchDiagnosticsTracker` (default OFF, in-memory) reset automatically on restart. |

### Fresh Install & First-Launch Food Import Safety (P9)
- **Reaching Backup & restore on a fresh install with no profile:** Cold start with `isFirstRunDone == false` opens `Screen.InitialSetup` (`MainScreen.kt:217`). Tapping **`Skip for now`** (`InitialProfileSetupScreen.kt:90-97`, handled at `MainScreen.kt:228-233`) sets `firstRunDone = true` and opens **`Diary`**. Tapping the **`Settings`** gear icon (`DiaryScreen.kt:277`) opens **`Settings`**, where **`Backup & restore`** sits under Data.
- **No conflict with first-launch USDA food import:** `WorkoutFitnessApplication.kt:21-23` launches `foodsRepository.initializeDatabase()`, which writes **exclusively** to `food_reference.db` (`FoodDatabase`). `BackupRestoreEngine` reads/stages only `user_data.db`, `custom_foods.db`, `app_settings`, and `nutrient_targets`. Moreover, `DefaultFoodsRepository.initializeDatabase()` wraps all deletes, inserts, and `DataMetaEntity("data_version", ...)` in a **single Room transaction** (`foodDatabase.withTransaction { ... }`, `FoodsRepository.kt:324-406`). If the user triggers a restore + app restart mid-import, SQLite rolls back the uncommitted `food_reference.db` transaction cleanly (so `data_version` is never committed prematurely), and the restarted launch checks `data_version` + `getFoodCount()` (`FoodsRepository.kt:251-258`) and re-runs the full USDA import cleanly.

---

## 2. Explicit Preferences Decision & Validation Allow-List (P6)

- **Decision:** Only actively used user settings keys from `AppSettings.kt` (`142-370`) and `NutrientTargetsRepository.kt` (`34`) travel in the backup. The obsolete `profile_activity_scale` key (`AppSettings.kt:289-291, 364`) is immediately deleted by `AppSettings.loadProfileSettings()` on startup and **excluded** (no other legacy keys exist in code—`"EXTRA_ACTIVE"` maps inside string key `profile_activity_level`). `workouts_tab_mode` (`AppSettings.kt:352`) is **excluded** so Workouts resets to Library on restore.
- **Strict Type Validation on Restore:** Before applying `app_settings.json` or `nutrient_targets.json`, each entry is checked against the allow-list table below. Any **unknown key** or **wrongly typed / non-finite value** (e.g. `Boolean` instead of `Int`, `String` instead of `Float`, `NaN`/`Infinity`) is **silently dropped** instead of writing corrupt types into `SharedPreferences`.

| Store | Expected Type | Audited Included Keys |
| :--- | :--- | :--- |
| **`app_settings.json`** | `STRING` | `theme_mode`, `food_source_filter`, `exercise_source_filter`, `muscle_map_display_mode`, `muscle_mapping_mode`, `profile_sex`, `profile_bmr_formula`, `profile_activity_level`, `profile_goal`, `profile_weight_unit`, `profile_height_unit` |
| **`app_settings.json`** | `BOOLEAN` | `profile_saved`, `first_run_done`, `energy_migration_prompt_done`, `muscle_map_collapsed`, `online_barcode_lookup_enabled` |
| **`app_settings.json`** | `INT` | `profile_age` |
| **`app_settings.json`** | `FLOAT` | `calorie_target_kcal`, `profile_height_cm`, `profile_weight_kg`, `profile_body_fat`, `profile_custom_activity_kcal`, `profile_goal_rate` *(reject `NaN`/`Infinite`)* |
| **`nutrient_targets.json`** | `STRING` | `targets_data` |

---

## 3. Auto Backup Manifest & XML Rules (P8 — Approved)

- Keep `android:allowBackup="true"` in `AndroidManifest.xml:18`.
- Update **`app/src/main/res/xml/data_extraction_rules.xml`** (both `<cloud-backup>` and `<device-transfer>`) and **`app/src/main/res/xml/backup_rules.xml`** (`<full-backup-content>`) to exclude:
  - `domain="database"` `path="food_reference.db"`, `food_reference.db-wal`, `food_reference.db-shm`
  - `domain="database"` `path="exercise_reference.db"`, `exercise_reference.db-wal`, `exercise_reference.db-shm`
  - `domain="file"` `path="restore_safety"` (covers `filesDir/restore_safety/`)
  - `domain="file"` `path="pending_restore"` (covers `filesDir/pending_restore/`)
- Note: Android Auto Backup excludes `cacheDir` automatically by platform rule (`noBackupFilesDir`/cache are never backed up and `<exclude>` does not take a `cache` domain). A new test parses both XML files with `DocumentBuilderFactory` and verifies all required `<exclude>` entries exist.

---

## 4. `.fitbak` ZIP Archive Format, `manifest.json` & Security Validation (P4, P5)

- **Filename & SAF MIME:** Suggested name `fitapp-backup-YYYYMMDD-HHmm.fitbak`. `CreateDocument("application/octet-stream")` avoids `.fitbak.zip` renaming; `OpenDocument()` uses `arrayOf("application/octet-stream", "application/zip", "*/*")` so Drive & Downloads never grey out `.fitbak`.
- **Final ZIP Entry List (Flat Names Only, Strictly These 5 Entries — P5):**
  1. `manifest.json`
  2. `user_data.db`
  3. `custom_foods.db`
  4. `app_settings.json`
  5. `nutrient_targets.json`

### Real `manifest.json` Example (`BuildConfig.APPLICATION_ID` + Real Hashes/Sizes — P4)
```json
{
  "formatVersion": 1,
  "appId": "com.workoutfitness.app",
  "appVersionName": "1.0",
  "appVersionCode": 1,
  "createdUtc": "2026-11-28T06:30:00Z",
  "databases": {
    "user_data.db": {
      "schemaVersion": 3,
      "identityHash": "674f8962d1e214dac769fc40ad347fa7",
      "sha256": "<computed-64-hex-sha256-of-user_data.db>",
      "byteSize": 65536,
      "tableRowCounts": {
        "diary_entries": 4,
        "workout_sessions": 2,
        "workout_exercises": 3,
        "workout_sets": 8,
        "routines": 1,
        "routine_exercises": 2
      }
    },
    "custom_foods.db": {
      "schemaVersion": 3,
      "identityHash": "85949e1d60bbe1ac041275e5e67e2d37",
      "sha256": "<computed-64-hex-sha256-of-custom_foods.db>",
      "byteSize": 32768,
      "tableRowCounts": {
        "custom_foods": 2,
        "custom_food_nutrients": 6,
        "custom_food_portions": 3
      }
    }
  },
  "preferences": {
    "app_settings.json": {
      "sha256": "<computed-64-hex-sha256-of-app_settings.json>",
      "byteSize": 512,
      "keys": ["theme_mode", "profile_saved", "first_run_done"]
    },
    "nutrient_targets.json": {
      "sha256": "<computed-64-hex-sha256-of-nutrient_targets.json>",
      "byteSize": 1024,
      "keys": ["targets_data"]
    }
  }
}
```

### ZIP & Manifest Security Validation Rules
1. **Path-safety & duplicates:** Reject any entry whose name is empty, contains `/`, `\`, `..`, NUL, or `:`. Reject duplicate entry names (`!seenNames.add(name)`). Enforce `target.canonicalPath.startsWith(destDir.canonicalPath + File.separator)`.
2. **Forward compatibility:** Safely ignore unknown extra ZIP entries (never extract them) and unknown extra JSON fields in `manifest.json`; reject `formatVersion !in 1..1`.
3. **App & schema validation (P4):**
   - Require `manifest.appId == BuildConfig.APPLICATION_ID` (`"com.workoutfitness.app"`); reject backups from another app.
   - Require `1 <= db.schemaVersion <= 3`. **When `db.schemaVersion == 3` (current version), require `db.identityHash == expectedIdentityHash`** (`674f8962d1e214dac769fc40ad347fa7` / `85949e1d60bbe1ac041275e5e67e2d37`). Older valid schemas (`1`, `2`) skip current-hash equality and auto-migrate on Room open.
4. **Streaming byteSize & zip-bomb cap (P4):** Pass 1 parses `manifest.json` with a hard 1 MB streaming byte limit before closing; Pass 2 streams the 4 payload entries while counting decoded bytes live and **aborts immediately mid-stream** if bytes read exceed the manifest's declared `byteSize` (or a global 256 MB uncompressed cap), **before** extracting the full entry.
5. **Digest & SQLite integrity:** Verify exact `byteSize`, exact `SHA-256` digest, `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` -> `PRAGMA integrity_check == "ok"`, required tables present, and SQL `COUNT(*)` matching `manifest.tableRowCounts`.

---

## 5. Snapshot, Startup-Apply Restore & Rollback Design (P1–P3, P7, P11)

```text
┌───────────────────────────── BACKUP SNAPSHOT (P3, P7) ───────────────────────────────┐
│ 1. Storage check (P7): StatFs available bytes >= MIN_BACKUP_MARGIN in cacheDir       │
│ 2. Hold app BackupRestoreMutex                                                       │
│ 3. Per DB (user_data.db, custom_foods.db) in bounded retry loop (max 5 attempts):    │
│    a. Query PRAGMA wal_checkpoint(TRUNCATE); if busy != 0 -> brief backoff & retry   │
│    b. Acquire SQLite write lock: writableDatabase.beginTransaction() (BEGIN IMMEDIATE│
│       write lock in WAL/journal modes — blocks concurrent writers during copy)       │
│    c. Verify `<db>-wal` absent or length == 0L BEFORE copying! If non-empty ->       │
│       endTransaction(), backoff, retry checkpoint loop                               │
│    d. Copy main `.db` -> cache temp file (~ms), immediately endTransaction()         │
│    * If busy != 0 or WAL non-empty persists after max attempts -> ABORT cleanly,     │
│      clean cache temp, leave SAF untouched, show `backup_error_database_busy`!       │
│ 4. Verify copied `.db` in cache (PRAGMA integrity_check == "ok") + count rows        │
│ 5. Export allow-listed app_settings & nutrient_targets JSON -> compute real SHA-256s │
│ 6. Build cache temp .fitbak ZIP -> stream to SAF OutputStream (`NonCancellable`      │
│    deletes partial SAF file on cancel/error) -> save local `last_backup_timestamp_ms`│
└──────────────────────────────────────────────────────────────────────────────────────┘

┌────────────── RESTORE / UNDO: STAGE -> RESTART -> APPLY AT STARTUP (P1, P2, P7) ─────┐
│ PHASE A — In Running App (Zero Live Room Close, Zero Live Swap):                     │
│  1. Storage check (P7): verify StatFs free space before extraction, safety & staging │
│  2. Stream & validate SAF .fitbak in cacheDir -> show Confirm dialog with summary    │
│  3. Create verified latest-only safety copy in `filesDir/restore_safety/staging/`    │
│     (live user_data.db checkpoint+copy, custom_foods.db checkpoint+copy, prefs JSON) │
│     -> promote atomically to `filesDir/restore_safety/latest/`                       │
│  4. Stage validated incoming files in `filesDir/pending_restore/staging/` -> promote │
│     to `filesDir/pending_restore/` + write `pending_restore.marker` (isUndo = false) │
│  5. Call `AppRestarter.restartApp()`: fires `Intent.makeRestartActivityTask` + exits  │
│  * Undo restore follows identical Steps 3b–5: validates `restore_safety/latest/`,    │
│    stages into `filesDir/pending_restore/` with `isUndo = true`, calls `AppRestarter`│
│  * Swipe-away edge case (P1): if user swipes/kills app between Step 4 and Step 5,    │
│    `filesDir/pending_restore/pending_restore.marker` stays on disk, so next cold      │
│    launch applies the pending restore cleanly in Application.onCreate!               │
│                                                                                      │
│ PHASE B — Application.onCreate() BEFORE Any Room / Container / Prefs Access (P1, P2):│
│  1. Check `swap_in_progress.marker` (mid-apply crash!) OR `pending_restore.marker`   │
│  2. If `pending_restore.marker` exists:                                              │
│     a. Write `filesDir/restore_safety/swap_in_progress.marker`                       │
│     b. Verify staged payload files intact -> copy to `databases/*.restore_tmp`       │
│     c. DELETE live `-wal`, `-shm`, and `-journal` for BOTH `user_data.db` and        │
│        `custom_foods.db` BEFORE moving main `.db` files into place (P2)              │
│     d. Rename temp files over `user_data.db` & `custom_foods.db`                     │
│     e. Apply typed SharedPreferences via `Editor.clear()` + validated puts + commit()│
│     f. Clear `pending_restore/` & `swap_in_progress.marker`; if `isUndo`, ALSO delete│
│        `restore_safety/latest/` (P11); record one-time `startup_restore_result` flag │
│  3. On ANY exception in Phase B OR startup `swap_in_progress.marker` found:          │
│     • Roll back BOTH DBs (deleting `-wal`/`-shm` first) & BOTH prefs from            │
│       `filesDir/restore_safety/latest/`, clear markers, clean `pending_restore/`,    │
│       set `startup_restore_result = ROLLED_BACK_ERROR`                               │
│  4. `DefaultAppContainer(this)` then initializes cleanly against restored files,     │
│     `foodsRepository.initializeDatabase()` runs normally, and `MainScreen` displays  │
│     the one-time snackbar result once!                                               │
└──────────────────────────────────────────────────────────────────────────────────────┘
```

### Safety Copy Retention & Deletion Policy (P11)
- **Single latest slot (`filesDir/restore_safety/latest/`):** Contains only the pre-restore snapshot from the most recent restore.
- **When overwritten / deleted:**
  1. **Overwritten** atomically whenever a new restore creates a newer safety copy.
  2. **Deleted automatically** at startup once **Undo restore** succeeds (prevents circular undo states and reclaims space).
  3. **Manually deletable** at any time via a secondary **"Clear undo copy"** action on the Undo card if the user wants to reclaim private storage immediately.
- **UI Notice (P11):** When `restore_safety/latest/` exists, the Undo card explicitly informs the user (`strings.xml`) that a copy of their previous data is still stored in the app's private storage.

---

## 6. UI, Files to Create/Touch & Test Plan (~40–45 New Tests, 0 Existing Edits)

- **Settings & Routes:** `SettingsScreen.kt` (`settings_data_card`) adds `Backup & restore` row -> `Screen.BackupRestore` (`route = "backup_restore"`, added to `hideBottomBar` in `MainScreen.kt`).
- **UI Elements (`BackupRestoreScreen.kt`):**
  - Unencrypted-data warning card, Last backup timestamp (local only), **Back up now**, **Restore from file**, conditional **Undo restore** card (stating private-storage copy retention + Undo & Clear buttons), progress indicator + plain-word errors (`StatFs` free-space, busy DB, wrong app, schema newer/mismatch, corrupt zip), confirmation dialogs (Summary + `"REPLACES all current data"`, Undo confirm), and `BackHandler` confirmation while active.

### Exact Files to Touch / Create
- **Existing Files Touched (NOTE: `UserDatabase.kt` and `CustomFoodDatabase.kt` are UNTOUCHED — P1!):**
  1. `app/src/main/AndroidManifest.xml` *(no change — `allowBackup="true"` preserved)*
  2. `app/src/main/res/xml/data_extraction_rules.xml` & `app/src/main/res/xml/backup_rules.xml` *(P8 exclusions)*
  3. `app/src/main/java/com/example/settings/data/AppSettings.kt` *(typed allow-list export/replace + type validation helpers)*
  4. `app/src/main/java/com/example/targets/data/NutrientTargetsRepository.kt` *(typed allow-list export/replace helper)*
  5. `app/src/main/java/com/example/di/AppContainer.kt` *(expose `backupRestoreRepository`, `appRestarter` — nothing else)*
  6. `app/src/main/java/com/example/di/AppViewModelProvider.kt` *(register `BackupRestoreViewModel`)*
  7. `app/src/main/java/com/example/WorkoutFitnessApplication.kt` *(call `StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(this)` at start of `onCreate()` BEFORE `DefaultAppContainer(this)`)*
  8. `app/src/main/java/com/example/ui/navigation/Screen.kt` *(add `Screen.BackupRestore`)*
  9. `app/src/main/java/com/example/ui/MainScreen.kt` *(add `BackupRestore` route, `hideBottomBar`, one-time startup restore snackbar)*
  10. `app/src/main/java/com/example/settings/ui/SettingsScreen.kt` & `SettingsViewModel.kt` *(`Backup & restore` row + last-backup subtitle)*
  11. `app/src/main/res/values/strings.xml` *(all UI, warning, dialog, error, and snackbar strings)*
- **New Production Files:**
  1. `app/src/main/java/com/example/backup/domain/BackupModels.kt`
  2. `app/src/main/java/com/example/backup/domain/BackupZipCodec.kt`
  3. `app/src/main/java/com/example/backup/data/BackupRestoreEngine.kt` *(snapshotter, storage checker, validator, staging, `StartupRestoreApplier`, rollback, `AppRestarter`)*
  4. `app/src/main/java/com/example/backup/ui/BackupRestoreViewModel.kt`
  5. `app/src/main/java/com/example/backup/ui/BackupRestoreScreen.kt`
- **New Test Files (0 existing test files edited):**
  1. `app/src/test/java/com/example/backup/BackupZipCodecAndValidationTest.kt` *(Pure JVM: real SHA-256 & sizes, flat-5 entry check, zip-slip/path-sep/duplicate rejection, unknown entries & keys ignored, `appId` mismatch, `identityHash` mismatch when schema == current, newer schemaVersion rejected, streaming byteSize zip-bomb abort, typed prefs allow-list drops unknown & wrong-typed keys + excludes `profile_activity_scale` & `workouts_tab_mode`)*
  2. `app/src/test/java/com/example/backup/BackupRestoreRoundTripAndRollbackTest.kt` *(Robolectric: full Room + prefs backup -> mutate -> stage -> startup apply round-trip; **stale-WAL test** writing real uncheckpointed WAL frames before startup restore and verifying only backup rows appear; **busy checkpoint/non-empty WAL** abort test; **crash mid-apply** `swap_in_progress.marker` recovery from safety copy; **injected swap failure** rollback; **Undo restore** via startup apply + safety-copy auto-delete; **free-space insufficient** pre-checks for backup/restore/safety copy; real **v1 -> v3 Room AutoMigration** restore; `AutoBackupRulesTest` parsing both XML files)*
  3. `app/src/test/java/com/example/backup/BackupRestoreViewModelTest.kt` *(State machine, confirm/undo stage -> fake `AppRestarter`, SAF cancel/error `NonCancellable` partial-file delete, bounded waits, 0 `System.exit`)*
  4. `app/src/test/java/com/example/backup/BackupRestoreScreenLayoutTest.kt` *(Portrait `360x800`, narrow `320x640`, landscape rail `800x360`, font scales `1.0f/1.3f/2.0f`, Light/Dark, Undo private-storage notice & clear button, summary `"REPLACES all current data"` dialog, `BackHandler`, `>= 48.dp` targets, Settings navigation row)*
  5. `app/src/test/java/com/example/backup/BackupRestoreStringsGuardTest.kt` *(Multi-line & single-line UI literal check covering all `backup/` & touched `SettingsScreen` UI lines)*
  - **Execution:** Run each class standalone (`<= 3 min` timeout, bounded waits, 0 `System.exit`) then full suite (`855 + new`).

---

## 7. Phone Verification Checklist & Risks

- **Phone Checklist:**
  1. Fresh install (`Skip for now` -> Diary -> Settings gear -> **Backup & restore**): verify unencrypted warning -> **Back up now** to **Downloads** and **Google Drive** -> verify Last backup date updates.
  2. Add a diary entry + custom food/supplement -> **Restore from file** (Downloads `.fitbak`) -> verify replacement warning & summary counts -> confirm -> app restarts cleanly, shows one-time restored snackbar, newly added items are gone.
  3. **Clear storage** -> Skip onboarding -> **Restore from file** (Google Drive `.fitbak`) -> verify profile, targets, diary, custom foods/supplements, routines & workout history return while USDA foods/exercise GIFs rebuild cleanly.
  4. Rename a `.jpg` to `bad.fitbak` -> restore rejected cleanly, data untouched.
  5. Edit data -> restore an older `.fitbak` -> reopen **Backup & restore** -> verify Undo card private-storage notice -> **Undo restore** (and test **Clear undo copy**).
- **Robolectric Risks / Blind Spots:**
  - Real Google Drive SAF provider streaming, network interruptions, and `DocumentsContract.deleteDocument` on cloud providers can only be verified on hardware.
  - Real `Intent.makeRestartActivityTask` + process teardown (`AppRestarter`) is mocked in JVM tests (0 `System.exit` allowed in tests) and verified on the phone.
  - Real OS-level multi-thread WAL file contention during checkpointing is verified cleanly on the phone.
