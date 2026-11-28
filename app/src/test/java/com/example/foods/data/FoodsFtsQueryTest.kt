package com.example.foods.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FoodsFtsQueryTest {

    @Test
    fun testSingleWordPrefixMatch() {
        // "chick" -> "\"chick*\"" (quotes around token + asterisk inside)
        val result = buildFtsMatchQuery("chick")
        assertEquals("\"chick*\"", result)
    }

    @Test
    fun testMultipleWordsImplicitAnd() {
        // "chicken breast" -> "\"chicken*\" \"breast*\"" (both tokens, implicit AND)
        val result = buildFtsMatchQuery("chicken breast")
        assertEquals("\"chicken*\" \"breast*\"", result)
    }

    @Test
    fun testDoubleQuotesStrippedFromUserTokens() {
        // User inputs with quotes: quotes removed first so they do not break FTS syntax
        val result1 = buildFtsMatchQuery("\"chick\"")
        assertEquals("\"chick*\"", result1)

        val result2 = buildFtsMatchQuery("\"chicken\" \"breast\"")
        assertEquals("\"chicken*\" \"breast*\"", result2)

        val result3 = buildFtsMatchQuery("chicken \"breast\"")
        assertEquals("\"chicken*\" \"breast*\"", result3)
    }

    @Test
    fun testHyphensColonsParenthesesDoNotThrow() {
        // Hyphens, colons, parentheses replaced safely with whitespace
        val resultHyphen = buildFtsMatchQuery("chicken-breast")
        assertEquals("\"chicken*\" \"breast*\"", resultHyphen)

        val resultColon = buildFtsMatchQuery("category: poultry")
        assertEquals("\"category*\" \"poultry*\"", resultColon)

        val resultParens = buildFtsMatchQuery("chicken (raw)")
        assertEquals("\"chicken*\" \"raw*\"", resultParens)

        val resultComplex = buildFtsMatchQuery("USDA_SR_LEGACY:171287 - (egg) \"fresh\"")
        assertEquals("\"USDA*\" \"SR*\" \"LEGACY*\" \"171287*\" \"egg*\" \"fresh*\"", resultComplex)
    }

    @Test
    fun testOnlySymbolsReturnsEmptyResult() {
        // Symbol-only queries must never throw and must return empty string
        val result1 = buildFtsMatchQuery("::: --- ((( ))) \"\"\"")
        assertEquals("", result1)

        val result2 = buildFtsMatchQuery("!@#$%^&*()_+-=[]{}|;':,.<>?/")
        assertEquals("", result2)

        val result3 = buildFtsMatchQuery("*** \"\"\" --- :::")
        assertEquals("", result3)
    }

    @Test
    fun testEmptyAndBlankQueryReturnsEmptyResult() {
        assertEquals("", buildFtsMatchQuery(""))
        assertEquals("", buildFtsMatchQuery("   "))
        assertEquals("", buildFtsMatchQuery("\t\n"))
    }

    @Test
    fun testFtsKeywordsOnlyReturnsEmptyResult() {
        // FTS operators when alone should not produce stray operator tokens
        assertEquals("", buildFtsMatchQuery("AND"))
        assertEquals("", buildFtsMatchQuery("OR NOT"))
        assertEquals("", buildFtsMatchQuery("and or not"))
    }
}
