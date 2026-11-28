package com.example.healthconnect.domain

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import java.time.Instant

interface HealthConnectGateway {
    fun stepsPermission(): String
    fun activeCaloriesPermission(): String
    fun requiredPermissions(): Set<String> = setOf(stepsPermission(), activeCaloriesPermission())
    fun createPermissionRequestContract(): ActivityResultContract<Set<String>, Set<String>>
    fun createHealthConnectSettingsIntent(): Intent
    suspend fun getAvailability(): HealthConnectAvailability
    suspend fun getGrantedPermissions(): Set<String>
    suspend fun readTodayTotals(startTime: Instant, endTime: Instant): HealthConnectTodayTotals
}
