package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.example.R
import com.example.settings.data.WorkoutsTabMode
import com.example.ui.navigation.FoodDiaryNavArgs
import com.example.ui.navigation.Screen
import com.example.ui.theme.NavigationBarElevation
import com.example.ui.theme.Spacing16
import com.example.ui.theme.Spacing4
import com.example.ui.theme.Spacing56
import java.time.LocalDate

private data class BottomNavRouteFlags(
    val isOnFoodsTab: Boolean,
    val isOnFoodsAddMode: Boolean,
    val isOnFoodsSection: Boolean,
    val isOnDiarySubScreen: Boolean,
    val isOnExerciseDetailOrPick: Boolean,
    val isOnWorkoutsSection: Boolean
)

private fun inspectBottomNavFlags(
    currentDestination: NavDestination?,
    navBackStackEntry: NavBackStackEntry?
): BottomNavRouteFlags {
    val currentRoute = currentDestination?.route
    val isOnFoodsTab = currentRoute == Screen.Foods.route
    val (currentFoodsMeal, currentFoodsEpochDay) = if (isOnFoodsTab) {
        FoodDiaryNavArgs.readFromBackStackEntry(navBackStackEntry)
    } else {
        null to null
    }
    val isOnFoodsAddMode = currentFoodsMeal != null || currentFoodsEpochDay != null
    val isOnFoodsSection = currentRoute?.startsWith("food_detail") == true ||
        currentRoute == Screen.MyFoods.route ||
        currentRoute?.startsWith("custom_food") == true

    val isOnSettings = currentRoute == Screen.Settings.route
    val isOnProfile = currentRoute == Screen.Profile.route
    val isOnDayReport = currentRoute?.startsWith("day_report") == true
    val isOnTargets = currentRoute == Screen.Targets.route

    val isOnExerciseDetail = currentRoute?.startsWith("exercise/") == true
    val isOnWorkoutScreen = currentRoute?.startsWith("workout") == true
    val isOnWorkoutsPick = currentRoute?.startsWith("workouts_pick") == true
    val isOnRoutines = currentRoute == Screen.Routines.route ||
        currentRoute?.startsWith("routine_editor") == true ||
        currentRoute?.startsWith("workouts_pick_routine") == true
    val isOnWorkoutsSection = currentRoute?.startsWith("workouts") == true ||
        isOnExerciseDetail || isOnWorkoutScreen || isOnWorkoutsPick || isOnRoutines

    return BottomNavRouteFlags(
        isOnFoodsTab = isOnFoodsTab,
        isOnFoodsAddMode = isOnFoodsAddMode,
        isOnFoodsSection = isOnFoodsSection,
        isOnDiarySubScreen = isOnSettings || isOnProfile || isOnDayReport || isOnTargets,
        isOnExerciseDetailOrPick = isOnExerciseDetail || isOnWorkoutsPick ||
            currentRoute?.startsWith("workouts_pick_routine") == true,
        isOnWorkoutsSection = isOnWorkoutsSection
    )
}

