package com.example

import android.app.Application
import com.example.di.AppContainer
import com.example.di.DefaultAppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WorkoutFitnessApplication : Application() {

    lateinit var container: AppContainer
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        com.example.backup.data.StartupRestoreApplier.applyPendingOrRecoverBeforeDbInit(this)
        container = DefaultAppContainer(this)

        // Initialize food reference database (USDA import if needed, or fallback seeding)
        applicationScope.launch {
            container.foodsRepository.initializeDatabase()
        }
    }
}
