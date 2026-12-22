package com.example.domain.ai

import com.google.firebase.ai.type.ThinkingLevel

enum class AiBudgetMode(val displayName: String, val dailyTokenLimit: Long, val monthlyTokenLimit: Long) {
    ECONOMY("Economy (Fast Lite Priority)", dailyTokenLimit = 40_000L, monthlyTokenLimit = 600_000L),
    BALANCED("Balanced (Recommended)", dailyTokenLimit = 120_000L, monthlyTokenLimit = 2_000_000L),
    HIGH("High Capacity", dailyTokenLimit = 350_000L, monthlyTokenLimit = 6_000_000L)
}

data class ModelGenerationProfile(
    val modelName: String,
    val fallbackModelName: String,
    val tierUsed: ModelTier,
    val temperature: Float,
    val topP: Float,
    val maxOutputTokens: Int,
    val thinkingLevel: ThinkingLevel? = null,
    val enableSearch: Boolean = false,
    val timeoutMs: Long = 60_000L,
    val wasDowngradedForBudget: Boolean = false
)

/**
 * Centralized, verified Gemini model registry for Firebase AI Logic.
 *
 * Uses only current Gemini 3.x / 4.x identifiers documented for Firebase AI Logic:
 * - gemini-3.8-flash: Default balanced workhorse (Spark & Blaze; requires LOW thinking, never MINIMAL).
 * - gemini-3.5-flash-lite: Ultra-fast, low-cost tier & resilient fallback (supports MINIMAL thinking).
 * - gemini-4-hydrogen: Optional next-gen balanced Flash tier (requires LOW thinking, never MINIMAL).
 * - gemini-4-argon: Optional complex STEM/reasoning tier (requires Firebase Blaze billing; OFF by default).
 */
object ModelConfigRegistry {
    const val MODEL_BALANCED_FLASH = "gemini-3.8-flash"
    const val MODEL_FAST_LITE = "gemini-3.5-flash-lite"
    const val MODEL_HYDROGEN = "gemini-4-hydrogen"
    const val MODEL_DEEP_REASONING = "gemini-4-argon"

    val supportedModels: List<String> = listOf(
        MODEL_BALANCED_FLASH,
        MODEL_FAST_LITE,
        MODEL_HYDROGEN,
        MODEL_DEEP_REASONING
    )

    /**
     * Returns the lowest-latency supported ThinkingLevel for a Gemini model on Firebase BoM 34.17.0.
     * Passing null on gemini-3.8-flash / gemini-4-hydrogen defaults to unbounded MEDIUM/HIGH thinking
     * which can exhaust small maxOutputTokens budgets and cause empty responses or timeouts.
     */
    fun recommendedThinkingLevelFor(modelName: String): ThinkingLevel? {
        val normalized = modelName.trim().lowercase()
        return when {
            normalized.startsWith("gemini-3.5-flash-lite") -> ThinkingLevel.MINIMAL
            normalized.startsWith("gemini-3.8-flash") -> ThinkingLevel.LOW
            normalized.startsWith("gemini-4-hydrogen") -> ThinkingLevel.LOW
            normalized.startsWith("gemini-4-argon") -> ThinkingLevel.LOW
            normalized.contains("flash-lite") -> ThinkingLevel.MINIMAL
            else -> null
        }
    }

    fun resolveProfile(
        classification: TaskClassification,
        budgetMode: AiBudgetMode = AiBudgetMode.BALANCED,
        allowDeepBlazeModel: Boolean = false,
        isSoftBudgetPressure: Boolean = false,
        concisePreferred: Boolean = false
    ): ModelGenerationProfile {
        // Determine effective tier under Balanced cost discipline & Spark safety
        val requestedTier = classification.recommendedTier
        var downgraded = false

        val effectiveTier = when {
            // Budget soft cap or Economy mode routes non-critical tasks to FAST_LITE
            isSoftBudgetPressure && requestedTier != ModelTier.FAST_LITE -> {
                downgraded = true
                ModelTier.FAST_LITE
            }
            budgetMode == AiBudgetMode.ECONOMY && !classification.requiresLiveSearch && classification.category != AiTaskCategory.DEEP_RESEARCH -> {
                if (requestedTier != ModelTier.FAST_LITE) downgraded = true
                ModelTier.FAST_LITE
            }
            // Only activate Blaze-only gemini-4-argon when explicitly opted in by configuration
            requestedTier == ModelTier.DEEP_REASONING && allowDeepBlazeModel -> ModelTier.DEEP_REASONING
            requestedTier == ModelTier.DEEP_REASONING -> ModelTier.BALANCED_FLASH
            else -> requestedTier
        }

        val (primaryModel, fallbackModel) = when (effectiveTier) {
            ModelTier.FAST_LITE -> MODEL_FAST_LITE to MODEL_BALANCED_FLASH
            ModelTier.BALANCED_FLASH -> MODEL_BALANCED_FLASH to MODEL_FAST_LITE
            ModelTier.DEEP_REASONING -> MODEL_DEEP_REASONING to MODEL_BALANCED_FLASH
        }

        val maxTokens = when {
            classification.category == AiTaskCategory.CASUAL_CHAT -> if (concisePreferred) 700 else 1024
            classification.category == AiTaskCategory.DEEP_RESEARCH -> 2800
            classification.category == AiTaskCategory.PROGRAMMING_CODE -> 2400
            classification.category == AiTaskCategory.DOCUMENT_ANALYSIS -> 2000
            classification.complexity == TaskComplexity.HIGH -> 2000
            concisePreferred -> 900
            else -> 1600
        }

        val thinkingLevel = when {
            effectiveTier == ModelTier.FAST_LITE -> ThinkingLevel.MINIMAL
            classification.category == AiTaskCategory.CASUAL_CHAT -> recommendedThinkingLevelFor(primaryModel)
            classification.category in setOf(
                AiTaskCategory.MATHEMATICS,
                AiTaskCategory.PROGRAMMING_CODE,
                AiTaskCategory.COMPLEX_REASONING,
                AiTaskCategory.DEEP_RESEARCH
            ) -> if (classification.complexity == TaskComplexity.HIGH) ThinkingLevel.MEDIUM else ThinkingLevel.LOW
            else -> recommendedThinkingLevelFor(primaryModel)
        }

        val timeout = when {
            classification.category == AiTaskCategory.CASUAL_CHAT -> 30_000L
            classification.complexity == TaskComplexity.HIGH || classification.requiresLiveSearch -> 45_000L
            else -> 35_000L
        }

        return ModelGenerationProfile(
            modelName = primaryModel,
            fallbackModelName = fallbackModel,
            tierUsed = effectiveTier,
            temperature = classification.suggestedTemperature.coerceIn(0.0f, 1.0f),
            topP = if (classification.suggestedTemperature <= 0.3f) 0.9f else 0.95f,
            maxOutputTokens = maxTokens,
            thinkingLevel = thinkingLevel,
            enableSearch = classification.requiresLiveSearch,
            timeoutMs = timeout,
            wasDowngradedForBudget = downgraded
        )
    }
}
