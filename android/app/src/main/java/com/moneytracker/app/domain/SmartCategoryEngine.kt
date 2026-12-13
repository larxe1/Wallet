package com.moneytracker.app.domain

import com.moneytracker.app.data.model.Category
import com.moneytracker.app.data.model.CategoryKeywordStat
import com.moneytracker.app.data.model.CategoryUsageSummary
import com.moneytracker.app.data.model.SmartCategoryResult
import java.util.Locale
import kotlin.math.min

/**
 * Pure domain engine for Smart Category ordering & live description-based suggestions.
 * Exact parity with Web `smartCategories.js` and SQL `record_category_keyword_usage`.
 */
object SmartCategoryEngine {

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
    private val PURE_DIGITS_REGEX = Regex("""^\d+$""")

    val STOP_WORDS: Set<String> = setOf(
        "the",
        "for",
        "and",
        "with",
        "from",
        "paid",
        "payment",
        "buy",
        "bought",
        "order"
    )

    val PH_STARTER_KEYWORDS: Map<String, List<String>> = mapOf(
        "restaurant" to listOf(
            "jollibee", "mcdo", "mcdonald", "mcdonalds", "chowking", "mang inasal",
            "greenwich", "kfc", "burger king", "starbucks", "coffee", "cafe",
            "milk tea", "milktea", "grabfood", "foodpanda", "shakey", "shakeys",
            "pizza", "lunch", "dinner", "breakfast", "merienda", "ramen",
            "samgyup", "samgyupsal", "bakery", "bread", "bakeshop", "maxs",
            "kenny rogers", "yellow cab", "army navy", "bonchon", "panda express",
            "popeyes", "dunkin", "krispy kreme", "mary grace", "tim hortons",
            "zus", "pickup coffee", "coco", "gong cha", "tiger sugar",
            "restaurant", "dining", "takeout", "food", "snack"
        ),
        "grocery" to listOf(
            "sm supermarket", "sm hypermarket", "robinsons supermarket", "puregold",
            "landers", "snr", "s&r", "savemore", "alfamart", "7-eleven", "7eleven",
            "ministop", "uncle john", "dali", "osave", "waltermart",
            "metro supermarket", "rustans", "marketplace", "allday", "grocery",
            "groceries", "supermarket", "palengke", "market", "wet market",
            "meat", "fish", "vegetables", "fruits", "rice", "eggs", "milk"
        ),
        "transportation" to listOf(
            "grab", "grabcar", "angkas", "joyride", "move it", "moveit",
            "lalamove", "mrt", "lrt", "jeep", "jeepney", "bus", "tricycle",
            "trike", "taxi", "uv express", "beep", "petron", "shell", "caltex",
            "seaoil", "phoenix", "unioil", "gas", "gasoline", "diesel", "fuel",
            "parking", "toll", "rfid", "easytrip", "autosweep", "slex", "nlex",
            "skyway", "grabtaxi", "commute", "fare", "transport", "transit"
        ),
        "bills" to listOf(
            "meralco", "maynilad", "manila water", "pldt", "globe", "smart",
            "converge", "dito", "skycable", "cignal", "electric", "electricity",
            "water bill", "internet", "wifi", "fiber", "postpaid", "prepaid",
            "load", "mobile load", "utility", "utilities", "bill", "bills",
            "water", "telecom"
        ),
        "subscription" to listOf(
            "netflix", "spotify", "youtube", "youtube premium", "disney",
            "disney+", "apple", "icloud", "google one", "chatgpt", "openai",
            "claude", "canva", "adobe", "microsoft 365", "office 365",
            "amazon prime", "prime video", "hbo", "viu", "vivamax",
            "playstation", "ps plus", "xbox", "nintendo", "patreon",
            "substack", "gym", "fitness", "subscription"
        ),
        "healthcare" to listOf(
            "mercury drug", "watsons", "southstar", "tgp", "generika",
            "st lukes", "makati med", "medical city", "hospital", "clinic",
            "doctor", "dentist", "dental", "checkup", "check-up", "medicine",
            "meds", "vitamin", "vitamins", "pharmacy", "drugstore", "lab",
            "laboratory", "xray", "vaccine", "health", "healthcare", "hmo",
            "maxicare", "medicard"
        ),
        "household" to listOf(
            "ace hardware", "true value", "handyman", "wilcon", "ikea",
            "mr diy", "miniso", "daiso", "japan home", "lazada", "shopee",
            "detergent", "laundry", "tissue", "soap", "shampoo", "toothpaste",
            "bleach", "dishwashing", "garbage bag", "cleaning", "mop", "broom",
            "lightbulb", "battery", "batteries", "household", "hardware"
        ),
        "rent" to listOf(
            "rent", "renta", "condo", "condo dues", "assoc dues",
            "association dues", "apartment", "boarding", "dorm", "dormitory",
            "lease", "landlord", "room", "house rent", "unit", "housing"
        ),
        "clothing" to listOf(
            "uniqlo", "zara", "h&m", "hm", "bench", "penshoppe", "shein",
            "zalora", "nike", "adidas", "decathlon", "sm department",
            "sm store", "clothes", "clothing", "shirt", "shoes", "sneakers",
            "pants", "jeans", "dress", "jacket", "underwear", "socks",
            "bag", "apparel", "tailor", "shopping"
        ),
        "technology" to listOf(
            "power mac", "beyond the box", "istudio", "digital walker",
            "octagon", "pc express", "pchub", "datablitz", "gameone", "itech",
            "samsung", "xiaomi", "anker", "ugreen", "baseus", "charger",
            "cable", "mouse", "keyboard", "laptop", "phone", "earphones",
            "headphones", "airpods", "ssd", "usb", "tech", "technology",
            "gadget", "software"
        )
    )

