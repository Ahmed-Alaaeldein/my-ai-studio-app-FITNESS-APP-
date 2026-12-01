package com.example.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavBackStackEntry
import com.example.R
import com.example.diary.data.MealType
import java.time.LocalDate

object FoodDiaryNavArgs {
    const val ARG_MEAL = "meal"
    const val ARG_EPOCH_DAY = "epochDay"
    const val ARG_AMOUNT = "amount"
    const val ARG_UNIT = "unit"
    const val NO_EPOCH_DAY = Long.MIN_VALUE

    fun parseMeal(raw: String?): MealType? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return null
        return MealType.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
    }

    fun parseEpochDay(raw: Any?): LocalDate? {
        val epochDay = when (raw) {
            is Long -> if (raw == NO_EPOCH_DAY) null else raw
            is Int -> raw.toLong()
            is String -> {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || (trimmed.startsWith("{") && trimmed.endsWith("}"))) {
                    null
                } else {
                    trimmed.toLongOrNull()?.takeIf { it != NO_EPOCH_DAY }
                }
            }
            else -> null
        } ?: return null
        return runCatching { LocalDate.ofEpochDay(epochDay) }.getOrNull()
    }

    fun parseAmount(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return null
        return trimmed.toDoubleOrNull()
    }

    fun parseUnit(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return null
        return try {
            android.net.Uri.decode(trimmed)
        } catch (_: Exception) {
            trimmed
        }
    }

    fun readFromSavedStateHandle(savedStateHandle: SavedStateHandle): Pair<MealType?, LocalDate?> {
        val meal = parseMeal(savedStateHandle.get<String>(ARG_MEAL))
        val epochDayRaw: Any? = savedStateHandle.get<Any?>(ARG_EPOCH_DAY)
        return meal to parseEpochDay(epochDayRaw)
    }

    fun readPrefillServing(savedStateHandle: SavedStateHandle): Pair<Double?, String?> {
        val amount = parseAmount(savedStateHandle.get<String>(ARG_AMOUNT))
        val unit = parseUnit(savedStateHandle.get<String>(ARG_UNIT))
        return amount to unit
    }

    fun readFromBackStackEntry(backStackEntry: NavBackStackEntry?): Pair<MealType?, Long?> {
        val args = backStackEntry?.arguments ?: return null to null
        val meal = parseMeal(args.getString(ARG_MEAL))
        val rawEpochDay = if (args.containsKey(ARG_EPOCH_DAY)) {
            args.getLong(ARG_EPOCH_DAY, NO_EPOCH_DAY).takeIf { it != NO_EPOCH_DAY }
        } else {
            null
        }
        return meal to rawEpochDay
    }

    fun appendQueryArgs(baseRoute: String, meal: MealType?, epochDay: Long?): String {
        val params = buildList {
            if (meal != null) add("$ARG_MEAL=${meal.name}")
            if (epochDay != null) add("$ARG_EPOCH_DAY=$epochDay")
        }
        return if (params.isEmpty()) baseRoute else "$baseRoute?${params.joinToString("&")}"
    }
}

