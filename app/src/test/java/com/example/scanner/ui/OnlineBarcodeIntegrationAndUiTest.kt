package com.example.scanner.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.customfoods.domain.CustomFoodDraft
import com.example.customfoods.domain.CustomPortionInput
import com.example.customfoods.domain.SaveCustomFoodResult
import com.example.customfoods.domain.ScannedBarcodeFormat
import com.example.diary.data.MealType
import android.database.sqlite.SQLiteFullException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertNull
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDatabase
import com.example.foods.data.RoutingFoodsRepository
import com.example.scanner.data.MappedOpenFoodFactsProduct
import com.example.scanner.data.OffNutritionBasisLabel
import com.example.scanner.data.OnlineLookupError
import com.example.scanner.data.OpenFoodFactsClient
import com.example.scanner.data.OpenFoodFactsNutriments
import com.example.scanner.data.OpenFoodFactsProduct
import com.example.scanner.domain.OpenFoodFactsMapper
import com.example.scanner.data.OpenFoodFactsResult
import com.example.scanner.domain.BarcodeResolution
import com.example.scanner.domain.ChainedBarcodeResolver
import com.example.settings.data.DefaultAppSettings
import com.example.settings.data.ThemeMode
import com.example.settings.domain.AssetManagerLicenseReader
import com.example.settings.ui.LicensesScreen
import com.example.settings.ui.SettingsScreen
import com.example.settings.ui.SettingsViewModel
import com.example.ui.theme.WorkoutFitnessTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnlineBarcodeIntegrationAndUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class ScriptedOpenFoodFactsClient(
        private val responder: suspend (barcode: String, callIndex: Int) -> OpenFoodFactsResult
    ) : OpenFoodFactsClient {
        var callCount = 0
            private set
        val requestedBarcodes = mutableListOf<String>()

        override suspend fun fetchProduct(barcode: String): OpenFoodFactsResult {
            callCount++
            requestedBarcodes.add(barcode)
            return responder(barcode, callCount)
        }
    }

    private data class RepoHarness(
        val app: Application,
        val customFoodDb: CustomFoodDatabase,
        val foodDb: FoodDatabase,
        val customRepo: DefaultCustomFoodsRepository,
        val routingRepo: RoutingFoodsRepository,
        val appSettings: DefaultAppSettings
    ) : AutoCloseable {
        override fun close() {
            ShadowLooper.idleMainLooper()
            customFoodDb.close()
            foodDb.close()
        }
    }

    private fun createHarness(): RepoHarness {
        val app = ApplicationProvider.getApplicationContext<Context>() as Application
        val customFoodDb = Room.inMemoryDatabaseBuilder(app, CustomFoodDatabase::class.java)
            .addCallback(CustomFoodDatabase.DB_CALLBACK)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        val foodDb = Room.inMemoryDatabaseBuilder(app, FoodDatabase::class.java)
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .allowMainThreadQueries()
            .build()
        val customRepo = DefaultCustomFoodsRepository(customFoodDb.customFoodDao())
        val routingRepo = RoutingFoodsRepository(
            defaultFoodsRepository = DefaultFoodsRepository(app, foodDb),
            customFoodsRepository = customRepo,
            foodDao = foodDb.foodDao()
        )
        val settings = DefaultAppSettings(app)
        settings.setOnlineBarcodeLookupEnabled(true)
        return RepoHarness(app, customFoodDb, foodDb, customRepo, routingRepo, settings)
    }

    @Test
    fun `Check C - ChainedBarcodeResolver hits local first, skips OFF when switch is off, and queries OFF once on miss when switch is on`() {
        createHarness().use { harness ->
            runBlocking {
                val saveRes = harness.customRepo.saveCustomFoodWithResult(
                    CustomFoodDraft(
                        name = "My Local Bar",
                        barcode = "0036000291452",
                        enteredNutrients = mapOf("energy_kcal" to 380.0),
                        exactPer100gNutrients = mapOf("energy_kcal" to 380.0)
                    )
                )
                assertTrue(saveRes is SaveCustomFoodResult.Success)
            }

            val remoteProduct = OpenFoodFactsProduct(
                code = "4006381333931",
                productNameEn = "Oat Crisps",
                brands = "Nordic Grain",
                quantity = "300 g",
                nutriments = OpenFoodFactsNutriments(
                    energyKcal100g = 410.0,
                    proteins100g = 9.5,
                    carbohydrates100g = 64.0,
                    fat100g = 12.0
                )
            )
            val client = ScriptedOpenFoodFactsClient { barcode, _ ->
                if (barcode == "4006381333931") OpenFoodFactsResult.Found(remoteProduct, barcode)
                else OpenFoodFactsResult.NotFound(barcode)
            }

            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { harness.appSettings.onlineBarcodeLookupEnabled.value }
            )

            // 1. Local hit -> returns LocalFood and NEVER touches OpenFoodFactsClient
            val localHit = runBlocking { resolver.resolveDetailed("0036000291452") }
            assertTrue(localHit is BarcodeResolution.LocalFood)
            assertEquals("My Local Bar", (localHit as BarcodeResolution.LocalFood).food.description)
            assertEquals(0, client.callCount)

            // 2. Switch ON + local miss -> queries OpenFoodFactsClient once and maps OnlineProduct
            harness.appSettings.setOnlineBarcodeLookupEnabled(true)
            val onlineHit = runBlocking { resolver.resolveDetailed("4006381333931") }
            assertTrue(onlineHit is BarcodeResolution.OnlineProduct)
            assertEquals("Oat Crisps", (onlineHit as BarcodeResolution.OnlineProduct).product.name)
            assertEquals(1, client.callCount)

            // 3. Switch ON + remote miss -> NotFound(checkedOnline = true)
            val remoteMiss = runBlocking { resolver.resolveDetailed("9999999999999") }
            assertEquals(BarcodeResolution.NotFound("9999999999999", checkedOnline = true), remoteMiss)
            assertEquals(2, client.callCount)

            // 4. Switch OFF + local miss -> NotFound(checkedOnline = false) and 0 network calls
            harness.appSettings.setOnlineBarcodeLookupEnabled(false)
            val offlineMiss = runBlocking { resolver.resolveDetailed("4006381333931") }
            assertEquals(BarcodeResolution.NotFound("4006381333931", checkedOnline = false), offlineMiss)
            assertEquals(2, client.callCount)
        }
    }

    @Test
    fun `Check D - scan unknown barcode shows preview, saves locally with ODbL note, logs, and second scan stays offline`() {
        createHarness().use { harness ->
            val client = ScriptedOpenFoodFactsClient { barcode, _ ->
                OpenFoodFactsResult.Found(
                    product = OpenFoodFactsProduct(
                        code = "4006381333931",
                        productName = "Oat Crisps",
                        brands = "Nordic Grain",
                        quantity = "300 g",
                        servingSize = "1 bar (30 g)",
                        servingQuantityG = 30.0,
                        nutriments = OpenFoodFactsNutriments(
                            energyKcal100g = 410.0,
                            proteins100g = 9.5,
                            carbohydrates100g = 64.0,
                            fat100g = 12.0,
                            sodium100g = 0.4
                        )
                    ),
                    queriedBarcode = barcode
                )
            }
            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { harness.appSettings.onlineBarcodeLookupEnabled.value }
            )
            val vm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(
                    mapOf(
                        BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name,
                        "meal" to MealType.LUNCH.name,
                        "epochDay" to 20751L
                    )
                ),
                barcodeResolver = resolver,
                customFoodsRepository = harness.customRepo,
                appSettings = harness.appSettings
            )

            val loggedEvents = mutableListOf<Triple<String, MealType?, Long?>>()
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    BarcodeScannerScreen(
                        viewModel = vm,
                        onClose = {},
                        onFoodFound = { id, meal, epochDay ->
                            loggedEvents.add(Triple(id, meal, epochDay))
                        },
                        onBarcodePicked = {},
                        onCreateCustomFoodWithBarcode = {}
                    )
                }
            }
            composeRule.waitForIdle()

            // First scan: unknown locally -> queries Open Food Facts once and opens confirmation preview
            composeRule.runOnIdle {
                vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
                vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            }
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome is ScanLookupOutcome.OnlineProductPreview
            }
            composeRule.waitForIdle()

            assertEquals(1, client.callCount)
            composeRule.onNodeWithTag("off_preview_screen").assertIsDisplayed()
            composeRule.onNodeWithTag("off_preview_name").assertTextContains("Oat Crisps")
            composeRule.onNodeWithTag("off_preview_basis_badge").assertIsDisplayed()
            composeRule.onNodeWithText("per 100 g").assertIsDisplayed()
            composeRule.onNodeWithTag("off_preview_basis_subtitle")
                .assertTextContains("Values per 100 g")
            composeRule.onNodeWithTag("off_preview_attribution")
                .performScrollTo()
                .assertTextContains("Open Food Facts", substring = true)

            // Confirm "Save & log food" -> persists to custom_foods and triggers onFoodFound for FoodDetail
            composeRule.onNodeWithTag("off_preview_save_button").performClick()
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                loggedEvents.isNotEmpty()
            }

            assertEquals(1, loggedEvents.size)
            val (savedId, loggedMeal, loggedEpochDay) = loggedEvents.first()
            assertTrue(savedId.startsWith("CUSTOM:"))
            assertEquals(MealType.LUNCH, loggedMeal)
            assertEquals(20751L, loggedEpochDay)

            val persistedFood = runBlocking { harness.customRepo.getCustomFoodByIdDirect(savedId) }!!
            assertEquals("4006381333931", persistedFood.barcode)
            assertTrue(persistedFood.note.orEmpty().contains("Source: Open Food Facts (ODbL)"))

            // Second scan of the same barcode -> resolves locally with 0 additional Open Food Facts calls
            composeRule.runOnIdle {
                vm.onScanAgain()
            }
            composeRule.waitUntil(2_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome == ScanLookupOutcome.Idle
            }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
                vm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            }
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                loggedEvents.size == 2
            }
            assertEquals(1, client.callCount)
            assertEquals(savedId, loggedEvents[1].first)
        }
    }

    @Test
    fun `Rule 9 - drink shows per 100 ml and incomplete or implausible product shows Data may be incomplete banner in Dark theme`() {
        val drinkProduct = MappedOpenFoodFactsProduct(
            barcode = "5000112637922",
            name = "Sparkling Berry Drink",
            brand = "Fizz Co",
            quantity = "33 cl",
            category = "Custom",
            note = "Fizz Co · 33 cl\nSource: Open Food Facts (ODbL)",
            nutritionBasisLabel = OffNutritionBasisLabel.PER_100ML,
            nutrientsPer100g = mapOf(
                "sodium_mg" to 400.0
            ),
            portions = listOf(CustomPortionInput("100 g", 100.0)),
            hasMissingCoreNutrients = true,
            hasInconsistentMacros = false,
            hasImplausibleEnergy = true
        )

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                OnlineFoodPreviewScreen(
                    product = drinkProduct,
                    isSaving = false,
                    duplicateBarcodeError = null,
                    onSaveAndLog = {},
                    onOpenExistingDuplicate = {},
                    onScanAgain = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("off_preview_incomplete_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Data may be incomplete").assertIsDisplayed()
        composeRule.onNodeWithTag("off_preview_basis_badge").assertIsDisplayed()
        composeRule.onNodeWithText("per 100 ml").assertIsDisplayed()
        composeRule.onNodeWithTag("off_preview_basis_subtitle")
            .performScrollTo()
            .assertTextContains("Values per 100 ml")
        composeRule.onNodeWithTag("off_preview_energy_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Energy").assertIsDisplayed()
    }

    @Test
    fun `Rule 7 and 8 - RATE_LIMITED shows wait a minute and 15s disabled Retry countdown, while NotFound copy reflects online toggle`() {
        createHarness().use { harness ->
            var returnRateLimit = true
            val client = ScriptedOpenFoodFactsClient { barcode, _ ->
                if (returnRateLimit) {
                    OpenFoodFactsResult.Error(OnlineLookupError.RATE_LIMITED)
                } else {
                    OpenFoodFactsResult.NotFound(barcode)
                }
            }
            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { harness.appSettings.onlineBarcodeLookupEnabled.value }
            )
            // Use real 15s cooldown (1,000 ms per tick) and step Robolectric's virtual MainLooper clock
            val vm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
                barcodeResolver = resolver,
                customFoodsRepository = harness.customRepo,
                appSettings = harness.appSettings
            )

            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    BarcodeScannerScreen(
                        viewModel = vm,
                        onClose = {},
                        onFoodFound = { _, _, _ -> },
                        onBarcodePicked = {},
                        onCreateCustomFoodWithBarcode = {}
                    )
                }
            }
            composeRule.waitForIdle()

            // 1. Trigger RATE_LIMITED (switch ON) -> message mentions waiting a minute, Retry disabled with 15s countdown
            composeRule.runOnIdle {
                vm.onCameraBarcodeDetected("7777777777772", ScannedBarcodeFormat.EAN_13)
                vm.onCameraBarcodeDetected("7777777777772", ScannedBarcodeFormat.EAN_13)
            }
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome is ScanLookupOutcome.OnlineLookupErrorOutcome
            }
            composeRule.waitForIdle()

            assertEquals(15, vm.uiState.value.rateLimitCooldownSecondsRemaining)
            composeRule.onNodeWithTag("scanner_online_error_dialog").assertIsDisplayed()
            composeRule.onNodeWithTag("scanner_online_error_body", useUnmergedTree = true)
                .assertTextContains("wait a minute", substring = true)
            composeRule.onNodeWithTag("scanner_online_error_retry_button")
                .assertIsNotEnabled()
                .assertTextContains("Retry (15s)")

            // Attempting retry early must NOT send another network request
            composeRule.runOnIdle { vm.onRetryLookup() }
            assertEquals(1, client.callCount)

            // Advance 14 seconds on the test thread (outside runOnIdle) -> 1s remaining and Retry STILL disabled
            repeat(14) {
                ShadowLooper.idleMainLooper(1000L, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            composeRule.waitForIdle()
            assertEquals(1, vm.uiState.value.rateLimitCooldownSecondsRemaining)
            composeRule.onNodeWithTag("scanner_online_error_retry_button")
                .assertIsNotEnabled()
                .assertTextContains("Retry (1s)")

            // Advance 1 more second -> cooldown reaches 0 and Retry becomes enabled
            ShadowLooper.idleMainLooper(1000L, java.util.concurrent.TimeUnit.MILLISECONDS)
            composeRule.waitForIdle()
            assertEquals(0, vm.uiState.value.rateLimitCooldownSecondsRemaining)
            composeRule.onNodeWithTag("scanner_online_error_retry_button")
                .assertIsEnabled()
                .assertTextContains("Retry")

            // 2. Click Retry when enabled -> next OFF response is NotFound -> shows "Not found in Open Food Facts either"
            returnRateLimit = false
            composeRule.onNodeWithTag("scanner_online_error_retry_button").performClick()
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome is ScanLookupOutcome.NotFound
            }
            composeRule.waitForIdle()

            assertEquals(2, client.callCount)
            composeRule.onNodeWithTag("scanner_not_found_body", useUnmergedTree = true)
                .assertTextContains("Not found in Open Food Facts either", substring = true)

            // 3. Turn online lookup OFF -> scan again -> shows offline NotFound message with 0 extra network calls
            harness.appSettings.setOnlineBarcodeLookupEnabled(false)
            composeRule.runOnIdle {
                vm.onScanAgain()
                vm.onCameraBarcodeDetected("8888888888888", ScannedBarcodeFormat.EAN_13)
                vm.onCameraBarcodeDetected("8888888888888", ScannedBarcodeFormat.EAN_13)
            }
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome is ScanLookupOutcome.NotFound
            }
            composeRule.waitForIdle()

            assertEquals(2, client.callCount)
            composeRule.onNodeWithTag("scanner_not_found_body", useUnmergedTree = true)
                .assertTextContains("Online lookup is turned off in Settings", substring = true)
            composeRule.onNodeWithTag("scanner_not_found_body", useUnmergedTree = true)
                .assertTextContains("built-in food database has no barcodes", substring = true)
        }
    }

    @Test
    fun `PICK_FOR_CUSTOM_FOOD mode never calls Open Food Facts even when online toggle is on, and Cancel aborts in-flight lookup`() {
        createHarness().use { harness ->
            val deferred = CompletableDeferred<OpenFoodFactsResult>()
            val client = ScriptedOpenFoodFactsClient { _, _ ->
                deferred.await()
            }
            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { harness.appSettings.onlineBarcodeLookupEnabled.value }
            )

            // Part 1: PICK_FOR_CUSTOM_FOOD never calls ChainedBarcodeResolver / network
            val pickVm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.PICK_FOR_CUSTOM_FOOD.name)),
                barcodeResolver = resolver,
                customFoodsRepository = harness.customRepo,
                appSettings = harness.appSettings
            )
            pickVm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            pickVm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            ShadowLooper.idleMainLooper()
            assertEquals(ScanLookupOutcome.PickedBarcode("4006381333931"), pickVm.uiState.value.scanOutcome)
            assertEquals(0, client.callCount)

            // Part 2: Cancel button aborts an in-flight FIND_AND_LOG lookup and returns to Idle
            val lookupVm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
                barcodeResolver = resolver,
                customFoodsRepository = harness.customRepo,
                appSettings = harness.appSettings
            )
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    BarcodeScannerScreen(
                        viewModel = lookupVm,
                        onClose = {},
                        onFoodFound = { _, _, _ -> },
                        onBarcodePicked = {},
                        onCreateCustomFoodWithBarcode = {}
                    )
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("scanner_manual_input").performTextInput("4006381333931")
            composeRule.onNodeWithTag("scanner_manual_submit_button").performClick()
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                lookupVm.uiState.value.scanOutcome is ScanLookupOutcome.LookingUp
            }
            composeRule.waitForIdle()
            assertEquals(1, client.callCount)

            composeRule.onNodeWithTag("scanner_cancel_lookup_button").assertIsDisplayed().performClick()
            composeRule.waitUntil(2_000L) {
                ShadowLooper.idleMainLooper()
                lookupVm.uiState.value.scanOutcome == ScanLookupOutcome.Idle
            }

            // Even if late deferred resolves, cancelled job must NOT overwrite Idle
            deferred.complete(
                OpenFoodFactsResult.Found(
                    product = OpenFoodFactsProduct(code = "4006381333931", productName = "Late"),
                    queriedBarcode = "4006381333931"
                )
            )
            ShadowLooper.idleMainLooper()
            assertEquals(ScanLookupOutcome.Idle, lookupVm.uiState.value.scanOutcome)
        }
    }

    @Test
    fun `Check E - rotating Activity mid-lookup preserves state and does NOT start a second network request`() {
        createHarness().use { harness ->
            val deferred = CompletableDeferred<OpenFoodFactsResult>()
            val client = ScriptedOpenFoodFactsClient { _, _ ->
                deferred.await()
            }
            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { harness.appSettings.onlineBarcodeLookupEnabled.value }
            )
            val vmKey = "rotation_test_${UUID.randomUUID()}"
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                    val handle = extras.createSavedStateHandle()
                    handle[BarcodeScannerViewModel.ARG_MODE] = BarcodeScanMode.FIND_AND_LOG.name
                    return BarcodeScannerViewModel(
                        savedStateHandle = handle,
                        barcodeResolver = resolver,
                        customFoodsRepository = harness.customRepo,
                        appSettings = harness.appSettings
                    ) as T
                }
            }

            lateinit var vmBefore: BarcodeScannerViewModel
            composeRule.activityRule.scenario.onActivity { activity ->
                vmBefore = ViewModelProvider(activity, factory)[vmKey, BarcodeScannerViewModel::class.java]
                vmBefore.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
                vmBefore.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            }
            ShadowLooper.idleMainLooper()
            assertTrue(vmBefore.uiState.value.scanOutcome is ScanLookupOutcome.LookingUp)
            assertEquals(1, client.callCount)

            // Simulate configuration change (screen rotation) via full Activity recreation
            composeRule.activityRule.scenario.recreate()
            ShadowLooper.idleMainLooper()

            lateinit var vmAfter: BarcodeScannerViewModel
            composeRule.activityRule.scenario.onActivity { activity ->
                vmAfter = ViewModelProvider(activity, factory)[vmKey, BarcodeScannerViewModel::class.java]
            }

            // Same ViewModel retained, still LookingUp the same barcode, and strictly NO second network call
            assertSame(vmBefore, vmAfter)
            assertEquals(ScanLookupOutcome.LookingUp("4006381333931"), vmAfter.uiState.value.scanOutcome)
            assertEquals(1, client.callCount)

            // Original request finishes after rotation -> ViewModel transitions cleanly to preview with 1 total call
            deferred.complete(
                OpenFoodFactsResult.Found(
                    product = OpenFoodFactsProduct(
                        code = "4006381333931",
                        productName = "Rotated Oat Crisps",
                        nutriments = OpenFoodFactsNutriments(energyKcal100g = 410.0)
                    ),
                    queriedBarcode = "4006381333931"
                )
            )
            ShadowLooper.idleMainLooper()
            val afterOutcome = vmAfter.uiState.value.scanOutcome
            assertTrue(afterOutcome is ScanLookupOutcome.OnlineProductPreview)
            assertEquals("Rotated Oat Crisps", (afterOutcome as ScanLookupOutcome.OnlineProductPreview).product.name)
            assertEquals(1, client.callCount)
        }
    }

    @Test
    fun `Check E small viewport - OnlineFoodPreviewScreen save and discard buttons meet 48dp at 320dp and fontScale 2_0`() {
        val sampleProduct = MappedOpenFoodFactsProduct(
            barcode = "4006381333931",
            name = "Extra Long Organic Wholegrain Oat Crisps With Chia And Flax Seeds",
            brand = "Nordic Grain Foods",
            quantity = "300 g",
            category = "Custom",
            note = "Nordic Grain Foods · 300 g\nSource: Open Food Facts (ODbL)",
            nutritionBasisLabel = OffNutritionBasisLabel.PER_100G,
            nutrientsPer100g = mapOf(
                "energy_kcal" to 410.0,
                "protein_g" to 9.5,
                "carbs_g" to 64.0,
                "fat_g" to 12.0,
                "fiber_g" to 7.2
            ),
            portions = listOf(
                CustomPortionInput("100 g", 100.0),
                CustomPortionInput("1 bar (30 g)", 30.0)
            ),
            hasMissingCoreNutrients = false,
            hasInconsistentMacros = false
        )

        var minTouchPx = 0f
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, 2.0f)
            minTouchPx = with(scaled) { 48.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    Box(modifier = Modifier.width(320.dp).fillMaxSize()) {
                        OnlineFoodPreviewScreen(
                            product = sampleProduct,
                            isSaving = false,
                            duplicateBarcodeError = null,
                            onSaveAndLog = {},
                            onOpenExistingDuplicate = {},
                            onScanAgain = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val saveBounds = composeRule.onNodeWithTag("off_preview_save_button")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        val discardBounds = composeRule.onNodeWithTag("off_preview_discard_button")
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot

        assertTrue("Save button must be >= 48dp", saveBounds.height >= minTouchPx - 1f)
        assertTrue("Discard button must be >= 48dp", discardBounds.height >= minTouchPx - 1f)
    }

    @Test
    fun `Check G - Settings toggle persists online lookup preference and Licenses screen shows Open Food Facts attribution`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as Application
        val settings = DefaultAppSettings(app)
        settings.setOnlineBarcodeLookupEnabled(true)
        val settingsVm = SettingsViewModel(settings)

        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                SettingsScreen(
                    viewModel = settingsVm,
                    onNavigateBack = {},
                    onNavigateToProfile = {},
                    onNavigateToTargets = {},
                    onNavigateToLicenses = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_online_barcode_switch")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOn()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_online_barcode_switch").assertIsOff()
        assertFalse(DefaultAppSettings(app).onlineBarcodeLookupEnabled.value)

        // Reset to default true so subsequent tests stay clean
        settings.setOnlineBarcodeLookupEnabled(true)
    }

    @Test
    fun `Check G - LicensesScreen displays Open Food Facts ODbL and DbCL attribution`() {
        val app = ApplicationProvider.getApplicationContext<Context>() as Application
        composeRule.setContent {
            WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                LicensesScreen(
                    onNavigateBack = {},
                    licenseReader = AssetManagerLicenseReader(app)
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("license_card_open_food_facts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open Food Facts").assertIsDisplayed()
        composeRule.onNodeWithTag("license_text_open_food_facts")
            .assertTextContains("ODbL 1.0", substring = true)
        composeRule.onNodeWithTag("license_text_open_food_facts")
            .assertTextContains("DbCL 1.0", substring = true)
    }

    @Test
    fun `Check C - SaveFailed catches repository exception, shows snackbar with Retry, leaves no duplicate rows, and rethrows CancellationException`() {
        createHarness().use { harness ->
            var attempts = 0
            var throwCancellation = false
            val flakyRepo = object : CustomFoodsRepository by harness.customRepo {
                override suspend fun saveCustomFoodWithResult(
                    draft: CustomFoodDraft,
                    existingId: String?
                ): SaveCustomFoodResult {
                    attempts++
                    if (throwCancellation) {
                        throw CancellationException("Simulated cancellation")
                    }
                    if (attempts == 1) {
                        throw SQLiteFullException("Disk full")
                    }
                    return harness.customRepo.saveCustomFoodWithResult(draft, existingId)
                }
            }
            val client = ScriptedOpenFoodFactsClient { barcode, _ ->
                OpenFoodFactsResult.Found(
                    product = OpenFoodFactsProduct(
                        code = "6223006051874",
                        productName = "Crunchy Oats",
                        brands = "Nile Mill",
                        quantity = "250 g",
                        nutriments = OpenFoodFactsNutriments(
                            energyKcal100g = 390.0,
                            proteins100g = 11.0,
                            carbohydrates100g = 62.0,
                            fat100g = 8.0
                        )
                    ),
                    queriedBarcode = barcode
                )
            }
            val resolver = ChainedBarcodeResolver(
                localRepository = harness.routingRepo,
                openFoodFactsClient = client,
                isOnlineLookupEnabled = { true }
            )
            val vm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
                barcodeResolver = resolver,
                customFoodsRepository = flakyRepo,
                appSettings = harness.appSettings
            )

            val logged = mutableListOf<String>()
            composeRule.setContent {
                WorkoutFitnessTheme(themeMode = ThemeMode.LIGHT) {
                    BarcodeScannerScreen(
                        viewModel = vm,
                        onClose = {},
                        onFoodFound = { id, _, _ -> logged.add(id) },
                        onBarcodePicked = {},
                        onCreateCustomFoodWithBarcode = {}
                    )
                }
            }
            composeRule.waitForIdle()

            // Scan 2 consecutive frames -> opens OnlineFoodPreviewScreen
            composeRule.runOnIdle {
                vm.onCameraBarcodeDetected("6223006051874", ScannedBarcodeFormat.EAN_13)
                vm.onCameraBarcodeDetected("6223006051874", ScannedBarcodeFormat.EAN_13)
            }
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.scanOutcome is ScanLookupOutcome.OnlineProductPreview
            }
            composeRule.waitForIdle()

            // Call 1 throws SQLiteFullException -> caught safely, SaveFailed state & snackbar with Retry shown
            composeRule.onNodeWithTag("off_preview_save_button").performClick()
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                vm.uiState.value.saveError == OnlineProductSaveError.SaveFailed && !vm.uiState.value.isSavingOnlineProduct
            }
            composeRule.waitForIdle()
            assertEquals(1, attempts)
            assertTrue(vm.uiState.value.scanOutcome is ScanLookupOutcome.OnlineProductPreview)
            assertTrue(runBlocking { harness.customRepo.getAllCustomFoods().first() }.isEmpty())

            composeRule.onNodeWithText("Could not save this food on the device. Please try again.")
                .assertIsDisplayed()
            composeRule.onNodeWithText("Retry")
                .assertIsDisplayed()
                .performClick()

            // Retry succeeds cleanly with 1 saved row (no duplicates) and triggers FoundFood
            composeRule.waitUntil(3_000L) {
                ShadowLooper.idleMainLooper()
                logged.isNotEmpty()
            }
            assertEquals(2, attempts)
            assertNull(vm.uiState.value.saveError)
            val allSaved = runBlocking { harness.customRepo.getAllCustomFoods().first() }
            assertEquals(1, allSaved.size)
            assertEquals("6223006051874", allSaved.first().barcode)

            // Verify CancellationException is rethrown (not converted into SaveFailed)
            throwCancellation = true
            val cancelVm = BarcodeScannerViewModel(
                savedStateHandle = SavedStateHandle(mapOf(BarcodeScannerViewModel.ARG_MODE to BarcodeScanMode.FIND_AND_LOG.name)),
                barcodeResolver = resolver,
                customFoodsRepository = flakyRepo,
                appSettings = harness.appSettings
            )
            cancelVm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            cancelVm.onCameraBarcodeDetected("4006381333931", ScannedBarcodeFormat.EAN_13)
            ShadowLooper.idleMainLooper()
            assertTrue(cancelVm.uiState.value.scanOutcome is ScanLookupOutcome.OnlineProductPreview)
            cancelVm.onSavePreviewedProduct()
            ShadowLooper.idleMainLooper()
            assertNull(cancelVm.uiState.value.saveError)
            assertFalse(cancelVm.uiState.value.isSavingOnlineProduct)
        }
    }

    @Test
    fun `Check B 1_0x Light - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_0x Dark - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 1.0f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 1_3x Light - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 1_3x Dark - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 1.3f, themeMode = ThemeMode.DARK)
    }

    @Test
    fun `Check B 2_0x Light - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.LIGHT)
    }

    @Test
    fun `Check B 2_0x Dark - OnlineFoodPreviewScreen salt 0_27 g and 0_00 g render unclipped at 320dp`() {
        verifyOnlinePreviewSaltLayout(fontScale = 2.0f, themeMode = ThemeMode.DARK)
    }

    private fun verifyOnlinePreviewSaltLayout(fontScale: Float, themeMode: ThemeMode) {
        val product027 = MappedOpenFoodFactsProduct(
            barcode = "6223006051874",
            name = "Savory Rice Crackers",
            brand = "Nile Foods",
            note = OpenFoodFactsMapper.ATTRIBUTION_LINE,
            nutritionBasisLabel = OffNutritionBasisLabel.PER_100G,
            nutrientsPer100g = mapOf(
                "energy_kcal" to 380.0,
                "protein_g" to 7.0,
                "carbs_g" to 78.0,
                "fat_g" to 3.0,
                "sodium_mg" to 106.0
            ),
            portions = emptyList()
        )
        val product000 = MappedOpenFoodFactsProduct(
            barcode = "6223006051875",
            name = "Zero Sodium Sparkling Tea",
            brand = "Nile Tea",
            note = OpenFoodFactsMapper.ATTRIBUTION_LINE,
            nutritionBasisLabel = OffNutritionBasisLabel.PER_100ML,
            nutrientsPer100g = mapOf(
                "energy_kcal" to 12.0,
                "sodium_mg" to 0.0
            ),
            portions = emptyList()
        )

        var maxWidthPx = 0f
        var useZero by mutableStateOf(false)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, fontScale)
            maxWidthPx = with(scaled) { 320.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = themeMode) {
                    Box(modifier = Modifier.width(320.dp)) {
                        val activeProduct = if (useZero) product000 else product027
                        key(useZero) {
                            OnlineFoodPreviewScreen(
                                product = activeProduct,
                                isSaving = false,
                                duplicateBarcodeError = null,
                                saveError = null,
                                onSaveAndLog = {},
                                onOpenExistingDuplicate = {},
                                onDismissSaveError = {},
                                onScanAgain = {}
                            )
                        }
                    }
                }
            }
        }

        // State 1: Reported 106.0 mg sodium -> Salt (equivalent) 0.27 g
        composeRule.waitForIdle()
        assertOnlinePreviewSaltRowUnclipped(expectedValue = "0.27 g", maxWidthPx = maxWidthPx, fontScale = fontScale, themeMode = themeMode)

        // State 2: Reported 0.0 mg sodium -> Salt (equivalent) 0.00 g
        composeRule.runOnIdle { useZero = true }
        composeRule.waitForIdle()
        assertOnlinePreviewSaltRowUnclipped(expectedValue = "0.00 g", maxWidthPx = maxWidthPx, fontScale = fontScale, themeMode = themeMode)
    }

    private fun assertOnlinePreviewSaltRowUnclipped(
        expectedValue: String,
        maxWidthPx: Float,
        fontScale: Float,
        themeMode: ThemeMode
    ) {
        val saltRow = composeRule.onNodeWithTag("off_preview_salt_equivalent_row")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Salt (equivalent)", substring = true)
            .assertTextContains(expectedValue, substring = true)
            .fetchSemanticsNode()
        assertTrue(saltRow.boundsInRoot.left >= 0f && saltRow.boundsInRoot.right <= maxWidthPx + 1f)

        val unmergedText = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("off_preview_salt_equivalent_row")) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertTrue(unmergedText.isNotEmpty())
        unmergedText.forEach { n ->
            val layouts = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { l ->
                assertFalse("Height overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.didOverflowHeight)
                for (i in 0 until l.lineCount) {
                    assertFalse("Line $i ellipsized ($fontScale, $themeMode): ${l.layoutInput.text}", l.isLineEllipsized(i))
                    assertTrue(
                        "Line $i width overflow ($fontScale, $themeMode): ${l.layoutInput.text}",
                        (l.getLineRight(i) - l.getLineLeft(i)) <= l.size.width + 1f
                    )
                }
                if (l.lineCount == 1) {
                    assertTrue(
                        "Single-line intrinsic overflow ($fontScale, $themeMode): ${l.layoutInput.text}",
                        l.multiParagraph.maxIntrinsicWidth <= l.size.width + 1f
                    )
                }
                if (l.layoutInput.constraints.hasFixedWidth) {
                    assertFalse("Visual overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.hasVisualOverflow)
                    assertFalse("Width overflow ($fontScale, $themeMode): ${l.layoutInput.text}", l.didOverflowWidth)
                }
            }
        }
    }

    @Test
    fun `Check E missing sodium - OnlineFoodPreviewScreen hides Salt row when sodium_mg is absent`() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            val scaled = Density(baseDensity.density, 2.0f)
            CompositionLocalProvider(LocalDensity provides scaled) {
                WorkoutFitnessTheme(themeMode = ThemeMode.DARK) {
                    Box(modifier = Modifier.width(320.dp)) {
                        OnlineFoodPreviewScreen(
                            product = MappedOpenFoodFactsProduct(
                                barcode = "4006381333931",
                                name = "Unsalted Sparkle Water",
                                brand = "Spring",
                                note = OpenFoodFactsMapper.ATTRIBUTION_LINE,
                                nutritionBasisLabel = OffNutritionBasisLabel.PER_100ML,
                                nutrientsPer100g = mapOf(
                                    "energy_kcal" to 0.0,
                                    "potassium_mg" to 15.0
                                ),
                                portions = emptyList()
                            ),
                            isSaving = false,
                            duplicateBarcodeError = null,
                            saveError = null,
                            onSaveAndLog = {},
                            onOpenExistingDuplicate = {},
                            onDismissSaveError = {},
                            onScanAgain = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("off_preview_nutrient_potassium_mg").performScrollTo().assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasTestTag("off_preview_salt_equivalent_row")).fetchSemanticsNodes().size)
    }
}
