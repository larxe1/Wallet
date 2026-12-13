package com.moneytracker.app.data.local

import android.content.Context
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.data.model.SmartCategoryCacheData
import com.moneytracker.app.domain.SmartCategoryEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Local JSON cache for Smart Category keyword stats, usage summaries, and auto-sort toggle.
 * Backed by SharedPreferences via [KeyValueStorage] so QuickLogActivity and offline mode
 * rank and suggest categories instantaneously without waiting on network.
 */
class SmartCategoryCacheStore(
    private val storage: KeyValueStorage
) {
    constructor(context: Context) : this(
        SharedPrefsKeyValueStorage(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val lock = Any()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val _cacheFlow = MutableStateFlow(readCacheInternal())
    val cacheFlow: StateFlow<SmartCategoryCacheData> = _cacheFlow.asStateFlow()

    fun getCache(): SmartCategoryCacheData = synchronized(lock) {
        val current = readCacheInternal()
        _cacheFlow.value = current
        current
    }

    fun saveCache(data: SmartCategoryCacheData) = synchronized(lock) {
        val stamped = data.copy(
            updatedAtEpochMs = if (data.updatedAtEpochMs > 0L) {
                data.updatedAtEpochMs
            } else {
                System.currentTimeMillis()
            }
        )
        storage.putString(KEY_CACHE_JSON, json.encodeToString(stamped))
        _cacheFlow.value = stamped
    }

    fun updateAutoSort(enabled: Boolean) = synchronized(lock) {
        val current = readCacheInternal()
        if (current.autoSortCategories != enabled) {
            saveCache(
                current.copy(
                    autoSortCategories = enabled,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun recordLocalKeywordUsage(
        description: String?,
        categoryId: String?,
        nowIso: String = Instant.now().toString()
    ) = synchronized(lock) {
        val cleanCatId = categoryId?.takeIf { it.isNotBlank() } ?: return@synchronized
        val phrase = SmartCategoryEngine.normalizePhrase(description)
        if (phrase.length < 2) return@synchronized

        val current = readCacheInternal()
        val statsMap = current.keywordStats
            .associateBy { Triple(it.keywordType.lowercase(), it.keyword, it.categoryId) }
            .toMutableMap()

        fun bumpStat(keywordType: String, keyword: String) {
            val key = Triple(keywordType, keyword, cleanCatId)
            val existing = statsMap[key]
            statsMap[key] = if (existing != null) {
                existing.copy(
                    hitCount = existing.hitCount + 1,
                    lastUsedAt = nowIso
                )
            } else {
                CategoryKeywordStat(
                    userId = "",
                    keyword = keyword,
                    keywordType = keywordType,
                    categoryId = cleanCatId,
                    hitCount = 1,
                    lastUsedAt = nowIso
                )
            }
        }

        bumpStat("phrase", phrase)
        for (token in SmartCategoryEngine.extractTokens(phrase)) {
            bumpStat("token", token)
        }

        val usageMap = current.usageSummaries.associateBy { it.categoryId }.toMutableMap()
        val existingUsage = usageMap[cleanCatId]
        usageMap[cleanCatId] = if (existingUsage != null) {
            existingUsage.copy(
                recentCount = existingUsage.recentCount + 1,
                totalCount = existingUsage.totalCount + 1
            )
        } else {
            CategoryUsageSummary(
                categoryId = cleanCatId,
                recentCount = 1,
                totalCount = 1
            )
        }

        saveCache(
            current.copy(
                keywordStats = statsMap.values.toList(),
                usageSummaries = usageMap.values.toList(),
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    fun clear() = synchronized(lock) {
        storage.remove(KEY_CACHE_JSON)
        _cacheFlow.value = SmartCategoryCacheData()
    }

    private fun readCacheInternal(): SmartCategoryCacheData {
        val raw = storage.getString(KEY_CACHE_JSON) ?: return SmartCategoryCacheData()
        return runCatching { json.decodeFromString<SmartCategoryCacheData>(raw) }
            .getOrDefault(SmartCategoryCacheData())
    }

    companion object {
        private const val PREFS_NAME = "money_tracker_smart_categories"
        private const val KEY_CACHE_JSON = "smart_category_cache_json"
    }
}
