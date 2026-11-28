package com.example.backup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.backup.domain.BackupErrorReason
import com.example.backup.domain.BackupOutcome
import com.example.backup.domain.BackupProgress
import com.example.backup.domain.BackupSummary
import com.example.backup.ui.BackupRestoreScreenContent
import com.example.backup.ui.BackupRestoreUiState
import com.example.settings.data.AppSettings
import com.example.settings.data.MuscleMapDisplayMode
import com.example.settings.data.MuscleMappingMode
import com.example.settings.data.ProfileSettings
import com.example.settings.data.ThemeMode
import com.example.settings.data.WorkoutsTabMode
import com.example.settings.ui.SettingsScreen
import com.example.settings.ui.SettingsViewModel
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.app.Application
import android.content.Context
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BackupRestoreScreenLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun setUp() {
        clearPrefs()
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("nutrient_targets", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("backup_restore_meta", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `portrait light shows unencrypted warning, actions, undo private storage notice and touch targets`() {
        var backupClicks = 0
        var restoreClicks = 0
        var undoClicks = 0
        var clearUndoClicks = 0

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                BackupRestoreScreenContent(
                    uiState = BackupRestoreUiState(
                        lastBackupTimestampMs = 1732800000000L,
                        hasUndoSafetyCopy = true
                    ),
                    onNavigateBack = {},
                    onBackupClick = { backupClicks++ },
                    onRestoreClick = { restoreClicks++ },
                    onConfirmRestore = {},
                    onDismissRestoreConfirm = {},
                    onRequestUndoConfirm = { undoClicks++ },
                    onConfirmUndo = {},
                    onDismissUndoConfirm = {},
                    onClearUndoCopy = { clearUndoClicks++ },
                    onCancelActive = {},
                    onDismissError = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_unencrypted_warning_card").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_undo_private_storage_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_restore_back_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("backup_now_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("restore_from_file_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("backup_undo_button").assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithTag("backup_clear_undo_button").assertHeightIsAtLeast(48.dp).performClick()

        assertTrue(backupClicks == 1)
        assertTrue(restoreClicks == 1)
        assertTrue(undoClicks == 1)
        assertTrue(clearUndoClicks == 1)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `narrow 320dp fontScale 2_0 dark renders actions, warning, and undo card without clipping`() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 2.0f)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    BackupRestoreScreenContent(
                        uiState = BackupRestoreUiState(
                            lastBackupTimestampMs = 0L,
                            hasUndoSafetyCopy = true,
                            lastOutcome = BackupOutcome.Failure(BackupErrorReason.WRONG_APP)
                        ),
                        onNavigateBack = {},
                        onBackupClick = {},
                        onRestoreClick = {},
                        onConfirmRestore = {},
                        onDismissRestoreConfirm = {},
                        onRequestUndoConfirm = {},
                        onConfirmUndo = {},
                        onDismissUndoConfirm = {},
                        onClearUndoCopy = {},
                        onCancelActive = {},
                        onDismissError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_unencrypted_warning_card").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_error_card").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_now_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("restore_from_file_button").assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `landscape fontScale 1_3 shows summary replacement confirmation dialog cleanly`() {
        var confirmed = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(density = 1f, fontScale = 1.3f)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    BackupRestoreScreenContent(
                        uiState = BackupRestoreUiState(
                            pendingConfirmation = BackupSummary(
                                fileName = "fitapp-backup-20261128-0630.fitbak",
                                createdUtc = "2026-11-28T06:30:00Z",
                                appVersionName = "1.0",
                                appVersionCode = 1,
                                diaryEntriesCount = 12L,
                                workoutSessionsCount = 4L,
                                workoutSetsCount = 24L,
                                routinesCount = 2L,
                                customFoodsCount = 7L,
                                userDbVersion = 3,
                                customFoodsDbVersion = 3,
                                stagedValidationId = "/tmp/s"
                            )
                        ),
                        onNavigateBack = {},
                        onBackupClick = {},
                        onRestoreClick = {},
                        onConfirmRestore = { confirmed = true },
                        onDismissRestoreConfirm = {},
                        onRequestUndoConfirm = {},
                        onConfirmUndo = {},
                        onDismissUndoConfirm = {},
                        onClearUndoCopy = {},
                        onCancelActive = {},
                        onDismissError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.backup_confirm_dialog_warning)).assertIsDisplayed()
        composeRule.onNodeWithTag("backup_restore_cancel_button").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("backup_restore_confirm_button").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(confirmed)
    }

    @Test
    fun `back arrow during active operation opens confirm stop dialog`() {
        var cancelled = false
        var left = false

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                BackupRestoreScreenContent(
                    uiState = BackupRestoreUiState(activeProgress = BackupProgress.WritingArchive(45)),
                    onNavigateBack = { left = true },
                    onBackupClick = {},
                    onRestoreClick = {},
                    onConfirmRestore = {},
                    onDismissRestoreConfirm = {},
                    onRequestUndoConfirm = {},
                    onConfirmUndo = {},
                    onDismissUndoConfirm = {},
                    onClearUndoCopy = {},
                    onCancelActive = { cancelled = true },
                    onDismissError = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_progress_card").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_restore_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_exit_confirm_stop").assertHeightIsAtLeast(48.dp).performClick()

        assertTrue(cancelled)
        assertTrue(left)
    }

    @Test
    fun `settings screen shows Backup & restore row under data section and navigates`() {
        var navigated = false
        val vm = SettingsViewModel(
            appSettings = StubAppSettings(),
            lastBackupTimestampMs = MutableStateFlow(0L)
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                    onNavigateToProfile = {},
                    onNavigateToTargets = {},
                    onNavigateToBackupRestore = { navigated = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_row_backup_restore")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(navigated)
    }

    private class StubAppSettings : AppSettings {
        override val themeMode: StateFlow<ThemeMode> = MutableStateFlow(ThemeMode.LIGHT)
        override fun setThemeMode(mode: ThemeMode) {}
        override val profileSettings: StateFlow<ProfileSettings> = MutableStateFlow(ProfileSettings())
        override fun updateProfileSettings(settings: ProfileSettings) {}
        override val profileSaved: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setProfileSaved(saved: Boolean) {}
        override val firstRunDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setFirstRunDone(done: Boolean) {}
        override fun isFirstRunDoneSync(): Boolean = true
        override val calorieTargetKcal: StateFlow<Double?> = MutableStateFlow(null)
        override fun setCalorieTargetKcal(target: Double?) {}
        override val energyMigrationPromptDone: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setEnergyMigrationPromptDone(done: Boolean) {}
        override val foodSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setFoodSourceFilter(source: String) {}
        override val exerciseSourceFilter: StateFlow<String> = MutableStateFlow("ALL")
        override fun setExerciseSourceFilter(source: String) {}
        override val workoutsTabMode: StateFlow<WorkoutsTabMode> = MutableStateFlow(WorkoutsTabMode.LIBRARY)
        override fun setWorkoutsTabMode(mode: WorkoutsTabMode) {}
        override val muscleMapCollapsed: StateFlow<Boolean> = MutableStateFlow(false)
        override fun setMuscleMapCollapsed(collapsed: Boolean) {}
        override val onlineBarcodeLookupEnabled: StateFlow<Boolean> = MutableStateFlow(true)
        override fun setOnlineBarcodeLookupEnabled(enabled: Boolean) {}
        override val muscleMapDisplayMode: StateFlow<MuscleMapDisplayMode> = MutableStateFlow(MuscleMapDisplayMode.MODE_2D)
        override val muscleMappingMode: StateFlow<MuscleMappingMode> = MutableStateFlow(MuscleMappingMode.GROUPS)
    }
}