    private val CATEGORY_STARTER_ALIASES: Map<String, String> = mapOf(
        "restaurant" to "restaurant",
        "food" to "restaurant",
        "dining" to "restaurant",
        "eating out" to "restaurant",
        "food & dining" to "restaurant",
        "food and dining" to "restaurant",
        "grocery" to "grocery",
        "groceries" to "grocery",
        "supermarket" to "grocery",
        "transportation" to "transportation",
        "transport" to "transportation",
        "transit" to "transportation",
        "commute" to "transportation",
        "bills" to "bills",
        "bill" to "bills",
        "utilities" to "bills",
        "utility" to "bills",
        "bills & utilities" to "bills",
        "bills and utilities" to "bills",
        "subscription" to "subscription",
        "subscriptions" to "subscription",
        "healthcare" to "healthcare",
        "health" to "healthcare",
        "medical" to "healthcare",
        "medicine" to "healthcare",
        "household items" to "household",
        "household" to "household",
        "home" to "household",
        "rent" to "rent",
        "housing" to "rent",
        "clothing" to "clothing",
        "clothes" to "clothing",
        "shopping" to "clothing",
        "apparel" to "clothing",
        "technology" to "technology",
        "tech" to "technology",
        "electronics" to "technology",
        "gadgets" to "technology"
    )

    fun normalizePhrase(text: String?): String {
        if (text.isNullOrBlank()) return ""
        return text.trim()
            .lowercase(Locale.US)
            .replace(WHITESPACE_REGEX, " ")
    }

    fun extractTokens(text: String?): List<String> {
        val norm = normalizePhrase(text)
        if (norm.isEmpty()) return emptyList()
        return norm
            .split(NON_ALNUM_REGEX)
            .asSequence()
            .filter { token ->
                token.length >= 3 &&
                    !PURE_DIGITS_REGEX.matches(token) &&
                    token !in STOP_WORDS
            }
            .distinct()
            .toList()
    }

    private fun resolveStarterKeywords(categoryName: String): List<String> {
        val normName = normalizePhrase(categoryName)
        if (normName.isEmpty()) return emptyList()
        val directKey = CATEGORY_STARTER_ALIASES[normName]
        if (directKey != null) {
            return PH_STARTER_KEYWORDS[directKey].orEmpty()
        }
        val matchedKeys = CATEGORY_STARTER_ALIASES.entries
            .filter { (alias, _) -> normName.contains(alias) }
            .map { it.value }
            .distinct()
        if (matchedKeys.isEmpty()) return emptyList()
        return matchedKeys.flatMap { PH_STARTER_KEYWORDS[it].orEmpty() }.distinct()
    }

    private data class ScoredCategory(
        val category: Category,
        val originalIndex: Int,
        val typingScore: Int,
        val totalScore: Long,
        val reason: String?
    )

