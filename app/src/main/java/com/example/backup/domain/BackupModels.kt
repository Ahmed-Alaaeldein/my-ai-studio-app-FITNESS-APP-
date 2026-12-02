package com.example.backup.domain

/**
 * Canonical flat archive entry names and preference classification registry for `.fitbak` backups.
 */
object BackupArchiveSpec {
    const val FORMAT_VERSION = 1
    const val FILE_EXTENSION = "fitbak"
    const val MIME_TYPE_CREATE = "application/octet-stream"
    val MIME_TYPES_OPEN: Array<String> = arrayOf("application/octet-stream", "application/zip", "*/*")

    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_USER_DB = "user_data.db"
    const val ENTRY_CUSTOM_FOODS_DB = "custom_foods.db"
    const val ENTRY_APP_SETTINGS = "app_settings.json"
    const val ENTRY_NUTRIENT_TARGETS = "nutrient_targets.json"

    val REQUIRED_ENTRIES: Set<String> = setOf(
        ENTRY_MANIFEST,
        ENTRY_USER_DB,
        ENTRY_CUSTOM_FOODS_DB,
        ENTRY_APP_SETTINGS,
        ENTRY_NUTRIENT_TARGETS
    )

    val REQUIRED_PAYLOAD_ENTRIES: Set<String> = setOf(
        ENTRY_USER_DB,
        ENTRY_CUSTOM_FOODS_DB,
        ENTRY_APP_SETTINGS,
        ENTRY_NUTRIENT_TARGETS
    )

    const val MAX_MANIFEST_BYTES: Long = 1L * 1024L * 1024L // 1 MiB
    const val MAX_TOTAL_PAYLOAD_BYTES: Long = 256L * 1024L * 1024L // 256 MiB
}

enum class PrefStore(val prefsName: String, val entryName: String) {
    APP_SETTINGS("app_settings", BackupArchiveSpec.ENTRY_APP_SETTINGS),
    NUTRIENT_TARGETS("nutrient_targets", BackupArchiveSpec.ENTRY_NUTRIENT_TARGETS)
}

enum class PrefValueType(val wireName: String) {
    STRING("string"),
    BOOLEAN("boolean"),
    INT("int"),
    FLOAT("float"),
    LONG("long"),
    STRING_SET("string_set");

    companion object {
        fun fromWireName(raw: String?): PrefValueType? =
            entries.firstOrNull { it.wireName == raw }
    }
}

sealed class BackupPrefClassification {
    abstract val store: PrefStore
    abstract val key: String

    data class Included(
        override val store: PrefStore,
        override val key: String,
        val valueType: PrefValueType
    ) : BackupPrefClassification()

    data class Excluded(
        override val store: PrefStore,
        override val key: String,
        val reason: String
    ) : BackupPrefClassification()
}

/**
 * Single authoritative registry classifying every key in `app_settings` and `nutrient_targets`.
 * Any future key added to `AppSettings` or `NutrientTargetsRepository` must be explicitly registered
 * here (enforced by unit test).
 */
object BackupPreferenceRegistry {
    val entries: List<BackupPrefClassification> = listOf(
        // app_settings — INCLUDED user settings & profile values (26 keys)
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "theme_mode", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_saved", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "first_run_done", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "calorie_target_kcal", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "energy_migration_prompt_done", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "food_source_filter", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "exercise_source_filter", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "muscle_map_collapsed", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "muscle_map_display_mode", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "online_barcode_lookup_enabled", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "muscle_mapping_mode", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "rest_timer_auto_start", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "rest_timer_default_seconds", PrefValueType.INT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "rest_timer_vibrate", PrefValueType.BOOLEAN),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_sex", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_age", PrefValueType.INT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_height_cm", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_weight_kg", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_body_fat", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_bmr_formula", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_activity_level", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_custom_activity_kcal", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_goal", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_goal_rate", PrefValueType.FLOAT),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_weight_unit", PrefValueType.STRING),
        BackupPrefClassification.Included(PrefStore.APP_SETTINGS, "profile_height_unit", PrefValueType.STRING),

