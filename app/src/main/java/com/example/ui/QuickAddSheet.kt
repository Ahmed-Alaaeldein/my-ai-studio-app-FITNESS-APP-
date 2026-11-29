package com.example.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.example.R
import com.example.diary.domain.MealTimeMapper
import com.example.scanner.ui.BarcodeScanMode
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.navigation.Screen
import com.example.ui.theme.CardShape
import com.example.ui.theme.MinTouchTarget
import com.example.ui.theme.ScreenMaxWidth
import com.example.ui.theme.Spacing12
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing24
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing40
import com.example.ui.theme.Spacing8
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class QuickAddAction {
    LOG_FOOD,
    LOG_EXERCISE,
    LOG_WEIGHT,
    CREATE_CUSTOM_FOOD,
    START_ROUTINE,
    SCAN_BARCODE
}

data class QuickAddContext(
    val currentTime: LocalTime,
    val diaryEpochDay: Long,
    val workoutEpochDay: Long
)

data class QuickAddNavigationTarget(
    val route: String,
    val workoutsTabModeUpdate: WorkoutsTabMode? = null,
    val isFoodsAddMode: Boolean = false
)

object QuickAddNavigator {
    fun resolveContext(
        currentRoute: String?,
        activeDiaryEpochDay: Long,
        activeWorkoutEpochDay: Long,
        todayEpochDay: Long = LocalDate.now().toEpochDay(),
        currentTime: LocalTime = LocalTime.now()
    ): QuickAddContext {
        val isOnDiary = currentRoute == Screen.Diary.route
        val isOnWorkout = currentRoute?.startsWith("workout") == true &&
            currentRoute.startsWith("workouts") != true
        return QuickAddContext(
            currentTime = currentTime,
            diaryEpochDay = if (isOnDiary) activeDiaryEpochDay else todayEpochDay,
            workoutEpochDay = if (isOnWorkout) activeWorkoutEpochDay else todayEpochDay
        )
    }

    fun resolve(
        action: QuickAddAction,
        context: QuickAddContext
    ): QuickAddNavigationTarget {
        return when (action) {
            QuickAddAction.LOG_FOOD -> {
                val meal = MealTimeMapper.mealForTime(context.currentTime)
                QuickAddNavigationTarget(
                    route = Screen.Foods.createRoute(
                        meal = meal,
                        epochDay = context.diaryEpochDay
                    ),
                    isFoodsAddMode = true
                )
            }
            QuickAddAction.LOG_EXERCISE -> {
                QuickAddNavigationTarget(
                    route = Screen.WorkoutsPick.createRoute(context.workoutEpochDay)
                )
            }
            QuickAddAction.LOG_WEIGHT -> {
                QuickAddNavigationTarget(
                    route = Screen.WeightLog.route
                )
            }
            QuickAddAction.CREATE_CUSTOM_FOOD -> {
                QuickAddNavigationTarget(
                    route = Screen.CustomFoodNew.createRoute()
                )
            }
            QuickAddAction.START_ROUTINE -> {
                QuickAddNavigationTarget(
                    route = Screen.Routines.route,
                    workoutsTabModeUpdate = WorkoutsTabMode.ROUTINES
                )
            }
            QuickAddAction.SCAN_BARCODE -> {
                val meal = MealTimeMapper.mealForTime(context.currentTime)
                QuickAddNavigationTarget(
                    route = Screen.BarcodeScanner.createRoute(
                        mode = BarcodeScanMode.FIND_AND_LOG,
                        meal = meal,
                        epochDay = context.diaryEpochDay
                    )
                )
            }
        }
    }

    fun navigate(
        navController: NavController,
        action: QuickAddAction,
        context: QuickAddContext,
        onUpdateWorkoutsTabMode: (WorkoutsTabMode) -> Unit
    ) {
        val target = resolve(action, context)
        target.workoutsTabModeUpdate?.let(onUpdateWorkoutsTabMode)
        val backStackEntry = navController.currentBackStackEntry
        val currentRoute = backStackEntry?.destination?.route
        if (target.isFoodsAddMode) {
            navController.navigate(target.route) {
                if (currentRoute == Screen.Foods.route) {
                    popUpTo(Screen.Foods.route) { inclusive = true }
                }
            }
        } else if (target.route == Screen.Routines.route) {
            val (foodsMeal, foodsDay) = if (currentRoute == Screen.Foods.route) {
                FoodDiaryNavArgs.readFromBackStackEntry(backStackEntry)
            } else {
                null to null
            }
            val isLeavingFoodsAdd = foodsMeal != null || foodsDay != null
            val isFoodsSubScreen = currentRoute?.startsWith("food_detail") == true ||
                currentRoute == Screen.MyFoods.route ||
                currentRoute?.startsWith("custom_food") == true
            navController.navigate(target.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = !isLeavingFoodsAdd && !isFoodsSubScreen
                }
                launchSingleTop = true
                restoreState = true
            }
        } else {
            navController.navigate(target.route)
        }
    }
}

