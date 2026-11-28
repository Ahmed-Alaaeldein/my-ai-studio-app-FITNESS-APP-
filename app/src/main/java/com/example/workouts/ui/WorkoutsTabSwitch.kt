package com.example.workouts.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.R
import com.example.settings.data.WorkoutsTabMode

@Composable
fun WorkoutsTabSwitch(
    currentTab: WorkoutsTabMode,
    onTabSelected: (WorkoutsTabMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = when (currentTab) {
        WorkoutsTabMode.LIBRARY -> 0
        WorkoutsTabMode.WORKOUT -> 1
        WorkoutsTabMode.ROUTINES -> 2
    }

    TabRow(
        selectedTabIndex = selectedIndex,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = modifier.testTag("workouts_tab_switch")
    ) {
        Tab(
            selected = currentTab == WorkoutsTabMode.LIBRARY,
            onClick = { onTabSelected(WorkoutsTabMode.LIBRARY) },
            text = { Text(stringResource(R.string.tab_mode_library)) },
            modifier = Modifier.testTag("tab_mode_library")
        )
        Tab(
            selected = currentTab == WorkoutsTabMode.WORKOUT,
            onClick = { onTabSelected(WorkoutsTabMode.WORKOUT) },
            text = { Text(stringResource(R.string.tab_mode_workout)) },
            modifier = Modifier.testTag("tab_mode_workout")
        )
        Tab(
            selected = currentTab == WorkoutsTabMode.ROUTINES,
            onClick = { onTabSelected(WorkoutsTabMode.ROUTINES) },
            text = { Text(stringResource(R.string.tab_mode_routines)) },
            modifier = Modifier.testTag("tab_mode_routines")
        )
    }
}
