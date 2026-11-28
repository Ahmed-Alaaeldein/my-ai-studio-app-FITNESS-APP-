package com.example.export.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import com.example.export.domain.ExportAvailability
import com.example.export.domain.ExportDatasetType
import com.example.export.domain.ExportDatePreset
import com.example.export.domain.ExportDateRange
import com.example.export.domain.ExportProgress
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.Assert.assertFalse
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportScreenLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val baseDate = LocalDate.of(2026, 3, 30)

    private fun sampleState(
        preset: ExportDatePreset = ExportDatePreset.LAST_30_DAYS,
        nutritionCount: Int = 12,
        sessionCount: Int = 4,
        setCount: Int = 20
    ): ExportUiState {
        return ExportUiState(
            selectedPreset = preset,
            customStartDate = baseDate.minusDays(29),
            customEndDate = baseDate,
            effectiveRange = ExportDateRange(baseDate.minusDays(29), baseDate),
            availability = ExportAvailability(
                nutritionEntryCount = nutritionCount,
                workoutSessionCount = sessionCount,
                workoutSetCount = setCount,
                isLoading = false
            )
        )
    }

    private fun verifyScreenFitsAndTargets(
        width: Dp,
        height: Dp,
        fontScale: Float,
        state: ExportUiState = sampleState()
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = width, height = height)) {
                        ExportScreenContent(
                            uiState = state,
                            onNavigateBack = {},
                            onSelectPreset = {},
                            onCustomStartSelected = {},
                            onCustomEndSelected = {},
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val maxRight = width + 1.dp
        val interactiveTags = listOf(
            "export_back_button",
            "export_preset_today",
            "export_preset_last_7_days",
            "export_preset_last_30_days",
            "export_preset_all_time",
            "export_preset_custom",
            "export_nutrition_entries_button",
            "export_nutrition_daily_totals_button",
            "export_include_empty_days_row",
            "export_workout_sessions_button",
            "export_workout_sets_button"
        )
        for (tag in interactiveTags) {
            val bounds = composeRule.onNodeWithTag(tag)
                .performScrollTo()
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("$tag clipped right at ${width}x${height} ($fontScale): $bounds", bounds.right <= maxRight)
            assertTrue("$tag clipped left at ${width}x${height} ($fontScale): $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag touch height < 48dp: $bounds", (bounds.bottom - bounds.top) >= 47.dp)
        }
        composeRule.onNodeWithTag("export_nutrition_entries_button").assertIsEnabled()
        composeRule.onNodeWithTag("export_workout_sets_button").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 1 - w320dp-h800dp at fontScale 1_0 fits cleanly`() {
        verifyScreenFitsAndTargets(width = 320.dp, height = 800.dp, fontScale = 1.0f)
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 2 - w320dp-h800dp at fontScale 2_0 wraps and preserves 48dp targets`() {
        verifyScreenFitsAndTargets(width = 320.dp, height = 800.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 3 - w800dp-h360dp at fontScale 2_0 scrolls and fits cleanly`() {
        verifyScreenFitsAndTargets(width = 800.dp, height = 360.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun `case 4 - w915dp-h412dp at fontScale 2_0 scrolls and fits cleanly`() {
        verifyScreenFitsAndTargets(width = 915.dp, height = 412.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 5 - empty range disables export buttons, shows empty notice, and displays C6 targets note`() {
        val emptyState = sampleState(nutritionCount = 0, sessionCount = 0, setCount = 0)
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(width = 320.dp, height = 800.dp)) {
                    ExportScreenContent(
                        uiState = emptyState,
                        onNavigateBack = {},
                        onSelectPreset = {},
                        onCustomStartSelected = {},
                        onCustomEndSelected = {},
                        onIncludeEmptyDaysChanged = {},
                        onExportClick = {},
                        onCancelExport = {},
                        onDismissOutcome = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_empty_range_notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_nutrition_entries_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("export_nutrition_daily_totals_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("export_workout_sessions_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithTag("export_workout_sets_button").performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag("export_targets_note").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "Targets in daily totals reflect your current profile and nutrient targets applied to every day."
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 6 - custom range date picker dialog opens and stays usable at w800dp-h360dp`() = runBlocking {
        withTimeout(30_000) {
            var state by mutableStateOf(sampleState(preset = ExportDatePreset.CUSTOM))
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                        ExportScreenContent(
                            uiState = state,
                            onNavigateBack = {},
                            onSelectPreset = { preset -> state = state.copy(selectedPreset = preset) },
                            onCustomStartSelected = { start -> state = state.copy(customStartDate = start) },
                            onCustomEndSelected = { end -> state = state.copy(customEndDate = end) },
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("export_custom_start_button").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("export_date_picker_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("export_date_picker_confirm").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("export_date_picker_cancel").performScrollTo().performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun `case 7 - top-bar back during export shows dialog, Continue keeps export, Stop cancels and navigates`() {
        var navigatedBack = false
        var cancelledExport = false
        var state by mutableStateOf(
            sampleState().copy(
                activeProgress = ExportProgress(
                    datasetType = ExportDatasetType.NUTRITION_DAILY_TOTALS,
                    fileName = "nutrition_daily_totals_test.csv",
                    processedRows = 3,
                    totalEstimatedRows = 7
                )
            )
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    ExportScreenContent(
                        uiState = state,
                        onNavigateBack = { navigatedBack = true },
                        onSelectPreset = {},
                        onCustomStartSelected = {},
                        onCustomEndSelected = {},
                        onIncludeEmptyDaysChanged = {},
                        onExportClick = {},
                        onCancelExport = { cancelledExport = true },
                        onDismissOutcome = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_exit_dialog").assertIsDisplayed()
        assertFalse("Must not navigate back yet", navigatedBack)
        assertFalse("Must not cancel export yet", cancelledExport)

        composeRule.onNodeWithTag("export_exit_dialog_continue").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_exit_dialog").assertDoesNotExist()
        assertFalse(navigatedBack)
        assertFalse(cancelledExport)

        composeRule.onNodeWithTag("export_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_exit_dialog_stop").performClick()
        composeRule.waitForIdle()
        assertTrue("Must cancel export on stop", cancelledExport)
        assertTrue("Must navigate back on stop", navigatedBack)

        navigatedBack = false
        state = state.copy(activeProgress = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_exit_dialog").assertDoesNotExist()
        assertTrue("Must navigate back directly when not exporting", navigatedBack)
    }

    @Test
    fun `case 8 - system back during export triggers BackHandler and shows dialog (E2)`() {
        val dispatcher = OnBackPressedDispatcher()
        val dispatcherOwner = object : OnBackPressedDispatcherOwner {
            private val lifecycleRegistry = LifecycleRegistry(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
            override val onBackPressedDispatcher = dispatcher
            override val lifecycle: Lifecycle = lifecycleRegistry
        }

        val state = sampleState().copy(
            activeProgress = ExportProgress(
                datasetType = ExportDatasetType.NUTRITION_ENTRIES,
                fileName = "nutrition_entries_test.csv",
                processedRows = 1,
                totalEstimatedRows = 5
            )
        )

        composeRule.setContent {
            CompositionLocalProvider(
                LocalOnBackPressedDispatcherOwner provides dispatcherOwner
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                        ExportScreenContent(
                            uiState = state,
                            onNavigateBack = {},
                            onSelectPreset = {},
                            onCustomStartSelected = {},
                            onCustomEndSelected = {},
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        dispatcher.onBackPressed()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_exit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("export_exit_dialog_continue").assertIsDisplayed()
        composeRule.onNodeWithTag("export_exit_dialog_stop").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 9a - exit confirm dialog fits w320dp-h800dp at fontScale 2_0`() {
        verifyExitDialogLayout(width = 320.dp, height = 800.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 9b - exit confirm dialog fits w800dp-h360dp at fontScale 2_0`() {
        verifyExitDialogLayout(width = 800.dp, height = 360.dp, fontScale = 2.0f)
    }

    private fun verifyExitDialogLayout(width: Dp, height: Dp, fontScale: Float) {
        val state = sampleState().copy(
            activeProgress = ExportProgress(
                datasetType = ExportDatasetType.WORKOUT_SETS,
                fileName = "workout_sets.csv",
                processedRows = 2,
                totalEstimatedRows = 10
            )
        )
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = width, height = height)) {
                        ExportScreenContent(
                            uiState = state,
                            onNavigateBack = {},
                            onSelectPreset = {},
                            onCustomStartSelected = {},
                            onCustomEndSelected = {},
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_back_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_exit_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Stop export?").assertIsDisplayed()
        composeRule.onNodeWithText("Stop the export and delete the partial file?").assertIsDisplayed()

        val maxRight = width + 1.dp
        for (tag in listOf("export_exit_dialog_continue", "export_exit_dialog_stop")) {
            val bounds = composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("$tag clipped right at ${width}x${height} ($fontScale): $bounds", bounds.right <= maxRight)
            assertTrue("$tag clipped left at ${width}x${height} ($fontScale): $bounds", bounds.left >= (-1).dp)
            assertTrue("$tag touch height < 48dp: $bounds", (bounds.bottom - bounds.top) >= 47.dp)
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `case 10 - pdf card enabled with data and disabled with hint when both datasets empty`() {
        var state by mutableStateOf(sampleState(nutritionCount = 0, sessionCount = 0, setCount = 0))
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    ExportScreenContent(
                        uiState = state,
                        onNavigateBack = {},
                        onSelectPreset = {},
                        onCustomStartSelected = {},
                        onCustomEndSelected = {},
                        onIncludeEmptyDaysChanged = {},
                        onExportClick = {},
                        onCancelExport = {},
                        onDismissOutcome = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_pdf_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_pdf_button").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Log nutrition entries or workouts in this range to create a PDF report.")
            .performScrollTo()
            .assertIsDisplayed()

        // Only workouts present -> PDF button enabled
        state = sampleState(nutritionCount = 0, sessionCount = 2, setCount = 6)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_pdf_button").performScrollTo().assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp")
    fun `case 11a - pdf card fits w320dp-h800dp at fontScale 1_0 and 2_0 with 48dp touch target`() {
        var fontScaleState by mutableStateOf(1.0f)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScaleState)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = 320.dp, height = 800.dp)) {
                        ExportScreenContent(
                            uiState = sampleState(),
                            onNavigateBack = {},
                            onSelectPreset = {},
                            onCustomStartSelected = {},
                            onCustomEndSelected = {},
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertPdfCardAndButtonBounds(width = 320.dp)

        fontScaleState = 2.0f
        composeRule.waitForIdle()
        assertPdfCardAndButtonBounds(width = 320.dp)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun `case 11b - pdf card fits w800dp-h360dp at fontScale 2_0 with 48dp touch target`() {
        verifyPdfCardFits(width = 800.dp, height = 360.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun `case 11c - pdf card fits w915dp-h412dp at fontScale 2_0 with 48dp touch target`() {
        verifyPdfCardFits(width = 915.dp, height = 412.dp, fontScale = 2.0f)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `case 12 - back press during active PDF export shows exit confirm dialog`() {
        val state = sampleState().copy(
            activeProgress = ExportProgress(
                datasetType = ExportDatasetType.PRINTABLE_PDF_REPORT,
                fileName = "fitness_report.pdf",
                processedRows = 1,
                totalEstimatedRows = 3
            )
        )
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    ExportScreenContent(
                        uiState = state,
                        onNavigateBack = {},
                        onSelectPreset = {},
                        onCustomStartSelected = {},
                        onCustomEndSelected = {},
                        onIncludeEmptyDaysChanged = {},
                        onExportClick = {},
                        onCancelExport = {},
                        onDismissOutcome = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Page 1 of 3").assertIsDisplayed()
        composeRule.onNodeWithTag("export_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("export_exit_dialog").assertIsDisplayed()
    }

    private fun verifyPdfCardFits(width: Dp, height: Dp, fontScale: Float) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.size(width = width, height = height)) {
                        ExportScreenContent(
                            uiState = sampleState(),
                            onNavigateBack = {},
                            onSelectPreset = {},
                            onCustomStartSelected = {},
                            onCustomEndSelected = {},
                            onIncludeEmptyDaysChanged = {},
                            onExportClick = {},
                            onCancelExport = {},
                            onDismissOutcome = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertPdfCardAndButtonBounds(width = width)
    }

    private fun assertPdfCardAndButtonBounds(width: Dp) {
        val maxRight = width + 1.dp
        val cardBounds = composeRule.onNodeWithTag("export_pdf_card")
            .performScrollTo()
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue("pdf card clipped right: $cardBounds", cardBounds.right <= maxRight)
        assertTrue("pdf card clipped left: $cardBounds", cardBounds.left >= (-1).dp)

        val btnBounds = composeRule.onNodeWithTag("export_pdf_button")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .getUnclippedBoundsInRoot()
        assertTrue("pdf button clipped right: $btnBounds", btnBounds.right <= maxRight)
        assertTrue("pdf button clipped left: $btnBounds", btnBounds.left >= (-1).dp)
        assertTrue("pdf button height < 48dp: $btnBounds", (btnBounds.bottom - btnBounds.top) >= 47.dp)
    }
}
