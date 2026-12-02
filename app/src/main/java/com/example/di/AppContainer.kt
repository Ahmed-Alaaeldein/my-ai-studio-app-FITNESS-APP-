package com.example.di

import android.content.Context
import com.example.customfoods.data.CustomFoodDatabase
import com.example.customfoods.data.CustomFoodsRepository
import com.example.customfoods.data.DefaultCustomFoodsRepository
import com.example.diary.data.DefaultDiaryRepository
import com.example.diary.data.DiaryRepository
import com.example.diary.data.UserDatabase
import com.example.foods.data.DefaultFoodsRepository
import com.example.foods.data.FoodDao
import com.example.foods.data.FoodDatabase
import com.example.foods.data.FoodsRepository
import com.example.foods.data.RoutingFoodsRepository
import com.example.settings.data.AppSettings
import com.example.settings.data.DefaultAppSettings
import com.example.targets.data.DefaultNutrientTargetsRepository
import com.example.targets.data.DefaultReferenceValuesRepository
import com.example.targets.data.NutrientTargetsRepository
import com.example.targets.data.ReferenceValuesRepository
import com.example.workouts.data.AndroidAssetPackReader
import com.example.workouts.data.DefaultExerciseRepository
import com.example.workouts.data.ExerciseDatabase
import com.example.workouts.data.ExerciseImporter
import com.example.workouts.data.ExerciseRepository

interface AppContainer {
    val exerciseRepository: ExerciseRepository
    val foodsRepository: FoodsRepository
    val customFoodsRepository: CustomFoodsRepository
    val diaryRepository: DiaryRepository
    val foodDao: FoodDao
    val appSettings: AppSettings
    val referenceValuesRepository: ReferenceValuesRepository
    val nutrientTargetsRepository: NutrientTargetsRepository
    val workoutLogRepository: com.example.workoutlog.data.WorkoutLogRepository
    val routineRepository: com.example.routines.data.RoutineRepository
    val openFoodFactsClient: com.example.scanner.data.OpenFoodFactsClient
    val barcodeResolver: com.example.scanner.domain.BarcodeResolver
    val glbAssetSource: com.example.muscle3d.domain.GlbAssetSource
    val muscle3dMeshMapProvider: com.example.muscle3d.domain.Muscle3dMeshMapProvider
    val submuscleMapProvider: com.example.muscle3d.domain.SubmuscleMapProvider
    val muscleInfoProvider: com.example.muscle3d.domain.MuscleInfoProvider
    val exportDataGatherer: com.example.export.domain.ExportDataGatherer
    val healthConnectGateway: com.example.healthconnect.domain.HealthConnectGateway
    val backupRestoreRepository: com.example.backup.data.BackupRestoreGateway
    val weightEntryRepository: com.example.weight.data.WeightEntryRepository
    val nutritionTrendRepository: com.example.nutritiontrend.data.NutritionTrendRepository
    val savedMealsRepository: com.example.savedmeals.data.SavedMealsRepository
    val recipeRepository: com.example.recipes.data.RecipeRepository
    val bundledRecipeImporter: com.example.recipes.bundled.data.BundledImporter
    val restTimerController: com.example.workoutlog.timer.RestTimerController
        get() = com.example.workoutlog.timer.DefaultRestTimerController(appSettings = appSettings)
}

class DefaultAppContainer(private val context: Context) : AppContainer {

    private val exerciseDatabase: ExerciseDatabase by lazy {
        ExerciseDatabase.getDatabase(context)
    }

    private val foodDatabase: FoodDatabase by lazy {
        FoodDatabase.getDatabase(context)
    }

    private val userDatabase: UserDatabase by lazy {
        UserDatabase.getDatabase(context)
    }

    private val customFoodDatabase: CustomFoodDatabase by lazy {
        CustomFoodDatabase.getDatabase(context)
    }

    override val exerciseRepository: ExerciseRepository by lazy {
        DefaultExerciseRepository(
            exerciseDao = exerciseDatabase.exerciseDao(),
            importer = ExerciseImporter(
                exerciseDao = exerciseDatabase.exerciseDao(),
                assetPackReader = AndroidAssetPackReader(context.assets)
            )
        )
    }

    override val customFoodsRepository: CustomFoodsRepository by lazy {
        DefaultCustomFoodsRepository(customFoodDatabase.customFoodDao())
    }

    override val foodDao: FoodDao by lazy {
        foodDatabase.foodDao()
    }

    private val defaultFoodsRepository: FoodsRepository by lazy {
        DefaultFoodsRepository(context, foodDatabase)
    }

    override val foodsRepository: FoodsRepository by lazy {
        RoutingFoodsRepository(
            defaultFoodsRepository = defaultFoodsRepository,
            customFoodsRepository = customFoodsRepository,
            foodDao = foodDao
        )
    }

    override val diaryRepository: DiaryRepository by lazy {
        DefaultDiaryRepository(userDatabase.diaryDao(), userDatabase)
    }

    override val appSettings: AppSettings by lazy {
        DefaultAppSettings(context)
    }

