package com.example.recipes.bundled.domain

import com.example.customfoods.data.CustomFoodEntity
import com.example.recipes.bundled.data.BundledRecipeLogEntity
import com.example.recipes.data.RecipeEntity

enum class BundledImportAction {
    CREATE,
    UPDATE,
    SKIP_UP_TO_DATE,
    SKIP_USER_OWNED,
    SKIP_DELETED,
    SKIP_COLLISION
}

/**
 * Pure decision function for bundled recipe import actions.
 *
 * Precedence:
 * 1. No log row: `CREATE` unless a `recipes` or `custom_foods` row already occupies the stable ID (`SKIP_COLLISION`).
 * 2. Log row exists, but recipe or custom food is gone: `SKIP_DELETED` (tombstone never resurrects).
 * 3. Log row exists, recipe exists, `source != "BUNDLED"`: `SKIP_USER_OWNED` (never overwrite user edits).
 * 4. Log row exists, recipe is `"BUNDLED"`: `UPDATE` only if `manifestVersion > logRow.importedVersion`, else `SKIP_UP_TO_DATE`.
 */
fun decideBundledImportAction(
    manifestVersion: Int,
    logRow: BundledRecipeLogEntity?,
    existingRecipe: RecipeEntity?,
    existingCustomFood: CustomFoodEntity?
): BundledImportAction {
    if (logRow == null) {
        return if (existingRecipe != null || existingCustomFood != null) {
            BundledImportAction.SKIP_COLLISION
        } else {
            BundledImportAction.CREATE
        }
    }

    if (existingRecipe == null || existingCustomFood == null) {
        return BundledImportAction.SKIP_DELETED
    }

    if (existingRecipe.source != "BUNDLED") {
        return BundledImportAction.SKIP_USER_OWNED
    }

    return if (manifestVersion > logRow.importedVersion) {
        BundledImportAction.UPDATE
    } else {
        BundledImportAction.SKIP_UP_TO_DATE
    }
}
