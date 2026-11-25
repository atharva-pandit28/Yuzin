package com.example.domain.ai

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AiUsageMetrics(
    val promptTokens: Int = 0,
    val candidateTokens: Int = 0,
    val thoughtsTokens: Int = 0,
    val cachedTokens: Int = 0,
    val totalTokens: Int = 0,
    val latencyMs: Long = 0L,
    val modelUsed: String = ModelConfigRegistry.MODEL_BALANCED_FLASH,
    val isEstimated: Boolean = false,
    val timeToFirstTokenMs: Long = 0L
)

data class AiUsageSnapshot(
    val ownerId: String = "local_user",
    val dateKey: String = "",
    val monthKey: String = "",
    val todayTokens: Long = 0L,
    val todayRequests: Int = 0,
    val monthlyTokens: Long = 0L,
    val monthlyRequests: Int = 0,
    val cacheHitsToday: Int = 0,
    val dedupHitsToday: Int = 0,
    val researchCallsToday: Int = 0,
    val groundedTurnsToday: Int = 0,
    val searchFallbacksToday: Int = 0,
    val lastModelUsed: String = "NONE",
    val lastTaskCategory: String = "NONE",
    val lastLatencyMs: Long = 0L,
    val budgetMode: AiBudgetMode = AiBudgetMode.BALANCED,
    val allowDeepBlazeModel: Boolean = false,
    val lastTimeToFirstTokenMs: Long = 0L
) {
    val dailyUsageRatio: Float
        get() = if (budgetMode.dailyTokenLimit <= 0L) 0f else (todayTokens.toFloat() / budgetMode.dailyTokenLimit.toFloat()).coerceIn(0f, 1.5f)

    val isSoftBudgetPressure: Boolean
        get() = todayTokens >= (budgetMode.dailyTokenLimit * 0.80).toLong() ||
            monthlyTokens >= (budgetMode.monthlyTokenLimit * 0.80).toLong()

    val isHardBudgetExceeded: Boolean
        get() = todayTokens >= budgetMode.dailyTokenLimit || monthlyTokens >= budgetMode.monthlyTokenLimit
}

/**
 * Manages token budgeting, context-window trimming, owner-isolated static response caching,
 * in-flight request deduplication, and privacy-safe usage telemetry.
 */
