package com.example.recipes.bundled

import com.example.customfoods.data.CustomFoodEntity
import com.example.recipes.bundled.data.BundledRecipeLogEntity
import com.example.recipes.bundled.domain.BundledImportAction
import com.example.recipes.bundled.domain.decideBundledImportAction
import com.example.recipes.data.RecipeEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class BundledImportPlanTest {

    private fun log(version: Int = 1) = BundledRecipeLogEntity(
        recipeKey = "ful_medames",
        packId = "egypt",
        foodId = "custom_bundled_ful_medames",
        importedVersion = version,
        importedAt = 1_000L
    )

    private fun recipe(source: String = "BUNDLED") = RecipeEntity(
        foodId = "custom_bundled_ful_medames",
        servings = 2,
        cookedWeightG = null,
        source = source,
        isEstimate = if (source == "BUNDLED") 1 else 0,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun customFood() = CustomFoodEntity(
        id = "custom_bundled_ful_medames",
        name = "Ful Medames",
        category = "Recipe",
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    @Test
    fun decisionCreateWhenNoLogAndNoFood() {
        assertEquals(
            BundledImportAction.CREATE,
            decideBundledImportAction(
                manifestVersion = 1,
                logRow = null,
                existingRecipe = null,
                existingCustomFood = null
            )
        )
    }

    @Test
    fun decisionUpdateWhenVersionNewer() {
        assertEquals(
            BundledImportAction.UPDATE,
            decideBundledImportAction(
                manifestVersion = 2,
                logRow = log(version = 1),
                existingRecipe = recipe(source = "BUNDLED"),
                existingCustomFood = customFood()
            )
        )
    }

    @Test
    fun decisionSkipUpToDateWhenVersionEqual() {
        assertEquals(
            BundledImportAction.SKIP_UP_TO_DATE,
            decideBundledImportAction(
                manifestVersion = 2,
                logRow = log(version = 2),
                existingRecipe = recipe(source = "BUNDLED"),
                existingCustomFood = customFood()
            )
        )
    }

    @Test
    fun decisionSkipUpToDateWhenVersionOlder() {
        assertEquals(
            BundledImportAction.SKIP_UP_TO_DATE,
            decideBundledImportAction(
                manifestVersion = 1,
                logRow = log(version = 3),
                existingRecipe = recipe(source = "BUNDLED"),
                existingCustomFood = customFood()
            )
        )
    }

    @Test
    fun decisionSkipUserOwnedWhenSourceUser() {
        assertEquals(
            BundledImportAction.SKIP_USER_OWNED,
            decideBundledImportAction(
                manifestVersion = 5,
                logRow = log(version = 1),
                existingRecipe = recipe(source = "USER"),
                existingCustomFood = customFood()
            )
        )
    }

    @Test
    fun decisionSkipDeletedWhenLogWithoutRecipe() {
        assertEquals(
            BundledImportAction.SKIP_DELETED,
            decideBundledImportAction(
                manifestVersion = 5,
                logRow = log(version = 1),
                existingRecipe = null,
                existingCustomFood = null
            )
        )
        assertEquals(
            BundledImportAction.SKIP_DELETED,
            decideBundledImportAction(
                manifestVersion = 5,
                logRow = log(version = 1),
                existingRecipe = recipe(source = "BUNDLED"),
                existingCustomFood = null
            )
        )
    }

    @Test
    fun decisionSkipCollisionWhenFoodWithoutLog() {
        assertEquals(
            BundledImportAction.SKIP_COLLISION,
            decideBundledImportAction(
                manifestVersion = 1,
                logRow = null,
                existingRecipe = null,
                existingCustomFood = customFood()
            )
        )
        assertEquals(
            BundledImportAction.SKIP_COLLISION,
            decideBundledImportAction(
                manifestVersion = 1,
                logRow = null,
                existingRecipe = recipe(source = "USER"),
                existingCustomFood = customFood()
            )
        )
    }
}
