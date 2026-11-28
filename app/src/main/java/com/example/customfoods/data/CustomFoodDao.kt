package com.example.customfoods.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomFoodDao {

    @Query("SELECT COUNT(*) FROM custom_foods")
    suspend fun getFoodCount(): Int

    @Query("SELECT COUNT(*) FROM custom_food_portions")
    suspend fun getPortionCount(): Int

    @Query("SELECT COUNT(*) FROM custom_food_nutrients")
    suspend fun getNutrientCount(): Int

    @Query("SELECT * FROM custom_foods ORDER BY updated_at DESC")
    fun getAllCustomFoods(): Flow<List<CustomFoodEntity>>

    @Query("""
        SELECT * FROM custom_foods 
        WHERE name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%'
        ORDER BY updated_at DESC
    """)
    fun searchCustomFoods(query: String): Flow<List<CustomFoodEntity>>

    @Query("SELECT * FROM custom_foods WHERE id = :id LIMIT 1")
    fun getCustomFoodById(id: String): Flow<CustomFoodEntity?>

    @Query("SELECT * FROM custom_foods WHERE id = :id LIMIT 1")
    suspend fun getCustomFoodByIdDirect(id: String): CustomFoodEntity?

    @Query("SELECT * FROM custom_foods WHERE id IN (:ids)")
    suspend fun getCustomFoodsByIds(ids: List<String>): List<CustomFoodEntity>

    @Query("SELECT id FROM custom_foods WHERE id IN (:ids) AND is_supplement = 1")
    suspend fun getSupplementFoodIds(ids: List<String>): List<String>

    @Query("SELECT * FROM custom_food_portions WHERE food_id = :foodId ORDER BY sort_order ASC")
    fun getPortionsForFood(foodId: String): Flow<List<CustomFoodPortionEntity>>

    @Query("SELECT * FROM custom_food_portions WHERE food_id = :foodId ORDER BY sort_order ASC")
    suspend fun getPortionsForFoodDirect(foodId: String): List<CustomFoodPortionEntity>

    @Query("SELECT * FROM custom_food_nutrients WHERE food_id = :foodId")
    fun getNutrientsForFood(foodId: String): Flow<List<CustomFoodNutrientEntity>>

    @Query("SELECT * FROM custom_food_nutrients WHERE food_id = :foodId")
    suspend fun getNutrientsForFoodDirect(foodId: String): List<CustomFoodNutrientEntity>

    @Query("SELECT * FROM custom_food_nutrients WHERE food_id IN (:foodIds)")
    suspend fun getNutrientsForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity>

    @Query("""
        SELECT * FROM custom_food_nutrients 
        WHERE food_id IN (:foodIds)
          AND nutrient_key IN ('energy_kcal', 'protein_g', 'carbs_g', 'fat_g')
    """)
    suspend fun getMacrosForFoodIds(foodIds: List<String>): List<CustomFoodNutrientEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomFood(food: CustomFoodEntity)

    @androidx.room.Update
    suspend fun updateCustomFood(food: CustomFoodEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPortions(portions: List<CustomFoodPortionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNutrients(nutrients: List<CustomFoodNutrientEntity>)

    @Query("DELETE FROM custom_food_portions WHERE food_id = :foodId")
    suspend fun deletePortionsForFood(foodId: String)

    @Query("DELETE FROM custom_food_nutrients WHERE food_id = :foodId")
    suspend fun deleteNutrientsForFood(foodId: String)

    @Query("DELETE FROM custom_foods WHERE id = :foodId")
    suspend fun deleteCustomFood(foodId: String)

    @Query("SELECT * FROM custom_foods WHERE barcode = :normalizedBarcode LIMIT 1")
    suspend fun findByBarcode(normalizedBarcode: String): CustomFoodEntity?

    @Transaction
    suspend fun saveCustomFoodWithDetails(
        food: CustomFoodEntity,
        portions: List<CustomFoodPortionEntity>,
        nutrients: List<CustomFoodNutrientEntity>
    ) {
        if (getCustomFoodByIdDirect(food.id) == null) {
            insertCustomFood(food)
        } else {
            updateCustomFood(food)
        }
        deletePortionsForFood(food.id)
        if (portions.isNotEmpty()) {
            insertPortions(portions)
        }
        deleteNutrientsForFood(food.id)
        if (nutrients.isNotEmpty()) {
            insertNutrients(nutrients)
        }
    }

    @Transaction
    suspend fun saveCustomFoodWithBarcodeCheck(
        food: CustomFoodEntity,
        portions: List<CustomFoodPortionEntity>,
        nutrients: List<CustomFoodNutrientEntity>
    ): com.example.customfoods.domain.SaveCustomFoodResult {
        val barcode = food.barcode
        if (barcode != null) {
            val conflict = findByBarcode(barcode)
            if (conflict != null && conflict.id != food.id) {
                return com.example.customfoods.domain.SaveCustomFoodResult.DuplicateBarcode(
                    existingFoodId = conflict.id,
                    existingFoodName = conflict.name,
                    barcode = barcode
                )
            }
        }
        saveCustomFoodWithDetails(food, portions, nutrients)
        return com.example.customfoods.domain.SaveCustomFoodResult.Success(food.id)
    }
}
