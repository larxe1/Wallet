package com.moneytracker.app

import com.moneytracker.app.data.local.KeyValueStorage
import com.moneytracker.app.data.local.SmartCategoryCacheStore
import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.domain.SmartCategoryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCategoryEngineTest {

    private class InMemoryStorage : KeyValueStorage {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
    }

    private val defaultCategories = listOf(
        Category(id = "c-rent", name = "Rent", icon = "home", sortOrder = 1),
        Category(id = "c-rest", name = "Restaurant", icon = "restaurant", sortOrder = 2),
        Category(id = "c-groc", name = "Grocery", icon = "grocery", sortOrder = 3),
        Category(id = "c-sub", name = "Subscription", icon = "subscription", sortOrder = 4),
        Category(id = "c-tran", name = "Transportation", icon = "transit", sortOrder = 5),
        Category(id = "c-bills", name = "Bills", icon = "bills", sortOrder = 6),
        Category(id = "c-house", name = "Household Items", icon = "household", sortOrder = 7),
        Category(id = "c-tech", name = "Technology", icon = "tech", sortOrder = 8),
        Category(id = "c-health", name = "Healthcare", icon = "health", sortOrder = 9),
        Category(id = "c-cloth", name = "Clothing", icon = "clothing", sortOrder = 10)
    )

    @Test
    fun normalizeAndExtractTokens_stripsStopWordsPureDigitsAndShortTokens() {
        assertEquals("jollibee lunch 2027", SmartCategoryEngine.normalizePhrase("  Jollibee   Lunch  2027 "))
        assertEquals("", SmartCategoryEngine.normalizePhrase("   "))

        val tokens = SmartCategoryEngine.extractTokens(
            "Paid for the Jollibee order with 500 from GrabFood and 12"
        )
        assertEquals(listOf("jollibee", "grabfood"), tokens)
    }

    @Test
    fun rankCategories_emptyDescriptionRespectsAutoSortToggle() {
        val usage = listOf(
            CategoryUsageSummary(categoryId = "c-groc", recentCount = 10, totalCount = 25), // score = 45
            CategoryUsageSummary(categoryId = "c-rest", recentCount = 4, totalCount = 12),  // score = 20
            CategoryUsageSummary(categoryId = "c-tran", recentCount = 1, totalCount = 2)    // score = 4
        )

        val autoSorted = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "",
            usageSummaries = usage,
            keywordStats = emptyList(),
            autoSortEnabled = true
        )
        assertNull(autoSorted.suggestedCategoryId)
        assertNull(autoSorted.reason)
        assertEquals("c-groc", autoSorted.orderedCategories[0].id)
        assertEquals("c-rest", autoSorted.orderedCategories[1].id)
        assertEquals("c-tran", autoSorted.orderedCategories[2].id)
        assertEquals("c-rent", autoSorted.orderedCategories[3].id) // sortOrder=1 among zero-usage

        val manualOrder = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "",
            usageSummaries = usage,
            keywordStats = emptyList(),
            autoSortEnabled = false
        )
        assertNull(manualOrder.suggestedCategoryId)
        assertEquals(defaultCategories.map { it.id }, manualOrder.orderedCategories.map { it.id })
    }

    @Test
    fun rankCategories_phStarterKeywordsSuggestsWithoutLearnedHistory() {
        val meralco = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "Meralco",
            usageSummaries = emptyList(),
            keywordStats = emptyList()
        )
        assertEquals("c-bills", meralco.suggestedCategoryId)
        assertEquals("c-bills", meralco.orderedCategories.first().id)
        assertNotNull(meralco.reason)

        val jollibee = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "Jollibee",
            usageSummaries = emptyList(),
            keywordStats = emptyList()
        )
        assertEquals("c-rest", jollibee.suggestedCategoryId)

        val angkas = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "Angkas ride",
            usageSummaries = emptyList(),
            keywordStats = emptyList()
        )
        assertEquals("c-tran", angkas.suggestedCategoryId)

        val mercury = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "Mercury Drug vitamins",
            usageSummaries = emptyList(),
            keywordStats = emptyList()
        )
        assertEquals("c-health", mercury.suggestedCategoryId)
    }

    @Test
    fun rankCategories_learnedPhraseAndTokenStatsOutrankPhStarterFallback() {
        // User personally categorizes "Starbucks" under Household Items (e.g. coffee beans) 10 times
        val stats = listOf(
            CategoryKeywordStat(
                keyword = "starbucks coffee",
                keywordType = "phrase",
                categoryId = "c-house",
                hitCount = 10
            ),
            CategoryKeywordStat(
                keyword = "starbucks",
                keywordType = "token",
                categoryId = "c-house",
                hitCount = 10
            )
        )

        val exactPhrase = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "Starbucks Coffee",
            usageSummaries = emptyList(),
            keywordStats = stats
        )
        assertEquals("c-house", exactPhrase.suggestedCategoryId)
        assertEquals("c-house", exactPhrase.orderedCategories.first().id)

        // Prefix typing >= 3 chars ("star") matches learned token & phrase prefix
        val prefixTyped = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "star",
            usageSummaries = emptyList(),
            keywordStats = stats
        )
        assertEquals("c-house", prefixTyped.suggestedCategoryId)

        // Single character ("s") must NOT suggest even if a phrase prefix exists
        val singleChar = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "s",
            usageSummaries = emptyList(),
            keywordStats = stats
        )
        assertNull(singleChar.suggestedCategoryId)
    }

    @Test
    fun smartCategoryCacheStore_persistsAndRecordsLocalKeywordUsage() {
        val storage = InMemoryStorage()
        val store = SmartCategoryCacheStore(storage)

        assertTrue(store.getCache().autoSortCategories)
        assertTrue(store.getCache().keywordStats.isEmpty())

        store.recordLocalKeywordUsage("Landers Superstore", "c-groc", nowIso = "2027-01-10T10:00:00Z")
        store.recordLocalKeywordUsage("Landers Superstore", "c-groc", nowIso = "2027-01-11T10:00:00Z")
        store.updateAutoSort(false)

        val reloaded = SmartCategoryCacheStore(storage).getCache()
        assertEquals(false, reloaded.autoSortCategories)

        val phraseStat = reloaded.keywordStats.firstOrNull {
            it.keywordType == "phrase" && it.keyword == "landers superstore" && it.categoryId == "c-groc"
        }
        assertNotNull(phraseStat)
        assertEquals(2, phraseStat!!.hitCount)

        val tokenStat = reloaded.keywordStats.firstOrNull {
            it.keywordType == "token" && it.keyword == "landers" && it.categoryId == "c-groc"
        }
        assertNotNull(tokenStat)
        assertEquals(2, tokenStat!!.hitCount)

        val usage = reloaded.usageSummaries.firstOrNull { it.categoryId == "c-groc" }
        assertNotNull(usage)
        assertEquals(2, usage!!.recentCount)
        assertEquals(2, usage.totalCount)

        val ranked = SmartCategoryEngine.rankCategories(
            categories = defaultCategories,
            description = "landers",
            usageSummaries = reloaded.usageSummaries,
            keywordStats = reloaded.keywordStats,
            autoSortEnabled = reloaded.autoSortCategories
        )
        assertEquals("c-groc", ranked.suggestedCategoryId)
    }
}
