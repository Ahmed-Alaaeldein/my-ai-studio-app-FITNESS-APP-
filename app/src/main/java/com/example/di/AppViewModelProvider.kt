package com.example.di

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.os.Trace
import com.example.WorkoutFitnessApplication
import com.example.diary.ui.DayReportViewModel
import com.example.diary.ui.DiaryViewModel
import com.example.foods.ui.FoodDetailViewModel
import com.example.foods.ui.FoodsViewModel
import com.example.progress.ui.ProgressViewModel
import com.example.settings.ui.ProfileEnergyViewModel
import com.example.settings.ui.SettingsViewModel
import com.example.workouts.ui.WorkoutsViewModel

object AppViewModelProvider {
    val Factory = viewModelFactory {
        initializer {
            val app = workoutFitnessApplication()
            SettingsViewModel(
                appSettings = app.container.appSettings,
                lastBackupTimestampMs = app.container.backupRestoreRepository.lastBackupTimestampMs
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            ProfileEnergyViewModel(
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            DayReportViewModel(
                savedStateHandle = createSavedStateHandle(),
                diaryRepository = app.container.diaryRepository,
                foodsRepository = app.container.foodsRepository,
                appSettings = app.container.appSettings,
                referenceValuesRepository = app.container.referenceValuesRepository,
                nutrientTargetsRepository = app.container.nutrientTargetsRepository
            )
        }
        initializer {
            Trace.beginSection("VM:WorkoutsViewModel")
            try {
                val app = workoutFitnessApplication()
                WorkoutsViewModel(
                    exerciseRepository = app.container.exerciseRepository,
                    appSettings = app.container.appSettings,
                    glbAssetSource = app.container.glbAssetSource,
                    meshMapProvider = app.container.muscle3dMeshMapProvider,
                    submuscleMapProvider = app.container.submuscleMapProvider,
                    muscleInfoProvider = app.container.muscleInfoProvider
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.workouts.ui.ExerciseDetailViewModel(
                savedStateHandle = createSavedStateHandle(),
                exerciseRepository = app.container.exerciseRepository,
                appSettings = app.container.appSettings,
                glbAssetSource = app.container.glbAssetSource,
                meshMapProvider = app.container.muscle3dMeshMapProvider,
                submuscleMapProvider = app.container.submuscleMapProvider,
                muscleInfoProvider = app.container.muscleInfoProvider
            )
        }
        initializer {
            Trace.beginSection("VM:DiaryViewModel")
            try {
                val app = workoutFitnessApplication()
                DiaryViewModel(
                    diaryRepository = app.container.diaryRepository,
                    foodsRepository = app.container.foodsRepository,
                    appSettings = app.container.appSettings,
                    referenceValuesRepository = app.container.referenceValuesRepository,
                    nutrientTargetsRepository = app.container.nutrientTargetsRepository
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            Trace.beginSection("VM:FoodsViewModel")
            try {
                val app = workoutFitnessApplication()
                FoodsViewModel(
                    foodsRepository = app.container.foodsRepository,
                    diaryRepository = app.container.diaryRepository,
                    customFoodsRepository = app.container.customFoodsRepository,
                    appSettings = app.container.appSettings
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.customfoods.ui.CustomFoodFormViewModel(
                savedStateHandle = createSavedStateHandle(),
                customFoodsRepository = app.container.customFoodsRepository,
                foodsRepository = app.container.foodsRepository,
                foodDao = app.container.foodDao,
                application = app
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.customfoods.ui.MyFoodsViewModel(
                customFoodsRepository = app.container.customFoodsRepository,
                diaryRepository = app.container.diaryRepository,
                recipeRepository = app.container.recipeRepository
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            FoodDetailViewModel(
                savedStateHandle = createSavedStateHandle(),
                foodsRepository = app.container.foodsRepository,
                diaryRepository = app.container.diaryRepository,
                customFoodsRepository = app.container.customFoodsRepository,
                recipeRepository = app.container.recipeRepository
            )
        }
        initializer {
            Trace.beginSection("VM:ProgressViewModel")
            try {
                val app = workoutFitnessApplication()
                ProgressViewModel(
                    workoutLogRepository = app.container.workoutLogRepository,
                    exerciseRepository = app.container.exerciseRepository,
                    appSettings = app.container.appSettings,
                    glbAssetSource = app.container.glbAssetSource,
                    meshMapProvider = app.container.muscle3dMeshMapProvider
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.targets.ui.TargetsViewModel(
                appSettings = app.container.appSettings,
                referenceValuesRepository = app.container.referenceValuesRepository,
                nutrientTargetsRepository = app.container.nutrientTargetsRepository
            )
        }
        initializer {
            Trace.beginSection("VM:WorkoutViewModel")
            try {
                val app = workoutFitnessApplication()
                com.example.workoutlog.ui.WorkoutViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    workoutLogRepository = app.container.workoutLogRepository,
                    appSettings = app.container.appSettings,
                    routineRepository = app.container.routineRepository,
                    restTimer = app.container.restTimerController
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            Trace.beginSection("VM:RoutinesViewModel")
            try {
                val app = workoutFitnessApplication()
                com.example.routines.ui.RoutinesViewModel(
                    routineRepository = app.container.routineRepository,
                    workoutLogRepository = app.container.workoutLogRepository
                )
            } finally {
                Trace.endSection()
            }
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.routines.ui.RoutineEditorViewModel(
                savedStateHandle = createSavedStateHandle(),
                routineRepository = app.container.routineRepository,
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.scanner.ui.BarcodeScannerViewModel(
                savedStateHandle = createSavedStateHandle(),
                barcodeResolver = app.container.barcodeResolver,
                customFoodsRepository = app.container.customFoodsRepository,
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.muscle3d.ui.Muscle3dLabViewModel(
                assetSource = app.container.glbAssetSource,
                exerciseRepository = app.container.exerciseRepository,
                appSettings = app.container.appSettings,
                submuscleMapProvider = app.container.submuscleMapProvider,
                meshMapProvider = app.container.muscle3dMeshMapProvider,
                muscleInfoProvider = app.container.muscleInfoProvider
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.export.ui.ExportViewModel(
                application = app,
                gatherer = app.container.exportDataGatherer
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.healthconnect.ui.HealthConnectViewModel(
                gateway = app.container.healthConnectGateway
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.backup.ui.BackupRestoreViewModel(
                gateway = app.container.backupRestoreRepository
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.weight.ui.WeightLogViewModel(
                repository = app.container.weightEntryRepository,
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.weight.ui.ProgressWeightCardViewModel(
                repository = app.container.weightEntryRepository,
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.nutritiontrend.ui.NutritionTrendViewModel(
                repository = app.container.nutritionTrendRepository,
                appSettings = app.container.appSettings
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.savedmeals.ui.SavedMealsViewModel(
                savedMealsRepository = app.container.savedMealsRepository,
                foodsRepository = app.container.foodsRepository
            )
        }
        initializer {
            val app = workoutFitnessApplication()
            com.example.recipes.ui.RecipeEditorViewModel(
                savedStateHandle = createSavedStateHandle(),
                recipeRepository = app.container.recipeRepository,
                foodsRepository = app.container.foodsRepository
            )
        }
    }
}

fun CreationExtras.workoutFitnessApplication(): WorkoutFitnessApplication =
    (this[AndroidViewModelFactory.APPLICATION_KEY] as WorkoutFitnessApplication)
