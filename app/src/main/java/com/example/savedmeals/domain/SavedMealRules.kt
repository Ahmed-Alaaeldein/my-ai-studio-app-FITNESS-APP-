package com.example.savedmeals.domain

import com.example.savedmeals.data.SavedMealItemEntity
import com.example.savedmeals.data.SavedMealWithItems

sealed class SavedMealNameResult {
    data class Valid(val trimmedName: String) : SavedMealNameResult()
    data object Empty : SavedMealNameResult()
    data object TooLong : SavedMealNameResult()
    data object Duplicate : SavedMealNameResult()
}

sealed class SavedMealItemsResult {
    data object Valid : SavedMealItemsResult()
    data object Empty : SavedMealItemsResult()
    data object TooMany : SavedMealItemsResult()
}

data class SavedMealItemDraft(
    val foodId: String,
    val foodName: String,
    val servingAmount: Double,
    val servingLabel: String,
    val grams: Double
)

object SavedMealRules {
    const val MAX_NAME_LENGTH = 60
    const val MAX_ITEMS_PER_MEAL = 50

    fun validateName(
        rawName: String,
        existingNames: List<String> = emptyList(),
        currentName: String? = null
    ): SavedMealNameResult {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return SavedMealNameResult.Empty
        }
        if (trimmed.length > MAX_NAME_LENGTH) {
            return SavedMealNameResult.TooLong
        }
        if (currentName != null && trimmed.equals(currentName.trim(), ignoreCase = true)) {
            return SavedMealNameResult.Valid(trimmed)
        }
        if (existingNames.any { it.trim().equals(trimmed, ignoreCase = true) }) {
            return SavedMealNameResult.Duplicate
        }
        return SavedMealNameResult.Valid(trimmed)
    }

    fun validateItemCount(count: Int): SavedMealItemsResult {
        return when {
            count <= 0 -> SavedMealItemsResult.Empty
            count > MAX_ITEMS_PER_MEAL -> SavedMealItemsResult.TooMany
            else -> SavedMealItemsResult.Valid
        }
    }

    fun buildOrderedItems(
        mealId: Long,
        drafts: List<SavedMealItemDraft>
    ): List<SavedMealItemEntity> {
        return drafts.mapIndexed { index, draft ->
            SavedMealItemEntity(
                id = 0L,
                mealId = mealId,
                position = index,
                foodId = draft.foodId,
                foodName = draft.foodName,
                servingAmount = draft.servingAmount,
                servingLabel = draft.servingLabel,
                grams = draft.grams
            )
        }
    }

    fun sortItems(items: List<SavedMealItemEntity>): List<SavedMealItemEntity> {
        return items.sortedWith(compareBy<SavedMealItemEntity> { it.position }.thenBy { it.id })
    }
}

fun SavedMealWithItems.withSortedItems(): SavedMealWithItems {
    return copy(items = SavedMealRules.sortItems(items))
}