fun navigateOnBottomTabSelected(
    navController: NavController,
    screen: Screen,
    selected: Boolean,
    currentDestination: NavDestination?,
    navBackStackEntry: NavBackStackEntry?,
    workoutsTabMode: WorkoutsTabMode
) {
    val flags = inspectBottomNavFlags(currentDestination, navBackStackEntry)
    val shouldSaveOutgoingState = !flags.isOnFoodsAddMode && !flags.isOnFoodsSection

    when {
        // Returning to Foods from a Foods sub-screen keeps existing search & scroll via popBackStack
        screen == Screen.Foods && flags.isOnFoodsSection -> {
            val popped = navController.popBackStack(Screen.Foods.route, inclusive = false)
            if (!popped) {
                navController.navigate(Screen.Foods.createRoute()) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        // Tapping Foods tab while Foods is open in add mode opens plain Foods cleanly
        screen == Screen.Foods && flags.isOnFoodsTab && flags.isOnFoodsAddMode -> {
            navController.navigate(Screen.Foods.createRoute()) {
                popUpTo(Screen.Foods.route) { inclusive = true }
                launchSingleTop = true
            }
        }
        screen == Screen.Diary && flags.isOnDiarySubScreen -> {
            navController.popBackStack(Screen.Diary.route, inclusive = false)
        }
        screen == Screen.Workouts && flags.isOnExerciseDetailOrPick -> {
            navController.popBackStack()
        }
        !selected -> {
            val diagToTab = if (com.example.settings.ui.TabSwitchDiagnosticsTracker.isEnabled) {
                val fromTab = com.example.settings.ui.TabSwitchDiagnosticsTracker.resolveMainTabName(currentDestination?.route)
                val toTab = com.example.settings.ui.TabSwitchDiagnosticsTracker.resolveMainTabName(screen.route)
                if (fromTab != null && toTab != null && fromTab != toTab) {
                    com.example.settings.ui.TabSwitchDiagnosticsTracker.onTabTap(fromTab, toTab)
                    toTab
                } else {
                    null
                }
            } else {
                null
            }
            val targetRoute = when {
                screen == Screen.Foods -> Screen.Foods.createRoute()
                screen == Screen.Workouts && workoutsTabMode == WorkoutsTabMode.WORKOUT -> {
                    Screen.Workout.createRoute(LocalDate.now().toEpochDay())
                }
                screen == Screen.Workouts && workoutsTabMode == WorkoutsTabMode.ROUTINES -> {
                    Screen.Routines.route
                }
                else -> screen.route
            }
            navController.navigate(targetRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = shouldSaveOutgoingState
                }
                launchSingleTop = true
                restoreState = true
            }
            if (diagToTab != null) {
                com.example.settings.ui.TabSwitchDiagnosticsTracker.onNavigateReturned(diagToTab)
            }
        }
    }
}

internal fun isNavDestinationSelected(
    screen: Screen,
    currentDestination: NavDestination?,
    navBackStackEntry: NavBackStackEntry?
): Boolean {
    val flags = inspectBottomNavFlags(currentDestination, navBackStackEntry)
    return when (screen) {
        Screen.Foods -> currentDestination?.hierarchy?.any { it.route == screen.route } == true || flags.isOnFoodsSection
        Screen.Diary -> currentDestination?.hierarchy?.any { it.route == screen.route } == true || flags.isOnDiarySubScreen
        Screen.Workouts -> currentDestination?.hierarchy?.any { it.route == screen.route } == true || flags.isOnWorkoutsSection
        else -> currentDestination?.hierarchy?.any { it.route == screen.route } == true
    }
}

@Composable
fun MainBottomBar(
    navController: NavController,
    currentDestination: NavDestination?,
    navBackStackEntry: NavBackStackEntry?,
    workoutsTabModeProvider: () -> WorkoutsTabMode,
    onQuickAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val leftItems = listOf(Screen.Diary, Screen.Foods)
    val rightItems = listOf(Screen.Workouts, Screen.Progress)

    fun isItemSelected(screen: Screen): Boolean =
        isNavDestinationSelected(screen, currentDestination, navBackStackEntry)

    // The 16.dp top crown padding sits directly inside bottomBar's measured Box height
    // so Scaffold innerPadding clears the raised Add button on every screen automatically.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("bottom_navigation_container")
    ) {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = NavigationBarElevation,
            windowInsets = NavigationBarDefaults.windowInsets,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing16)
                .testTag("bottom_navigation_bar")
        ) {
            leftItems.forEach { screen ->
                val selected = isItemSelected(screen)
                NavigationBarItem(
                    selected = selected,
                    onClick = {
                        navigateOnBottomTabSelected(
                            navController = navController,
                            screen = screen,
                            selected = selected,
                            currentDestination = currentDestination,
                            navBackStackEntry = navBackStackEntry,
                            workoutsTabMode = workoutsTabModeProvider()
                        )
                    },
                    icon = {
                        Icon(
                            painter = painterResource(screen.iconResId),
                            contentDescription = stringResource(screen.tabLabelResId)
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(screen.tabLabelResId),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag(screen.testTag)
                )
            }

            // Center slot spacer matching NavigationBarItem weight so left/right tabs align evenly.
            Spacer(modifier = Modifier.weight(1f))

            rightItems.forEach { screen ->
                val selected = isItemSelected(screen)
                NavigationBarItem(
                    selected = selected,
                    onClick = {
                        navigateOnBottomTabSelected(
                            navController = navController,
                            screen = screen,
                            selected = selected,
                            currentDestination = currentDestination,
                            navBackStackEntry = navBackStackEntry,
                            workoutsTabMode = workoutsTabModeProvider()
                        )
                    },
                    icon = {
                        Icon(
                            painter = painterResource(screen.iconResId),
                            contentDescription = stringResource(screen.tabLabelResId)
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(screen.tabLabelResId),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier.testTag(screen.testTag)
                )
            }
        }

        FloatingActionButton(
            onClick = onQuickAddClick,
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = Spacing4,
                pressedElevation = Spacing4
            ),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(Spacing56)
                .testTag("bottom_bar_add_button")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = stringResource(R.string.action_quick_add)
            )
        }
    }
}
