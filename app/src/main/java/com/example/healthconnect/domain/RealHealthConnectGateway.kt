package com.example.healthconnect.domain

import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant

class RealHealthConnectGateway(
    private val context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : HealthConnectGateway {

    override fun stepsPermission(): String =
        HealthPermission.getReadPermission(StepsRecord::class)

    override fun activeCaloriesPermission(): String =
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)

    override fun createPermissionRequestContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    override fun createHealthConnectSettingsIntent(): Intent =
        Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

    override suspend fun getAvailability(): HealthConnectAvailability = withContext(ioDispatcher) {
        when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                HealthConnectAvailability.UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    override suspend fun getGrantedPermissions(): Set<String> = withContext(ioDispatcher) {
        val client = HealthConnectClient.getOrCreate(context)
        client.permissionController.getGrantedPermissions()
    }

    override suspend fun readTodayTotals(
        startTime: Instant,
        endTime: Instant
    ): HealthConnectTodayTotals = withContext(ioDispatcher) {
        if (!endTime.isAfter(startTime)) {
            return@withContext HealthConnectTodayTotals(
                steps = null,
                activeCaloriesKcal = null,
                dataOrigins = emptyList(),
                readTimestamp = clock.instant()
            )
        }
        val client = HealthConnectClient.getOrCreate(context)
        val request = AggregateRequest(
            metrics = setOf(
                StepsRecord.COUNT_TOTAL,
                ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
            ),
            timeRangeFilter = TimeRangeFilter.between(startTime, endTime)
        )
        val result = client.aggregate(request)
        val steps: Long? = result[StepsRecord.COUNT_TOTAL]
        val activeCaloriesKcal: Double? =
            result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
        val origins = result.dataOrigins
            .map { it.packageName }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        HealthConnectTodayTotals(
            steps = steps,
            activeCaloriesKcal = activeCaloriesKcal,
            dataOrigins = origins,
            readTimestamp = clock.instant()
        )
    }
}