sealed class Screen(
    val route: String,
    @StringRes val titleResId: Int,
    @StringRes val tabLabelResId: Int,
    @DrawableRes val iconResId: Int,
    val testTag: String
) {
    object Diary : Screen(
        route = "diary",
        titleResId = R.string.title_diary,
        tabLabelResId = R.string.tab_diary,
        iconResId = R.drawable.ic_tab_diary,
        testTag = "tab_diary"
    )

    object Foods : Screen(
        route = "foods?meal={meal}&epochDay={epochDay}",
        titleResId = R.string.title_foods,
        tabLabelResId = R.string.tab_foods,
        iconResId = R.drawable.ic_tab_foods,
        testTag = "tab_foods"
    ) {
        const val BASE_ROUTE = "foods"
        fun createRoute(meal: MealType? = null, epochDay: Long? = null): String =
            FoodDiaryNavArgs.appendQueryArgs(BASE_ROUTE, meal, epochDay)
    }

    object Workouts : Screen(
        route = "workouts",
        titleResId = R.string.title_workouts,
        tabLabelResId = R.string.tab_workouts,
        iconResId = R.drawable.ic_tab_workouts,
        testTag = "tab_workouts"
    )

    object Progress : Screen(
        route = "progress",
        titleResId = R.string.title_progress,
        tabLabelResId = R.string.tab_progress,
        iconResId = R.drawable.ic_tab_progress,
        testTag = "tab_progress"
    )

    object FoodDetail {
        const val route = "food_detail/{foodId}?meal={meal}&epochDay={epochDay}"
        const val routeWithPrefill = "food_detail/{foodId}/prefill?meal={meal}&epochDay={epochDay}&amount={amount}&unit={unit}"
        fun createRoute(
            foodId: String,
            meal: MealType? = null,
            epochDay: Long? = null,
            amount: Double? = null,
            unit: String? = null
        ): String {
            val encodedFoodId = java.net.URLEncoder.encode(foodId, "UTF-8")
            val hasPrefill = amount != null || !unit.isNullOrBlank()
            val params = buildList {
                if (meal != null) add("${FoodDiaryNavArgs.ARG_MEAL}=${meal.name}")
                if (epochDay != null) add("${FoodDiaryNavArgs.ARG_EPOCH_DAY}=$epochDay")
                if (amount != null) {
                    val amountStr = String.format(java.util.Locale.ROOT, "%.4f", amount).trimEnd('0').trimEnd('.')
                    add("${FoodDiaryNavArgs.ARG_AMOUNT}=$amountStr")
                }
                if (!unit.isNullOrBlank()) {
                    add("${FoodDiaryNavArgs.ARG_UNIT}=${android.net.Uri.encode(unit)}")
                }
            }
            val basePath = if (hasPrefill) "food_detail/$encodedFoodId/prefill" else "food_detail/$encodedFoodId"
            return if (params.isEmpty()) basePath else "$basePath?${params.joinToString("&")}"
        }
    }

    object MyFoods {
        const val route = "my_foods"
    }

    object CustomFoodNew {
        const val route = "custom_food/new?sourceFoodId={sourceFoodId}&barcode={barcode}"
        fun createRoute(sourceFoodId: String? = null, barcode: String? = null): String {
            val params = buildList {
                if (!sourceFoodId.isNullOrBlank()) {
                    add("sourceFoodId=${java.net.URLEncoder.encode(sourceFoodId, "UTF-8")}")
                }
                if (!barcode.isNullOrBlank()) {
                    add("barcode=${java.net.URLEncoder.encode(barcode, "UTF-8")}")
                }
            }
            return if (params.isEmpty()) "custom_food/new" else "custom_food/new?${params.joinToString("&")}"
        }
    }

    object CustomFoodEdit {
        const val route = "custom_food/edit/{foodId}"
        fun createRoute(foodId: String): String = "custom_food/edit/${java.net.URLEncoder.encode(foodId, "UTF-8")}"
    }

    object RecipeEditor {
        const val route = "recipe_editor?foodId={foodId}"
        fun createRoute(foodId: String? = null): String {
            return if (!foodId.isNullOrBlank()) {
                "recipe_editor?foodId=${java.net.URLEncoder.encode(foodId, "UTF-8")}"
            } else {
                "recipe_editor"
            }
        }
    }

    object Settings {
        const val route = "settings"
    }

    object Profile {
        const val route = "profile"
    }

    object DayReport {
        const val route = "day_report/{epochDay}"
        fun createRoute(epochDay: Long) = "day_report/$epochDay"
    }

    object InitialSetup {
        const val route = "initial_setup"
    }

    object Targets {
        const val route = "targets"
    }

    object ExerciseDetail {
        const val route = "exercise/{key}"
        fun createRoute(key: String): String = "exercise/${java.net.URLEncoder.encode(key, "UTF-8")}"
    }

    object Workout {
        const val route = "workout/{epochDay}"
        fun createRoute(epochDay: Long): String = "workout/$epochDay"
    }

    object WorkoutsPick {
        const val route = "workouts_pick/{epochDay}"
        fun createRoute(epochDay: Long): String = "workouts_pick/$epochDay"
    }

    object Routines {
        const val route = "routines"
    }

    object RoutineEditor {
        const val route = "routine_editor/{routineId}"
        fun createRoute(routineId: Long): String = "routine_editor/$routineId"
    }

    object WorkoutsPickRoutine {
        const val route = "workouts_pick_routine/{routineId}"
        fun createRoute(routineId: Long): String = "workouts_pick_routine/$routineId"
    }

    object BarcodeScanner {
        const val BASE_ROUTE = "barcode_scanner"
        const val route = "barcode_scanner?mode={mode}&meal={meal}&epochDay={epochDay}"
        fun createRoute(
            mode: com.example.scanner.ui.BarcodeScanMode = com.example.scanner.ui.BarcodeScanMode.FIND_AND_LOG,
            meal: MealType? = null,
            epochDay: Long? = null
        ): String {
            val params = buildList {
                add("${com.example.scanner.ui.BarcodeScannerViewModel.ARG_MODE}=${mode.name}")
                if (meal != null) add("${FoodDiaryNavArgs.ARG_MEAL}=${meal.name}")
                if (epochDay != null) add("${FoodDiaryNavArgs.ARG_EPOCH_DAY}=$epochDay")
            }
            return "$BASE_ROUTE?${params.joinToString("&")}"
        }
    }

    object Licenses {
        const val route = "licenses"
    }

    object Muscle3dLab {
        const val route = "muscle_3d_lab"
    }

    object ExportData {
        const val route = "export_data"
    }

    object BackupRestore {
        const val route = "backup_restore"
    }

    object HealthConnect {
        const val route = "health_connect"
    }

    object Diagnostics {
        const val route = "diagnostics"
    }

    object WeightLog {
        const val route = "weight_log"
    }

    object NutritionTrends {
        const val route = "nutrition_trends"
    }

    companion object {
        val items = listOf(Diary, Foods, Workouts, Progress)
    }
}
