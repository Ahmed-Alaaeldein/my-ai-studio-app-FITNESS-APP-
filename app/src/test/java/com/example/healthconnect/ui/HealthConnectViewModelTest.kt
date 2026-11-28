package com.example.healthconnect.ui

import com.example.healthconnect.domain.HealthConnectAvailability
import com.example.healthconnect.domain.HealthConnectMetric
import com.example.healthconnect.domain.HealthConnectTodayTotals
import com.example.healthconnect.domain.HealthConnectUiState
import com.example.healthconnect.domain.formatActiveCaloriesNumber
import com.example.healthconnect.domain.formatStepsCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class HealthConnectViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedClock: Clock = Clock.fixed(
        Instant.parse("2026-03-08T18:30:00Z"),
        ZoneId.of("UTC")
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init performs zero gateway calls before onScreenActive or refresh`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway()
            val viewModel = HealthConnectViewModel(
                gateway = gateway,
                clock = fixedClock,
                zoneIdProvider = { ZoneId.of("UTC") }
            )
            advanceUntilIdle()

            assertEquals(0, gateway.availabilityCalls)
            assertEquals(0, gateway.grantedPermissionCalls)
            assertEquals(0, gateway.readCalls)
            assertEquals(HealthConnectUiState.NeedsPermission(isLoading = false), viewModel.uiState.value)
        }
    }

    @Test
    fun `SDK unavailable produces State 1 NotAvailableOnDevice`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.UNAVAILABLE
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            assertEquals(HealthConnectUiState.NotAvailableOnDevice, viewModel.uiState.value)
            assertEquals(0, gateway.grantedPermissionCalls)
            assertEquals(0, gateway.readCalls)
        }
    }

    @Test
    fun `provider update required produces State 2 UpdateRequired`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.UPDATE_REQUIRED
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            assertEquals(HealthConnectUiState.UpdateRequired, viewModel.uiState.value)
            assertEquals(0, gateway.grantedPermissionCalls)
            assertEquals(0, gateway.readCalls)
        }
    }

    @Test
    fun `available with zero permissions granted and no denial produces State 3 NeedsPermission`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = emptySet()
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            assertEquals(HealthConnectUiState.NeedsPermission(isLoading = false), viewModel.uiState.value)
            assertEquals(0, gateway.readCalls)
        }
    }

    @Test
    fun `partial permission result transitions to State 4 naming only missing permission`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(FakeHealthConnectGateway.PERMISSION_READ_STEPS)
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)

            viewModel.onPermissionResult(setOf(FakeHealthConnectGateway.PERMISSION_READ_STEPS))
            advanceUntilIdle()

            assertEquals(
                HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(HealthConnectMetric.ACTIVE_CALORIES_BURNED),
                    isLoading = false
                ),
                viewModel.uiState.value
            )

            // Resume after partial denial keeps State 4 with exact missing permission
            viewModel.onScreenActive()
            advanceUntilIdle()
            assertEquals(
                HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(HealthConnectMetric.ACTIVE_CALORIES_BURNED),
                    isLoading = false
                ),
                viewModel.uiState.value
            )

            // Reverse partial grant: only active calories granted -> missing STEPS
            gateway.grantedPermissions = setOf(FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED)
            viewModel.onPermissionResult(gateway.grantedPermissions)
            advanceUntilIdle()
            assertEquals(
                HealthConnectUiState.PermissionDenied(
                    missingPermissions = setOf(HealthConnectMetric.STEPS),
                    isLoading = false
                ),
                viewModel.uiState.value
            )
        }
    }

    @Test
    fun `full permission denial stays State 4 after onScreenActive and exposes both missing permissions`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = emptySet()
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)

            viewModel.onPermissionResult(emptySet())
            advanceUntilIdle()

            val expected = HealthConnectUiState.PermissionDenied(
                missingPermissions = setOf(
                    HealthConnectMetric.STEPS,
                    HealthConnectMetric.ACTIVE_CALORIES_BURNED
                ),
                isLoading = false
            )
            assertEquals(expected, viewModel.uiState.value)

            // Repeated denial / ON_RESUME preserves State 4 rather than resetting to State 3
            viewModel.onScreenActive()
            advanceUntilIdle()
            assertEquals(expected, viewModel.uiState.value)
        }
    }

    @Test
    fun `granted permissions with totals produce State 5 LoadedWithData and distinct sorted origins`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val readInstant = Instant.parse("2026-03-08T18:30:00Z")
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                ),
                nextTotals = HealthConnectTodayTotals(
                    steps = 8432L,
                    activeCaloriesKcal = 415.6,
                    dataOrigins = listOf("com.app.zeta", "com.app.alpha", "com.app.alpha", "com.app.mid"),
                    readTimestamp = readInstant
                )
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            val state = viewModel.uiState.value as HealthConnectUiState.LoadedWithData
            assertFalse(state.isLoading)
            assertEquals(8432L, state.totals.steps)
            assertEquals(415.6, state.totals.activeCaloriesKcal ?: 0.0, 0.001)
            assertEquals(listOf("com.app.alpha", "com.app.mid", "com.app.zeta"), state.totals.dataOrigins)
            assertEquals("8,432", formatStepsCount(state.totals.steps!!, Locale.US))
            assertEquals("416", formatActiveCaloriesNumber(state.totals.activeCaloriesKcal!!, Locale.US))

            // Verify 0 origins stays empty and null active calories does not collapse to 0
            gateway.nextTotals = HealthConnectTodayTotals(
                steps = 500L,
                activeCaloriesKcal = null,
                dataOrigins = emptyList(),
                readTimestamp = readInstant
            )
            viewModel.refresh()
            advanceUntilIdle()
            val zeroOriginState = viewModel.uiState.value as HealthConnectUiState.LoadedWithData
            assertTrue(zeroOriginState.totals.dataOrigins.isEmpty())
            assertEquals(null, zeroOriginState.totals.activeCaloriesKcal)
        }
    }

    @Test
    fun `granted permissions with both metrics null produce State 6 NoDataToday`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val readInstant = Instant.parse("2026-03-08T18:30:00Z")
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                ),
                nextTotals = HealthConnectTodayTotals(
                    steps = null,
                    activeCaloriesKcal = null,
                    dataOrigins = emptyList(),
                    readTimestamp = readInstant
                )
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            assertEquals(
                HealthConnectUiState.NoDataToday(readTimestamp = readInstant, isLoading = false),
                viewModel.uiState.value
            )
        }
    }

    @Test
    fun `read failure produces State 7 ReadError and Retry recovers to State 5`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                ),
                readError = IllegalStateException("IPC timeout")
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            assertEquals(HealthConnectUiState.ReadError(isLoading = false), viewModel.uiState.value)

            gateway.readError = null
            viewModel.refresh()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is HealthConnectUiState.LoadedWithData)
        }
    }

    @Test
    fun `SecurityException during read transitions to State 4 PermissionDenied`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                ),
                readError = SecurityException("Revoked in background")
            )
            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.onScreenActive()
            advanceUntilIdle()

            val state = viewModel.uiState.value as HealthConnectUiState.PermissionDenied
            assertEquals(
                setOf(HealthConnectMetric.STEPS, HealthConnectMetric.ACTIVE_CALORIES_BURNED),
                state.missingPermissions
            )
        }
    }

    @Test
    fun `rapid second refresh cancels prior in-flight read job so stale call cannot win`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            val firstReadStarted = CompletableDeferred<Unit>()
            val allowFirstReadToFinish = CompletableDeferred<Unit>()
            var firstWasCancelled = false
            var callNumber = 0

            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                )
            )
            gateway.customReadHandler = { _, _ ->
                callNumber += 1
                if (callNumber == 1) {
                    firstReadStarted.complete(Unit)
                    try {
                        allowFirstReadToFinish.await()
                        HealthConnectTodayTotals(
                            steps = 111L,
                            activeCaloriesKcal = 10.0,
                            dataOrigins = listOf("stale.origin"),
                            readTimestamp = Instant.parse("2026-03-08T18:00:00Z")
                        )
                    } catch (ce: CancellationException) {
                        firstWasCancelled = true
                        throw ce
                    }
                } else {
                    HealthConnectTodayTotals(
                        steps = 9999L,
                        activeCaloriesKcal = 500.0,
                        dataOrigins = listOf("fresh.origin"),
                        readTimestamp = Instant.parse("2026-03-08T18:31:00Z")
                    )
                }
            }

            val viewModel = HealthConnectViewModel(gateway = gateway, clock = fixedClock)
            viewModel.refresh()
            advanceUntilIdle()
            firstReadStarted.await()

            viewModel.refresh()
            allowFirstReadToFinish.complete(Unit)
            advanceUntilIdle()

            assertTrue("Expected first in-flight read job to be cancelled", firstWasCancelled)
            val state = viewModel.uiState.value as HealthConnectUiState.LoadedWithData
            assertEquals(9999L, state.totals.steps)
            assertEquals(listOf("fresh.origin"), state.totals.dataOrigins)
        }
    }

    @Test
    fun `local midnight day boundary is exact under America Los Angeles DST day and Africa Cairo`() = runTest(testDispatcher) {
        withTimeout(10_000) {
            // 1) America/Los_Angeles spring-forward DST day: 2026-03-08 (clocks jump 02:00 -> 03:00, 9h15m since midnight)
            val laZone = ZoneId.of("America/Los_Angeles")
            val laNowZoned = ZonedDateTime.of(2026, 3, 8, 10, 15, 0, 0, laZone)
            val laClock = Clock.fixed(laNowZoned.toInstant(), laZone)
            val gateway = FakeHealthConnectGateway(
                availability = HealthConnectAvailability.AVAILABLE,
                grantedPermissions = setOf(
                    FakeHealthConnectGateway.PERMISSION_READ_STEPS,
                    FakeHealthConnectGateway.PERMISSION_READ_ACTIVE_CALORIES_BURNED
                )
            )

            val laViewModel = HealthConnectViewModel(
                gateway = gateway,
                clock = laClock,
                zoneIdProvider = { laZone }
            )
            laViewModel.refresh()
            advanceUntilIdle()

            val (laStart, laEnd) = gateway.recordedWindows.last()
            assertEquals(ZonedDateTime.of(2026, 3, 8, 0, 0, 0, 0, laZone).toInstant(), laStart)
            assertEquals(laNowZoned.toInstant(), laEnd)
            assertEquals(Duration.ofMinutes(9 * 60L + 15L), Duration.between(laStart, laEnd))

            // 2) Africa/Cairo day boundary across spring-forward midnight jump (2026-04-24)
            val cairoZone = ZoneId.of("Africa/Cairo")
            val cairoNowZoned = ZonedDateTime.of(2026, 4, 24, 14, 30, 0, 0, cairoZone)
            val cairoClock = Clock.fixed(cairoNowZoned.toInstant(), cairoZone)
            val cairoViewModel = HealthConnectViewModel(
                gateway = gateway,
                clock = cairoClock,
                zoneIdProvider = { cairoZone }
            )
            cairoViewModel.refresh()
            advanceUntilIdle()

            val (cairoStart, cairoEnd) = gateway.recordedWindows.last()
            val expectedCairoStart = cairoNowZoned.toLocalDate().atStartOfDay(cairoZone).toInstant()
            assertEquals(expectedCairoStart, cairoStart)
            assertEquals(cairoNowZoned.toInstant(), cairoEnd)
            assertEquals(2026, cairoStart.atZone(cairoZone).year)
            assertEquals(4, cairoStart.atZone(cairoZone).monthValue)
            assertEquals(24, cairoStart.atZone(cairoZone).dayOfMonth)
        }
    }
}