private data class QuickAddOptionUi(
    val action: QuickAddAction,
    @StringRes val titleRes: Int,
    val subtitle: String,
    @DrawableRes val iconRes: Int,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    context: QuickAddContext,
    onActionSelected: (QuickAddAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.testTag("quick_add_sheet")
    ) {
        QuickAddSheetContent(
            context = context,
            onActionSelected = onActionSelected
        )
    }
}

@Composable
fun QuickAddSheetContent(
    context: QuickAddContext,
    onActionSelected: (QuickAddAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val defaultMeal = MealTimeMapper.mealForTime(context.currentTime)
    val mealLabel = stringResource(defaultMeal.labelRes)
    val today = LocalDate.now()
    val dateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

    val diaryDateLabel = LocalDate.ofEpochDay(context.diaryEpochDay).let { date ->
        if (date == today) stringResource(R.string.label_quick_add_today) else date.format(dateFormatter)
    }
    val workoutDateLabel = LocalDate.ofEpochDay(context.workoutEpochDay).let { date ->
        if (date == today) stringResource(R.string.label_quick_add_today) else date.format(dateFormatter)
    }

    val options = listOf(
        QuickAddOptionUi(
            action = QuickAddAction.LOG_FOOD,
            titleRes = R.string.quick_add_log_food,
            subtitle = stringResource(R.string.quick_add_log_food_subtitle, mealLabel, diaryDateLabel),
            iconRes = R.drawable.ic_tab_foods,
            testTag = "quick_add_action_log_food"
        ),
        QuickAddOptionUi(
            action = QuickAddAction.LOG_EXERCISE,
            titleRes = R.string.quick_add_log_exercise,
            subtitle = stringResource(R.string.quick_add_log_exercise_subtitle, workoutDateLabel),
            iconRes = R.drawable.ic_tab_workouts,
            testTag = "quick_add_action_log_exercise"
        ),
        QuickAddOptionUi(
            action = QuickAddAction.CREATE_CUSTOM_FOOD,
            titleRes = R.string.quick_add_create_food,
            subtitle = stringResource(R.string.quick_add_create_food_subtitle),
            iconRes = R.drawable.ic_add,
            testTag = "quick_add_action_create_custom_food"
        ),
        QuickAddOptionUi(
            action = QuickAddAction.START_ROUTINE,
            titleRes = R.string.quick_add_start_routine,
            subtitle = stringResource(R.string.quick_add_start_routine_subtitle),
            iconRes = R.drawable.ic_star,
            testTag = "quick_add_action_start_routine"
        ),
        QuickAddOptionUi(
            action = QuickAddAction.SCAN_BARCODE,
            titleRes = R.string.quick_add_scan_barcode,
            subtitle = stringResource(R.string.quick_add_scan_barcode_subtitle),
            iconRes = R.drawable.ic_barcode_scanner,
            testTag = "quick_add_action_scan_barcode"
        ),
        QuickAddOptionUi(
            action = QuickAddAction.LOG_WEIGHT,
            titleRes = R.string.quick_add_log_weight,
            subtitle = stringResource(R.string.quick_add_log_weight_subtitle),
            iconRes = R.drawable.ic_tab_progress,
            testTag = "quick_add_action_log_weight"
        )
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = modifier
                .widthIn(max = ScreenMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = Spacing16)
                .padding(bottom = Spacing24)
                .testTag("quick_add_sheet_content"),
            verticalArrangement = Arrangement.spacedBy(Spacing8)
        ) {
            Text(
                text = stringResource(R.string.quick_add_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = Spacing4, vertical = Spacing4)
            )

            options.forEach { option ->
                Surface(
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTarget)
                        .clickable { onActionSelected(option.action) }
                        .testTag(option.testTag)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing12, vertical = Spacing12)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(Spacing40)
                        ) {
                            Icon(
                                painter = painterResource(option.iconRes),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(Spacing8)
                            )
                        }

                        Spacer(modifier = Modifier.width(Spacing12))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(option.titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(Spacing4))
                            Text(
                                text = option.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
