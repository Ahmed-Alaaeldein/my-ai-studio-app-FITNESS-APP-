package com.example.foods.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodDao {

    @Query("SELECT COUNT(*) FROM foods")
    suspend fun getFoodCount(): Int

    @Query("SELECT * FROM foods ORDER BY description ASC")
    fun getAllFoods(): Flow<List<FoodEntity>>

    @Query("SELECT source, COUNT(*) as count FROM foods GROUP BY source ORDER BY count DESC")
    fun getFoodSourceCounts(): Flow<List<com.example.foods.domain.FoodSourceCount>>

    @Query("""
        SELECT f.* FROM foods f
        JOIN foods_fts fts ON f.id = fts.food_id
        WHERE foods_fts MATCH :ftsQuery
        ORDER BY
            CASE WHEN f.description LIKE :prefixQuery ESCAPE '\' THEN 0 ELSE 1 END,
            LENGTH(f.description) ASC
        LIMIT 100
    """)
    fun searchFoodsFts(ftsQuery: String, prefixQuery: String): Flow<List<FoodEntity>>

    @Query("""
        SELECT f.* FROM foods f
        JOIN foods_fts fts ON f.id = fts.food_id
        WHERE foods_fts MATCH :ftsQuery AND f.source = :source
        ORDER BY
            CASE WHEN f.description LIKE :prefixQuery ESCAPE '\' THEN 0 ELSE 1 END,
            LENGTH(f.description) ASC
        LIMIT 100
    """)
    fun searchFoodsFtsBySource(ftsQuery: String, prefixQuery: String, source: String): Flow<List<FoodEntity>>

    @Query("SELECT * FROM foods WHERE id = :foodId LIMIT 1")
    fun getFoodById(foodId: String): Flow<FoodEntity?>

    @Query("SELECT * FROM foods WHERE id IN (:foodIds)")
    suspend fun getFoodsByIds(foodIds: List<String>): List<FoodEntity>

    @Query("SELECT * FROM food_portions WHERE food_id = :foodId ORDER BY sort_order ASC")
    fun getPortionsForFood(foodId: String): Flow<List<FoodPortionEntity>>

    @Query("""
        SELECT 
            n.`key` AS nutrientKey,
            n.name AS nutrientName,
            n.unit AS unit,
            n.`group` AS `group`,
            n.display_order AS displayOrder,
            fn.amount_per_100g AS amountPer100g
        FROM nutrients n
        LEFT JOIN food_nutrients fn ON n.`key` = fn.nutrient_key AND fn.food_id = :foodId
        WHERE n.has_data = 1
        ORDER BY n.display_order ASC
    """)
    fun getNutrientsForFood(foodId: String): Flow<List<FoodNutrientDetail>>

    @Query("""
        SELECT * FROM food_nutrients
        WHERE food_id IN (:foodIds)
        AND nutrient_key IN ('energy_kcal', 'protein_g', 'carbs_g', 'fat_g')
    """)
    suspend fun getMacrosForFoodIds(foodIds: List<String>): List<FoodNutrientEntity>

    @Query("""
        SELECT fn.food_id AS foodId, fn.nutrient_key AS nutrientKey, fn.amount_per_100g AS amountPer100g
        FROM food_nutrients fn
        JOIN nutrients n ON fn.nutrient_key = n.`key`
        WHERE fn.food_id IN (:foodIds)
          AND fn.amount_per_100g IS NOT NULL
          AND n.has_data = 1
    """)
    suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<FoodNutrientAmount>

    @Query("SELECT * FROM nutrients WHERE has_data = 1 ORDER BY display_order ASC")
    suspend fun getAllReportableNutrients(): List<NutrientEntity>

    @Query("SELECT * FROM nutrients ORDER BY display_order ASC")
    suspend fun getAllCatalogNutrients(): List<NutrientEntity>


    @Query("DELETE FROM foods")
    suspend fun deleteAllFoods()

    @Query("DELETE FROM foods_fts")
    suspend fun deleteAllFoodsFts()

    @Query("DELETE FROM nutrients")
    suspend fun deleteAllNutrients()

    @Query("DELETE FROM food_nutrients")
    suspend fun deleteAllFoodNutrients()

    @Query("DELETE FROM food_portions")
    suspend fun deleteAllFoodPortions()

    @Query("DELETE FROM data_meta")
    suspend fun deleteAllDataMeta()

    @Query("SELECT value FROM data_meta WHERE `key` = :key LIMIT 1")
    suspend fun getDataMeta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDataMeta(meta: DataMetaEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoods(foods: List<FoodEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodsFts(fts: List<FoodFtsEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutrients(nutrients: List<NutrientEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFoodNutrients(foodNutrients: List<FoodNutrientEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPortions(portions: List<FoodPortionEntity>)

    @Transaction
    suspend fun insertAllFoodReferenceData(
        nutrients: List<NutrientEntity>,
        foods: List<FoodEntity>,
        foodsFts: List<FoodFtsEntity>,
        portions: List<FoodPortionEntity>,
        foodNutrients: List<FoodNutrientEntity>
    ) {
        insertNutrients(nutrients)
        insertFoods(foods)
        insertFoodsFts(foodsFts)
        insertPortions(portions)
        insertFoodNutrients(foodNutrients)
    }
}
