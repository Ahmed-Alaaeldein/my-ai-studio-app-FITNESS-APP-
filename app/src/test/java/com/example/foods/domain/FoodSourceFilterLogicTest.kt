package com.example.foods.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodSourceFilterLogicTest {

    @Test
    fun decideSearchRouting_all_with_blank_query_skips_custom_and_delegates_default() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("ALL", "")
        assertFalse(decision.queryCustom)
        assertTrue(decision.queryDefault)
        assertNull(decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_all_with_non_blank_query_queries_both() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("ALL", "apple")
        assertTrue(decision.queryCustom)
        assertTrue(decision.queryDefault)
        assertNull(decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_custom_with_blank_query_lists_all_custom() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("CUSTOM", "")
        assertTrue(decision.queryCustom)
        assertFalse(decision.queryDefault)
        assertNull(decision.defaultSourceKey)
        assertTrue(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_custom_with_non_blank_query_queries_only_custom() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("CUSTOM", "shake")
        assertTrue(decision.queryCustom)
        assertFalse(decision.queryDefault)
        assertNull(decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_specific_source_with_blank_query_returns_no_queries() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("USDA_SR_LEGACY", "")
        assertFalse(decision.queryCustom)
        assertFalse(decision.queryDefault)
        assertEquals("USDA_SR_LEGACY", decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_specific_source_with_non_blank_query_queries_only_that_source() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("USDA_SR_LEGACY", "butter")
        assertFalse(decision.queryCustom)
        assertTrue(decision.queryDefault)
        assertEquals("USDA_SR_LEGACY", decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun decideSearchRouting_unknown_source_queries_only_that_source() {
        val decision = FoodSourceFilterLogic.decideSearchRouting("FUTURE_SOURCE_KEY", "bread")
        assertFalse(decision.queryCustom)
        assertTrue(decision.queryDefault)
        assertEquals("FUTURE_SOURCE_KEY", decision.defaultSourceKey)
        assertFalse(decision.listAllCustomWhenBlank)
    }

    @Test
    fun buildSourceMenuItems_first_item_is_all_sources_without_count() {
        val sources = listOf(FoodSourceCount("USDA_SR_LEGACY", 7793))
        val items = FoodSourceFilterLogic.buildSourceMenuItems(sources, customCount = 0)

        assertEquals("ALL", items.first().key)
        assertNull(items.first().count)
    }

    @Test
    fun buildSourceMenuItems_omits_custom_when_custom_count_is_zero() {
        val sources = listOf(
            FoodSourceCount("USDA_SR_LEGACY", 7793),
            FoodSourceCount("USDA_FOUNDATION", 163)
        )
        val items = FoodSourceFilterLogic.buildSourceMenuItems(sources, customCount = 0)

        assertEquals(3, items.size)
        assertEquals("ALL", items[0].key)
        assertEquals("USDA_SR_LEGACY", items[1].key)
        assertEquals(7793, items[1].count)
        assertEquals("USDA_FOUNDATION", items[2].key)
        assertEquals(163, items[2].count)
        assertFalse(items.any { it.key == "CUSTOM" })
    }

    @Test
    fun buildSourceMenuItems_includes_custom_when_custom_count_is_greater_than_zero() {
        val sources = listOf(
            FoodSourceCount("USDA_SR_LEGACY", 7793),
            FoodSourceCount("USDA_FOUNDATION", 163)
        )
        val items = FoodSourceFilterLogic.buildSourceMenuItems(sources, customCount = 5)

        assertEquals(4, items.size)
        assertEquals("ALL", items[0].key)
        assertEquals("USDA_SR_LEGACY", items[1].key)
        assertEquals("USDA_FOUNDATION", items[2].key)
        assertEquals("CUSTOM", items[3].key)
        assertEquals(5, items[3].count)
    }

    @Test
    fun buildSourceMenuItems_preserves_unknown_source_keys() {
        val sources = listOf(
            FoodSourceCount("OPEN_FOOD_FACTS", 12000),
            FoodSourceCount("USDA_SR_LEGACY", 7793)
        )
        val items = FoodSourceFilterLogic.buildSourceMenuItems(sources, customCount = 2)

        assertEquals(4, items.size)
        assertEquals("ALL", items[0].key)
        assertEquals("OPEN_FOOD_FACTS", items[1].key)
        assertEquals(12000, items[1].count)
        assertEquals("USDA_SR_LEGACY", items[2].key)
        assertEquals("CUSTOM", items[3].key)
    }
}
