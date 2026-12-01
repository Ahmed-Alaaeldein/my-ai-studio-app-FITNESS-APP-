package com.example.savedmeals.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedMealRulesTest {

    @Test
    fun trimLeadingAndTrailingWhitespaceFromName() {
        val result = SavedMealRules.validateName("   Morning Oats   ")
        assertEquals(SavedMealNameResult.Valid("Morning Oats"), result)
    }

    @Test
    fun rejectBlankOrEmptyMealName() {
        assertEquals(SavedMealNameResult.Empty, SavedMealRules.validateName(""))
        assertEquals(SavedMealNameResult.Empty, SavedMealRules.validateName("   \t\n  "))
    }

    @Test
    fun rejectNameExceedingSixtyCharacters() {
        val name61 = "a".repeat(61)
        assertEquals(SavedMealNameResult.TooLong, SavedMealRules.validateName(name61))
    }

    @Test
    fun acceptNameBetweenOneAndSixtyCharacters() {
        assertEquals(SavedMealNameResult.Valid("A"), SavedMealRules.validateName("A"))
        val name60 = "b".repeat(60)
        assertEquals(SavedMealNameResult.Valid(name60), SavedMealRules.validateName(name60))
    }

    @Test
    fun caseInsensitiveDuplicateNameComparison() {
        val existing = listOf("Post Workout", "Lunch Bowl")
        val result = SavedMealRules.validateName("  post workout ", existingNames = existing)
        assertEquals(SavedMealNameResult.Duplicate, result)
    }

    @Test
    fun renameToOwnCaseVariantSucceedsElseFails() {
        val existing = listOf("apple", "banana")
        val ownVariant = SavedMealRules.validateName(
            rawName = "Apple",
            existingNames = existing,
            currentName = "apple"
        )
        assertEquals(SavedMealNameResult.Valid("Apple"), ownVariant)

        val conflictOther = SavedMealRules.validateName(
            rawName = "BANANA",
            existingNames = existing,
            currentName = "apple"
        )
        assertEquals(SavedMealNameResult.Duplicate, conflictOther)
    }

    @Test
    fun rejectSavingWhenItemsExceedFifty() {
        assertEquals(SavedMealItemsResult.Empty, SavedMealRules.validateItemCount(0))
        assertEquals(SavedMealItemsResult.TooMany, SavedMealRules.validateItemCount(51))
    }

    @Test
    fun acceptSavingWhenItemsUpToFifty() {
        assertEquals(SavedMealItemsResult.Valid, SavedMealRules.validateItemCount(1))
        assertEquals(SavedMealItemsResult.Valid, SavedMealRules.validateItemCount(50))
    }

    @Test
    fun preserveItemOrderPositionsSequentially() {
        val drafts = listOf(
            SavedMealItemDraft("f1", "Oats", 1.0, "cup", 80.0),
            SavedMealItemDraft("f2", "Milk", 1.0, "cup", 240.0),
            SavedMealItemDraft("f3", "Honey", 1.0, "tbsp", 21.0)
        )
        val built = SavedMealRules.buildOrderedItems(mealId = 7L, drafts = drafts)
        assertEquals(listOf(0, 1, 2), built.map { it.position })
        assertEquals(listOf("f1", "f2", "f3"), built.map { it.foodId })

        val shuffled = listOf(built[2].copy(id = 3), built[0].copy(id = 1), built[1].copy(id = 2))
        val sorted = SavedMealRules.sortItems(shuffled)
        assertTrue(sorted.map { it.position } == listOf(0, 1, 2))
        assertEquals(listOf("f1", "f2", "f3"), sorted.map { it.foodId })
    }
}
