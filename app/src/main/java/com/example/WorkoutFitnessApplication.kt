package com.example

import android.app.Application
import android.util.Log
import com.example.di.AppContainer
import com.example.di.DefaultAppContainer
import com.example.foods.data.ImportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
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
            val finalState = container.foodsRepository.importState.first {
                it is ImportState.Success || it is ImportState.Error
            }
            if (finalState is ImportState.Success) {
                try {
                    container.bundledRecipeImporter.importAllPacks()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("WorkoutFitnessApp", "Bundled recipe import failed", e)
                }
            }
        }
    }
}