    override val referenceValuesRepository: ReferenceValuesRepository by lazy {
        DefaultReferenceValuesRepository(context)
    }

    override val nutrientTargetsRepository: NutrientTargetsRepository by lazy {
        DefaultNutrientTargetsRepository(context)
    }

    override val workoutLogRepository: com.example.workoutlog.data.WorkoutLogRepository by lazy {
        com.example.workoutlog.data.DefaultWorkoutLogRepository(userDatabase.workoutLogDao())
    }

    override val routineRepository: com.example.routines.data.RoutineRepository by lazy {
        com.example.routines.data.DefaultRoutineRepository(
            database = userDatabase,
            dao = userDatabase.routineDao(),
            workoutLogRepository = workoutLogRepository
        )
    }

    override val openFoodFactsClient: com.example.scanner.data.OpenFoodFactsClient by lazy {
        com.example.scanner.data.HttpsOpenFoodFactsClient()
    }

    override val barcodeResolver: com.example.scanner.domain.BarcodeResolver by lazy {
        com.example.scanner.domain.ChainedBarcodeResolver(
            localRepository = foodsRepository,
            openFoodFactsClient = openFoodFactsClient,
            isOnlineLookupEnabled = { appSettings.onlineBarcodeLookupEnabled.value }
        )
    }

    override val glbAssetSource: com.example.muscle3d.domain.GlbAssetSource by lazy {
        com.example.muscle3d.domain.AssetManagerGlbAssetSource(context)
    }

    override val muscle3dMeshMapProvider: com.example.muscle3d.domain.Muscle3dMeshMapProvider by lazy {
        com.example.muscle3d.domain.CachedMuscle3dMeshMapProvider(
            source = com.example.muscle3d.domain.AssetManagerMeshMapSource(context)
        )
    }

    override val submuscleMapProvider: com.example.muscle3d.domain.SubmuscleMapProvider by lazy {
        com.example.muscle3d.domain.CachedSubmuscleMapProvider(
            source = com.example.muscle3d.domain.AssetManagerSubmuscleMapSource(context)
        )
    }

    override val muscleInfoProvider: com.example.muscle3d.domain.MuscleInfoProvider by lazy {
        com.example.muscle3d.domain.CachedMuscleInfoProvider(
            source = com.example.muscle3d.domain.AssetManagerMuscleInfoSource(context)
        )
    }

    override val exportDataGatherer: com.example.export.domain.ExportDataGatherer by lazy {
        com.example.export.domain.ExportDataGatherer(
            diaryRepository = diaryRepository,
            foodsRepository = foodsRepository,
            workoutLogRepository = workoutLogRepository,
            exerciseRepository = exerciseRepository,
            appSettings = appSettings,
            referenceValuesRepository = referenceValuesRepository,
            nutrientTargetsRepository = nutrientTargetsRepository
        )
    }

    override val healthConnectGateway: com.example.healthconnect.domain.HealthConnectGateway by lazy {
        com.example.healthconnect.domain.RealHealthConnectGateway(context = context)
    }

    override val backupRestoreRepository: com.example.backup.data.BackupRestoreGateway by lazy {
        com.example.backup.data.BackupRestoreEngine(context = context)
    }

    override val weightEntryRepository: com.example.weight.data.WeightEntryRepository by lazy {
        com.example.weight.data.DefaultWeightEntryRepository(userDatabase.weightEntryDao())
    }

    override val nutritionTrendRepository: com.example.nutritiontrend.data.NutritionTrendRepository by lazy {
        com.example.nutritiontrend.data.DefaultNutritionTrendRepository(
            diaryRepository = diaryRepository,
            foodsRepository = foodsRepository
        )
    }

    override val savedMealsRepository: com.example.savedmeals.data.SavedMealsRepository by lazy {
        com.example.savedmeals.data.DefaultSavedMealsRepository(
            dao = userDatabase.savedMealDao()
        )
    }

    override val recipeRepository: com.example.recipes.data.RecipeRepository by lazy {
        com.example.recipes.data.DefaultRecipeRepository(
            database = customFoodDatabase,
            recipeDao = customFoodDatabase.recipeDao(),
            customFoodsRepository = customFoodsRepository,
            foodsRepository = foodsRepository
        )
    }

    override val bundledRecipeImporter: com.example.recipes.bundled.data.BundledImporter by lazy {
        com.example.recipes.bundled.data.BundledImporter(
            assetManager = context.assets,
            database = customFoodDatabase,
            recipeDao = customFoodDatabase.recipeDao(),
            bundledRecipeDao = customFoodDatabase.bundledRecipeDao(),
            customFoodsRepository = customFoodsRepository,
            foodsRepository = foodsRepository
        )
    }

    override val restTimerController: com.example.workoutlog.timer.RestTimerController by lazy {
        com.example.workoutlog.timer.DefaultRestTimerController(
            appSettings = appSettings,
            timeSource = com.example.workoutlog.timer.SystemTimeSource,
            vibrator = com.example.workoutlog.timer.AndroidRestTimerVibrator(context)
        )
    }
}