        // app_settings — EXPLICITLY EXCLUDED keys (2 keys)
        BackupPrefClassification.Excluded(
            PrefStore.APP_SETTINGS,
            "workouts_tab_mode",
            "Transient Workouts sub-tab selection should reset to default on restore."
        ),
        BackupPrefClassification.Excluded(
            PrefStore.APP_SETTINGS,
            "profile_activity_scale",
            "Obsolete legacy key automatically removed by DefaultAppSettings on load."
        ),

        // nutrient_targets — INCLUDED key (1 key)
        BackupPrefClassification.Included(PrefStore.NUTRIENT_TARGETS, "targets_data", PrefValueType.STRING)
    )

    private val byStoreAndKey: Map<Pair<PrefStore, String>, BackupPrefClassification> =
        entries.associateBy { it.store to it.key }

    fun classify(store: PrefStore, key: String): BackupPrefClassification? =
        byStoreAndKey[store to key]

    fun expectedType(store: PrefStore, key: String): PrefValueType? =
        (byStoreAndKey[store to key] as? BackupPrefClassification.Included)?.valueType

    fun allKeysFor(store: PrefStore): Set<String> =
        entries.filter { it.store == store }.map { it.key }.toSet()

    fun includedKeysFor(store: PrefStore): Set<String> =
        entries.filterIsInstance<BackupPrefClassification.Included>()
            .filter { it.store == store }
            .map { it.key }
            .toSet()

    fun excludedKeysFor(store: PrefStore): Set<String> =
        entries.filterIsInstance<BackupPrefClassification.Excluded>()
            .filter { it.store == store }
            .map { it.key }
            .toSet()
}

data class BackupDatabaseManifest(
    val schemaVersion: Int,
    val identityHash: String,
    val sha256: String,
    val byteSize: Long,
    val tableRowCounts: Map<String, Long>
)

data class BackupPrefsManifest(
    val sha256: String,
    val byteSize: Long,
    val keys: List<String>
)

data class BackupManifest(
    val formatVersion: Int,
    val appId: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val createdUtc: String,
    val databases: Map<String, BackupDatabaseManifest>,
    val preferences: Map<String, BackupPrefsManifest>
)

data class SafetyFileInfo(
    val byteSize: Long,
    val sha256: String
)

data class SafetyManifest(
    val createdEpochMs: Long,
    val files: Map<String, SafetyFileInfo>
)

data class BackupSummary(
    val fileName: String,
    val createdUtc: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val diaryEntriesCount: Long,
    val workoutSessionsCount: Long,
    val workoutSetsCount: Long,
    val routinesCount: Long,
    val customFoodsCount: Long,
    val userDbVersion: Int,
    val customFoodsDbVersion: Int,
    val stagedValidationId: String
)

enum class PendingRestoreMode {
    RESTORE,
    UNDO
}

enum class StartupRestoreResult {
    RESTORED,
    UNDONE,
    RESTORED_AFTER_INTERRUPTION,
    ROLLED_BACK_ERROR,
    ROLLBACK_FAILED
}

enum class BackupErrorReason {
    INSUFFICIENT_STORAGE,
    DATABASE_BUSY,
    INVALID_FORMAT,
    WRONG_APP,
    NEWER_VERSION,
    CORRUPT_OR_TAMPERED,
    IO_ERROR,
    SAFETY_MISSING
}

class BackupRestoreException(
    val reason: BackupErrorReason,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

sealed class BackupProgress {
    data object CreatingSnapshot : BackupProgress()
    data class WritingArchive(val percent: Int) : BackupProgress()
    data object ReadingAndValidating : BackupProgress()
    data object CreatingSafetyCopy : BackupProgress()
    data object StagingRestore : BackupProgress()
    data object PreparingUndo : BackupProgress()
}

sealed class BackupOutcome {
    data object Idle : BackupOutcome()
    data class BackupSuccess(val fileName: String) : BackupOutcome()
    data class BackupCancelled(val cleanedUpPartialFile: Boolean) : BackupOutcome()
    data object UndoCopyCleared : BackupOutcome()
    data class Failure(
        val reason: BackupErrorReason,
        val detail: String? = null,
        val cause: Throwable? = null
    ) : BackupOutcome()
}