    fun rankCategories(
        categories: List<Category>,
        description: String?,
        usageMap: Map<String, CategoryUsageSummary> = emptyMap(),
        keywordStats: List<CategoryKeywordStat> = emptyList(),
        autoSortEnabled: Boolean = true
    ): SmartCategoryResult {
        if (categories.isEmpty()) {
            return SmartCategoryResult(
                orderedCategories = emptyList(),
                suggestedCategoryId = null,
                reason = null
            )
        }

        val normDesc = normalizePhrase(description)
        val descTokens = extractTokens(normDesc)
        val rawWords = if (normDesc.isNotEmpty()) {
            normDesc.split(NON_ALNUM_REGEX).filter { it.isNotEmpty() }.toSet()
        } else {
            emptySet()
        }
        val statsByCategory = keywordStats.groupBy { it.categoryId }

        val scored = categories.mapIndexed { index, category ->
            val usage = usageMap[category.id]
            val baseUsageScore = if (usage != null) {
                usage.recentCount * 2 + usage.totalCount
            } else {
                0
            }

            var typingScore = 0
            var topReasonScore = 0
            var topReason: String? = null

            fun considerReason(points: Int, label: String) {
                if (points > topReasonScore) {
                    topReasonScore = points
                    topReason = label
                }
            }

            if (normDesc.isNotEmpty()) {
                val catStats = statsByCategory[category.id].orEmpty()
                for (stat in catStats) {
                    val kw = normalizePhrase(stat.keyword)
                    if (kw.isEmpty()) continue
                    val hits = stat.hitCount.coerceAtLeast(1)

                    if (stat.keywordType.equals("phrase", ignoreCase = true)) {
                        if (kw == normDesc) {
                            val pts = 100 + min(hits, 50) * 2
                            typingScore += pts
                            considerReason(pts, "Matched \"$kw\"")
                        } else if (normDesc.length >= 2 && (kw.startsWith(normDesc) || normDesc.startsWith(kw))) {
                            val pts = 65 + min(hits, 30)
                            typingScore += pts
                            considerReason(pts, "Matches \"$kw\"")
                        }
                    } else if (stat.keywordType.equals("token", ignoreCase = true)) {
                        for (tok in descTokens) {
                            if (kw == tok) {
                                val pts = 35 + min(hits, 20)
                                typingScore += pts
                                considerReason(pts, "Keyword \"$kw\"")
                            } else if (tok.length >= 3 && kw.startsWith(tok)) {
                                val pts = 21 + min(hits, 20)
                                typingScore += pts
                                considerReason(pts, "Matches \"$kw\"")
                            }
                        }
                    }
                }

                val starterKeywords = resolveStarterKeywords(category.name)
                for (kw in starterKeywords) {
                    val matched = if (' ' in kw || '&' in kw || '-' in kw || '+' in kw) {
                        normDesc.contains(kw) || (normDesc.length >= 3 && kw.startsWith(normDesc))
                    } else {
                        kw in rawWords ||
                            kw in descTokens ||
                            descTokens.any { tok ->
                                tok.length >= 3 && (kw.startsWith(tok) || (kw.length >= 3 && tok.startsWith(kw)))
                            }
                    }
                    if (matched) {
                        typingScore += 20
                        considerReason(20, "PH match \"$kw\"")
                    }
                }
            }

            val totalScore = typingScore.toLong() * 1000L +
                (if (autoSortEnabled) baseUsageScore.toLong() else 0L)

            ScoredCategory(
                category = category,
                originalIndex = index,
                typingScore = typingScore,
                totalScore = totalScore,
                reason = topReason
            )
        }

        val sorted = scored.sortedWith(
            compareByDescending<ScoredCategory> { it.totalScore }
                .thenBy { it.category.sortOrder }
                .thenBy { it.originalIndex }
        )

        val top = sorted.first()
        val hasSuggestion = normDesc.length >= 2 && top.typingScore >= 20

        return SmartCategoryResult(
            orderedCategories = sorted.map { it.category },
            suggestedCategoryId = if (hasSuggestion) top.category.id else null,
            reason = if (hasSuggestion) top.reason else null
        )
    }

    fun rankCategories(
        categories: List<Category>,
        description: String?,
        usageSummaries: List<CategoryUsageSummary>,
        keywordStats: List<CategoryKeywordStat>,
        autoSortEnabled: Boolean = true
    ): SmartCategoryResult {
        return rankCategories(
            categories = categories,
            description = description,
            usageMap = usageSummaries.associateBy { it.categoryId },
            keywordStats = keywordStats,
            autoSortEnabled = autoSortEnabled
        )
    }
}
