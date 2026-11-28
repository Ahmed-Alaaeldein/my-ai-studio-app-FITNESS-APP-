package com.example.scanner.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import com.example.customfoods.domain.ManualBarcodeError
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.diary.data.MealType
import com.example.foods.data.FoodEntity
import com.example.scanner.domain.BarcodeResolver
import com.example.settings.data.ThemeMode
import com.example.ui.theme.WorkoutFitnessTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BarcodeScannerViewModelAndUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class FakeBarcodeResolver(
        private val foodsByBarcode: Map<String, FoodEntity>
    ) : BarcodeResolver {
        var callCount = 0
            private set
        val queriedBarcodes = mutableListOf<String>()

        override suspend fun resolve(normalizedBarcode: String): FoodEntity? {
            callCount++
            queriedBarcodes.add(normalizedBarcode)
            return foodsByBarcode[normalizedBarcode]
        }
    }

    @Test
    fun `scanner resolves known food through BarcodeResolver and latches single result until scan again`() {
        val fakeFood = FoodEntity(
            id = "CUSTOM:oats-1",
            description = "Scottish Rolled Oats",
            category = "Custom",
            source = "CUSTOM"
        )
        val fakeResolver = FakeBarcodeResolver(
            mapOf("0036000291452" to fakeFood)
        )
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name,
                    "meal" to MealType.BREAKFAST.name,
                    "epochDay" to 20750L
                )
            ),
            barcodeResolver = fakeResolver
        )
        vm.syncInitialPermission(true)

        // Camera detection requires 2 consecutive frames within 1.5s, and valid check digits;
        // once confirmed, latch ignores subsequent barcodes until scan again
        vm.onCameraBarcodeDetected("036000291452", ScannedBarcodeFormat.UPC_A)
        assertEquals(0, fakeResolver.callCount)
        vm.onCameraBarcodeDetected("036000291452", ScannedBarcodeFormat.UPC_A)
        vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
        vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
        vm.onCameraBarcodeDetected("12345670", ScannedBarcodeFormat.EAN_8)
        ShadowLooper.idleMainLooper()

        assertEquals(1, fakeResolver.callCount)
        assertEquals(listOf("0036000291452"), fakeResolver.queriedBarcodes)
        val outcome = vm.uiState.value.scanOutcome
        assertTrue(outcome is ScanLookupOutcome.FoundFood)
        val found = outcome as ScanLookupOutcome.FoundFood
        assertEquals("CUSTOM:oats-1", found.foodId)
        assertEquals("Scottish Rolled Oats", found.foodName)
        assertEquals(MealType.BREAKFAST, vm.uiState.value.meal)
        assertEquals(20750L, vm.uiState.value.epochDay)

        // Resetting latch unlocks scanning for a new unknown code (valid EAN-13 check digit 9999999999994)
        vm.onScanAgain()
        assertEquals(ScanLookupOutcome.Idle, vm.uiState.value.scanOutcome)
        assertTrue(vm.uiState.value.isCameraAnalyzingActive)

        vm.onCameraBarcodeDetected("9999999999994", ScannedBarcodeFormat.EAN_13)
        vm.onCameraBarcodeDetected("9999999999994", ScannedBarcodeFormat.EAN_13)
        ShadowLooper.idleMainLooper()
        assertEquals(2, fakeResolver.callCount)
        val notFound = vm.uiState.value.scanOutcome
        assertTrue(notFound is ScanLookupOutcome.NotFound)
        assertEquals("9999999999994", (notFound as ScanLookupOutcome.NotFound).barcode)
    }

    @Test
    fun `Check B - scanner ignores failed check digit and unconfirmed single frame while confirming QR text in 2 frames`() {
        var nowMs = 1_000L
        val fakeFood = FoodEntity(
            id = "CUSTOM:qr-1",
            description = "Homemade Smoothie Pack",
            category = "Custom",
            source = "CUSTOM"
        )
        val fakeResolver = FakeBarcodeResolver(mapOf("SMOOTHIE-QR-01" to fakeFood))
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
            barcodeResolver = fakeResolver,
            clockMs = { nowMs }
        )
        vm.syncInitialPermission(true)

        // Invalid check digit (6223006051875) -> ignored even across repeated frames, never looked up
        vm.onCameraBarcodeDetected("6223006051875", ScannedBarcodeFormat.EAN_13)
        nowMs = 1_100L
        vm.onCameraBarcodeDetected("6223006051875", ScannedBarcodeFormat.EAN_13)
        ShadowLooper.idleMainLooper()
        assertEquals(0, fakeResolver.callCount)
        assertEquals(ScanLookupOutcome.Idle, vm.uiState.value.scanOutcome)

        // Valid QR text: 1st frame alone not accepted; 2nd frame 2s later not accepted; 3rd frame within 1.5s accepted
        nowMs = 2_000L
        vm.onCameraBarcodeDetected("SMOOTHIE-QR-01", ScannedBarcodeFormat.QR_CODE)
        assertEquals(0, fakeResolver.callCount)
        nowMs = 4_000L // 2.0 s later
        vm.onCameraBarcodeDetected("SMOOTHIE-QR-01", ScannedBarcodeFormat.QR_CODE)
        assertEquals(0, fakeResolver.callCount)
        nowMs = 4_400L // 0.4 s later
        vm.onCameraBarcodeDetected("SMOOTHIE-QR-01", ScannedBarcodeFormat.QR_CODE)
        ShadowLooper.idleMainLooper()

        assertEquals(1, fakeResolver.callCount)
        assertEquals(listOf("SMOOTHIE-QR-01"), fakeResolver.queriedBarcodes)
        assertTrue(vm.uiState.value.scanOutcome is ScanLookupOutcome.FoundFood)
    }

    @Test
    fun `PICK_FOR_CUSTOM_FOOD mode returns normalized barcode without invoking resolver`() {
        val fakeResolver = FakeBarcodeResolver(emptyMap())
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.PICK_FOR_CUSTOM_FOOD.name)
            ),
            barcodeResolver = fakeResolver
        )
        vm.syncInitialPermission(true)

        vm.onCameraBarcodeDetected("036000291452", ScannedBarcodeFormat.UPC_A)
        vm.onCameraBarcodeDetected("036000291452", ScannedBarcodeFormat.UPC_A)
        ShadowLooper.idleMainLooper()
        assertEquals(0, fakeResolver.callCount)
        assertEquals(
            ScanLookupOutcome.PickedBarcode("0036000291452"),
            vm.uiState.value.scanOutcome
        )
    }

    @Test
    fun `manual entry validates empty input and finds custom food via fake resolver`() {
        val fakeFood = FoodEntity(
            id = "CUSTOM:bar-1",
            description = "Almond Bar",
            category = "Custom",
            source = "CUSTOM"
        )
        val fakeResolver = FakeBarcodeResolver(mapOf("4006381333931" to fakeFood))
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
            barcodeResolver = fakeResolver
        )

        var foundId: String? = null
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                BarcodeScannerScreen(
                    viewModel = vm,
                    onClose = {},
                    onFoodFound = { id, _, _ -> foundId = id },
                    onBarcodePicked = {},
                    onCreateCustomFoodWithBarcode = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Blank submit -> shows typed Empty validation error
        composeRule.onNodeWithTag("scanner_manual_submit_button").performClick()
        composeRule.waitForIdle()
        assertEquals(ManualBarcodeError.Empty, vm.uiState.value.manualInputError)
        composeRule.onNodeWithTag("scanner_manual_error", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Enter a barcode first.")
        assertEquals(0, fakeResolver.callCount)

        // Check D: Invalid check digit (6223006051875) -> shows typed InvalidCheckDigit error and does not search
        composeRule.onNodeWithTag("scanner_manual_input").performTextInput("6223006051875")
        composeRule.onNodeWithTag("scanner_manual_submit_button").performClick()
        composeRule.waitForIdle()
        assertEquals(ManualBarcodeError.InvalidCheckDigit, vm.uiState.value.manualInputError)
        composeRule.onNodeWithTag("scanner_manual_error", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Invalid barcode check digit", substring = true)
        assertEquals(0, fakeResolver.callCount)

        // Clear and type valid hyphenated EAN-13 -> clears error, resolves fakeFood, and triggers onFoodFound
        vm.onManualBarcodeChanged("")
        composeRule.waitForIdle()
        assertNull(vm.uiState.value.manualInputError)
        composeRule.onNodeWithTag("scanner_manual_input").performTextInput("400-6381-333931")
        composeRule.onNodeWithTag("scanner_manual_submit_button").performClick()
        composeRule.waitUntil(2_000L) {
            ShadowLooper.idleMainLooper()
            foundId != null
        }
        assertEquals("CUSTOM:bar-1", foundId)
    }

    @Test
    fun `rationale and denied states expose controls and system Back closes scanner from every state`() {
        val fakeResolver = FakeBarcodeResolver(emptyMap())
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
            barcodeResolver = fakeResolver
        )
        var closeCount = 0
        var createBarcode: String? = null

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                BarcodeScannerScreen(
                    viewModel = vm,
                    onClose = { closeCount++ },
                    onFoodFound = { _, _, _ -> },
                    onBarcodePicked = {},
                    onCreateCustomFoodWithBarcode = { createBarcode = it },
                    cameraPreviewContent = { isAnalyzing, torchEnabled, onDetected, _, _, modifier ->
                        Box(modifier = modifier.testTag("fake_camera_preview")) {
                            Text("active=$isAnalyzing|torch=$torchEnabled")
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Rationale state: Allow camera + manual panel shown; Back closes scanner
        composeRule.onNodeWithTag("scanner_rationale_card").assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_allow_camera_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_manual_input").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, closeCount)

        // 2. Denied state: Open settings + Try again + manual panel; Back closes scanner
        composeRule.runOnIdle { vm.onPermissionResult(granted = false, shouldShowRationale = true) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_denied_card").assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_open_settings_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_retry_permission_button").performScrollTo().assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(2, closeCount)

        // 3. Granted preview state: framing guide + torch button + preview shown; Back closes scanner
        composeRule.runOnIdle { vm.onPermissionResult(granted = true, shouldShowRationale = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fake_camera_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_framing_guide").assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_torch_button").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.torchEnabled)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(3, closeCount)

        // 4. NotFound modal state: displays honest copy, Back closes scanner cleanly, Create passes barcode
        composeRule.runOnIdle {
            vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
        }
        composeRule.waitUntil(2_000L) {
            ShadowLooper.idleMainLooper()
            vm.uiState.value.scanOutcome is ScanLookupOutcome.NotFound
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_not_found_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("scanner_not_found_body", useUnmergedTree = true)
            .assertTextContains("built-in food database has no barcodes", substring = true)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(4, closeCount)

        composeRule.onNodeWithTag("scanner_not_found_create_button").performScrollTo().performClick()
        assertEquals("4006381333931", createBarcode)
    }

    @Test
    fun `torch disables on ON_STOP and controls remain usable at 320dp and fontScale 2_0`() {
        val fakeResolver = FakeBarcodeResolver(emptyMap())
        val vm = BarcodeScannerViewModel(
            savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
            barcodeResolver = fakeResolver
        )

        var minTouchPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, 2.0f)
            minTouchPx = with(scaled) { 48.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(320.dp).fillMaxSize()) {
                        BarcodeScannerScreen(
                            viewModel = vm,
                            onClose = {},
                            onFoodFound = { _, _, _ -> },
                            onBarcodePicked = {},
                            onCreateCustomFoodWithBarcode = {},
                            cameraPreviewContent = { _, _, _, _, _, modifier ->
                                Box(modifier = modifier.testTag("fake_camera_preview"))
                            }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle { vm.onPermissionResult(granted = true, shouldShowRationale = false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scanner_torch_button").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.torchEnabled)

        // Lifecycle STOP (backgrounded) turns torch off
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.torchEnabled)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        val submitBounds = composeRule.onNodeWithTag("scanner_manual_submit_button")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(
            "Manual submit button must be >= 48dp (${submitBounds.height} >= $minTouchPx)",
            submitBounds.height >= minTouchPx - 1f
        )
    }
}