class AiCostAndCacheEngine(
    private val context: Context? = null,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private data class CachedReply(
        val response: AiResponse,
        val createdAtMs: Long
    )

    private val lock = Any()
    private val maxCacheEntries = 80
    private val cacheTtlMs = 6 * 60 * 60 * 1000L // 6 hours for static general knowledge

    private val lruCache = object : LinkedHashMap<String, CachedReply>(maxCacheEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedReply>?): Boolean {
            return size > maxCacheEntries
        }
    }

    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<AiResponse>>()
    private val inMemoryUsage = ConcurrentHashMap<String, AiUsageSnapshot>()

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        // Conservative ~3.8 chars/token approximation accounting for English + Devanagari/Hinglish punctuation
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }

    /**
     * Trims conversation history from newest backward within a token budget so long
     * past messages or pasted articles never blow up input token cost or exceed context.
     */
    fun trimConversationHistory(
        historyPairs: List<Pair<String, String>>,
        maxHistoryTokens: Int = 2600,
        maxMessages: Int = 10
    ): List<Pair<String, String>> {
        if (historyPairs.isEmpty()) return emptyList()
        val selected = mutableListOf<Pair<String, String>>()
        var remainingTokens = maxHistoryTokens

        for ((role, rawText) in historyPairs.takeLast(maxMessages).asReversed()) {
            val clean = rawText.trim()
            if (clean.isBlank()) continue
            val msgTokens = estimateTokens(clean) + 6
            if (msgTokens <= remainingTokens) {
                selected.add(role to clean)
                remainingTokens -= msgTokens
            } else if (remainingTokens >= 80 && selected.size < 2) {
                // Keep a bounded tail of the most recent turn even if very large
                val maxChars = (remainingTokens - 6) * 4
                val clipped = clean.take(maxChars.coerceAtLeast(120)) + "…"
                selected.add(role to clipped)
                break
            } else {
                break
            }
        }
        return selected.asReversed()
    }

    fun buildCacheKey(
        ownerId: String,
        prompt: String,
        category: AiTaskCategory,
        language: String,
        gear: ConversationGear
    ): String {
        val normalizedPrompt = prompt.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        val digest = sha256Short("$normalizedPrompt|${category.name}|${language.lowercase(Locale.ROOT)}|${gear.name}")
        return "${ownerId.ifBlank { "local_user" }}|$digest"
    }

    fun getCachedStaticReply(
        ownerId: String,
        cacheKey: String,
        allowCache: Boolean
    ): AiResponse? {
        if (!allowCache) return null
        val keyPrefix = "${ownerId.ifBlank { "local_user" }}|"
        if (!cacheKey.startsWith(keyPrefix)) return null

        val now = nowProvider()
        synchronized(lock) {
            val hit = lruCache[cacheKey] ?: return null
            if (now - hit.createdAtMs > cacheTtlMs) {
                lruCache.remove(cacheKey)
                return null
            }
            return hit.response
        }
    }

    fun putCachedStaticReply(
        ownerId: String,
        cacheKey: String,
        response: AiResponse,
        allowCache: Boolean
    ) {
        if (!allowCache || !response.isLiveGemini || response.replyText.isBlank()) return
        val keyPrefix = "${ownerId.ifBlank { "local_user" }}|"
        if (!cacheKey.startsWith(keyPrefix)) return

        synchronized(lock) {
            lruCache[cacheKey] = CachedReply(response = response, createdAtMs = nowProvider())
        }
    }

    /**
     * Coalesces concurrent identical requests for the same owner, avoiding duplicate API billing.
     */
    suspend fun executeDeduplicated(
        dedupKey: String,
        onDedupHit: () -> Unit = {},
        block: suspend () -> AiResponse
    ): AiResponse {
        val newDeferred = CompletableDeferred<AiResponse>()
        val existing = inFlightRequests.putIfAbsent(dedupKey, newDeferred)
        if (existing != null) {
            onDedupHit()
            return existing.await()
        }
        return try {
            val result = block()
            newDeferred.complete(result)
            result
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightRequests.remove(dedupKey, newDeferred)
        }
    }

    fun invalidateOwner(ownerId: String) {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        val prefix = "$cleanOwner|"
        synchronized(lock) {
            val iter = lruCache.keys.iterator()
            while (iter.hasNext()) {
                if (iter.next().startsWith(prefix)) iter.remove()
            }
        }
        inFlightRequests.keys.filter { it.startsWith(prefix) }.forEach { key ->
            inFlightRequests.remove(key)?.cancel()
        }
    }

    fun clearAllCaches() {
        synchronized(lock) {
            lruCache.clear()
        }
        inFlightRequests.values.forEach { it.cancel() }
        inFlightRequests.clear()
    }

    fun getUsageSnapshot(ownerId: String): AiUsageSnapshot {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        val (dateKey, monthKey) = currentPeriodKeys()
        val stored = loadOwnerSnapshot(cleanOwner)
        return rollOverIfPeriodChanged(stored, dateKey, monthKey)
    }

    fun updateBudgetPolicy(
        ownerId: String,
        budgetMode: AiBudgetMode,
        allowDeepBlazeModel: Boolean
    ): AiUsageSnapshot {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        val current = getUsageSnapshot(cleanOwner)
        val updated = current.copy(
            budgetMode = budgetMode,
            allowDeepBlazeModel = allowDeepBlazeModel
        )
        saveOwnerSnapshot(updated)
        return updated
    }

    fun recordUsage(
        ownerId: String,
        metrics: AiUsageMetrics,
        category: AiTaskCategory,
        wasCacheHit: Boolean = false,
        wasDedupHit: Boolean = false,
        wasResearchCall: Boolean = false,
        wasGroundedVerified: Boolean = false,
        wasSearchFallback: Boolean = false
    ): AiUsageSnapshot {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        synchronized(lock) {
            val current = getUsageSnapshot(cleanOwner)
            val totalDelta = if (wasCacheHit || wasDedupHit) 0L else metrics.totalTokens.coerceAtLeast(0).toLong()
            val reqDelta = if (wasCacheHit || wasDedupHit) 0 else 1
            val updated = current.copy(
                todayTokens = current.todayTokens + totalDelta,
                todayRequests = current.todayRequests + reqDelta,
                monthlyTokens = current.monthlyTokens + totalDelta,
                monthlyRequests = current.monthlyRequests + reqDelta,
                cacheHitsToday = current.cacheHitsToday + if (wasCacheHit) 1 else 0,
                dedupHitsToday = current.dedupHitsToday + if (wasDedupHit) 1 else 0,
                researchCallsToday = current.researchCallsToday + if (wasResearchCall && !wasCacheHit && !wasDedupHit) 1 else 0,
                groundedTurnsToday = current.groundedTurnsToday + if (wasGroundedVerified && !wasCacheHit) 1 else 0,
                searchFallbacksToday = current.searchFallbacksToday + if (wasSearchFallback && !wasCacheHit) 1 else 0,
                lastModelUsed = metrics.modelUsed,
                lastTaskCategory = category.name,
                lastLatencyMs = metrics.latencyMs,
                lastTimeToFirstTokenMs = metrics.timeToFirstTokenMs
            )
            saveOwnerSnapshot(updated)
            return updated
        }
    }

    fun recordDedupHit(ownerId: String): AiUsageSnapshot {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        synchronized(lock) {
            val current = getUsageSnapshot(cleanOwner)
            val updated = current.copy(dedupHitsToday = current.dedupHitsToday + 1)
            saveOwnerSnapshot(updated)
            return updated
        }
    }

    fun resetOwnerUsageStats(ownerId: String): AiUsageSnapshot {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        val (dateKey, monthKey) = currentPeriodKeys()
        val current = getUsageSnapshot(cleanOwner)
        val reset = AiUsageSnapshot(
            ownerId = cleanOwner,
            dateKey = dateKey,
            monthKey = monthKey,
            budgetMode = current.budgetMode,
            allowDeepBlazeModel = current.allowDeepBlazeModel
        )
        saveOwnerSnapshot(reset)
        return reset
    }

    private fun currentPeriodKeys(): Pair<String, String> {
        val now = Date(nowProvider())
        val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val monthFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        return dayFmt.format(now) to monthFmt.format(now)
    }

    private fun rollOverIfPeriodChanged(
        snapshot: AiUsageSnapshot,
        dateKey: String,
        monthKey: String
    ): AiUsageSnapshot {
        if (snapshot.dateKey == dateKey && snapshot.monthKey == monthKey) return snapshot
        val sameMonth = snapshot.monthKey == monthKey
        val rolled = snapshot.copy(
            dateKey = dateKey,
            monthKey = monthKey,
            todayTokens = 0L,
            todayRequests = 0,
            cacheHitsToday = 0,
            dedupHitsToday = 0,
            researchCallsToday = 0,
            groundedTurnsToday = 0,
            searchFallbacksToday = 0,
            monthlyTokens = if (sameMonth) snapshot.monthlyTokens else 0L,
            monthlyRequests = if (sameMonth) snapshot.monthlyRequests else 0
        )
        saveOwnerSnapshot(rolled)
        return rolled
    }

    private fun prefsName(ownerId: String): String {
        val safeHash = sha256Short(ownerId)
        return "yuzin_ai_usage_$safeHash"
    }

    private fun loadOwnerSnapshot(ownerId: String): AiUsageSnapshot {
        inMemoryUsage[ownerId]?.let { return it }
        val ctx = context ?: return AiUsageSnapshot(ownerId = ownerId)
        val prefs = ctx.getSharedPreferences(prefsName(ownerId), Context.MODE_PRIVATE)
        val modeStr = prefs.getString("budget_mode", AiBudgetMode.BALANCED.name) ?: AiBudgetMode.BALANCED.name
        val mode = try {
            AiBudgetMode.valueOf(modeStr)
        } catch (_: Exception) {
            AiBudgetMode.BALANCED
        }
        return AiUsageSnapshot(
            ownerId = ownerId,
            dateKey = prefs.getString("date_key", "").orEmpty(),
            monthKey = prefs.getString("month_key", "").orEmpty(),
            todayTokens = prefs.getLong("today_tokens", 0L),
            todayRequests = prefs.getInt("today_requests", 0),
            monthlyTokens = prefs.getLong("monthly_tokens", 0L),
            monthlyRequests = prefs.getInt("monthly_requests", 0),
            cacheHitsToday = prefs.getInt("cache_hits_today", 0),
            dedupHitsToday = prefs.getInt("dedup_hits_today", 0),
            researchCallsToday = prefs.getInt("research_calls_today", 0),
            groundedTurnsToday = prefs.getInt("grounded_turns_today", 0),
            searchFallbacksToday = prefs.getInt("search_fallbacks_today", 0),
            lastModelUsed = prefs.getString("last_model", "NONE").orEmpty(),
            lastTaskCategory = prefs.getString("last_category", "NONE").orEmpty(),
            lastLatencyMs = prefs.getLong("last_latency_ms", 0L),
            budgetMode = mode,
            allowDeepBlazeModel = prefs.getBoolean("allow_deep_blaze", false),
            lastTimeToFirstTokenMs = prefs.getLong("last_ttft_ms", 0L)
        ).also { inMemoryUsage[ownerId] = it }
    }

    private fun saveOwnerSnapshot(snapshot: AiUsageSnapshot) {
        inMemoryUsage[snapshot.ownerId] = snapshot
        val ctx = context ?: return
        ctx.getSharedPreferences(prefsName(snapshot.ownerId), Context.MODE_PRIVATE).edit()
            .putString("date_key", snapshot.dateKey)
            .putString("month_key", snapshot.monthKey)
            .putLong("today_tokens", snapshot.todayTokens)
            .putInt("today_requests", snapshot.todayRequests)
            .putLong("monthly_tokens", snapshot.monthlyTokens)
            .putInt("monthly_requests", snapshot.monthlyRequests)
            .putInt("cache_hits_today", snapshot.cacheHitsToday)
            .putInt("dedup_hits_today", snapshot.dedupHitsToday)
            .putInt("research_calls_today", snapshot.researchCallsToday)
            .putInt("grounded_turns_today", snapshot.groundedTurnsToday)
            .putInt("search_fallbacks_today", snapshot.searchFallbacksToday)
            .putString("last_model", snapshot.lastModelUsed)
            .putString("last_category", snapshot.lastTaskCategory)
            .putLong("last_latency_ms", snapshot.lastLatencyMs)
            .putLong("last_ttft_ms", snapshot.lastTimeToFirstTokenMs)
            .putString("budget_mode", snapshot.budgetMode.name)
            .putBoolean("allow_deep_blaze", snapshot.allowDeepBlazeModel)
            .apply()
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}
