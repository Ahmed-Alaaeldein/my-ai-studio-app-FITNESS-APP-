package com.example.recipes.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

import kotlinx.coroutines.flow.Flow

@Dao
interface RecipeDao {
    @Query("SELECT food_id FROM recipes")
    fun observeRecipeFoodIds(): Flow<List<String>>

    @Query("SELECT food_id FROM recipes WHERE is_estimate = 1")
    fun observeEstimateFoodIds(): Flow<List<String>>

    @Query("SELECT * FROM recipes WHERE food_id = :foodId LIMIT 1")
    suspend fun getRecipeByFoodId(foodId: String): RecipeEntity?

    @Query("SELECT * FROM recipe_ingredients WHERE recipe_food_id = :recipeFoodId ORDER BY position ASC")
    suspend fun getIngredientsForRecipe(recipeFoodId: String): List<RecipeIngredientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipe(recipe: RecipeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredients(ingredients: List<RecipeIngredientEntity>)

    @Query("DELETE FROM recipe_ingredients WHERE recipe_food_id = :recipeFoodId")
    suspend fun deleteIngredientsForRecipe(recipeFoodId: String)

    @Query("DELETE FROM recipes WHERE food_id = :foodId")
    suspend fun deleteRecipe(foodId: String)

    @Query("SELECT COUNT(*) FROM recipes")
    suspend fun getRecipeCount(): Int

    @Query("SELECT COUNT(*) FROM recipe_ingredients")
    suspend fun getIngredientCount(): Int
}
