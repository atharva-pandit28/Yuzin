package com.example.domain.memory

import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer

/**
 * Intelligent contextual memory retrieval:
 * Evaluates semantic relevance between the current conversation and stored memories.
 * Prevents negative injection (irrelevant memory pollution) and ensures project/preference
 * continuity without hallucinating.
 */
object ContextualMemoryRetriever {

    private val STOP_WORDS = setOf(
        "the", "a", "an", "is", "are", "was", "were", "and", "or", "but", "in", "on", "at",
        "to", "for", "with", "about", "that", "this", "it", "i", "you", "me", "my", "we", "use",
        "hai", "ho", "ka", "ki", "ke", "ko", "se", "par", "mein", "aur", "ya", "toh", "ye", "woh",
        "should", "what", "how", "can", "will", "would", "do", "does", "did"
    )

    private val PROJECT_TRIGGERS = setOf(
        "project", "app", "code", "architecture", "database", "build", "stack", "feature",
        "room", "compose", "kotlin", "backend", "api", "bug", "deploy", "test", "repo",
        "flutter", "react", "android", "engine", "design", "model", "migration", "decision"
    )

    private val FOOD_TRIGGERS = setOf(
        "cook", "dinner", "lunch", "breakfast", "eat", "recipe", "diet", "dish", "meal",
        "food", "vegetable", "vegetables", "vegetarian", "vegan", "spicy", "sweet", "restaurant"
    )

    private val EPISODIC_TRIGGERS = setOf(
        "remember", "last time", "we talked", "earlier", "yesterday", "before", "history",
        "milestone", "event", "happened", "discussion", "याद", "पिछली बार", "पहले"
    )

    private val STYLE_TRIGGERS = setOf(
        "style", "language", "hinglish", "hindi", "english", "short", "concise", "brief",
        "talk", "speak", "tone", "reply", "roast", "direct"
    )

    data class ScoredMemory(
        val memory: MemoryItem,
        val score: Float
    )

    /**
     * Retrieves up to [maxResults] relevant memories for the current prompt.
     * Irrelevant memories are strictly filtered out (negative injection protection).
     */
    fun retrieveRelevant(
        userPrompt: String,
        allMemories: List<MemoryItem>,
        maxResults: Int = 8,
        minRelevanceThreshold: Float = 0.25f
    ): List<MemoryItem> {
        if (allMemories.isEmpty()) return emptyList()

        val promptTokens = tokenize(userPrompt)
        val lowerPrompt = userPrompt.lowercase()

        val isProjectContext = PROJECT_TRIGGERS.any { lowerPrompt.contains(it) }
        val isFoodContext = FOOD_TRIGGERS.any { lowerPrompt.contains(it) }
        val isEpisodicContext = EPISODIC_TRIGGERS.any { lowerPrompt.contains(it) }
        val isStyleContext = STYLE_TRIGGERS.any { lowerPrompt.contains(it) }

        val scored = mutableListOf<ScoredMemory>()

        for (item in allMemories) {
            val layer = item.memoryLayer
            val contentTokens = tokenize(item.content)
            val categoryTokens = tokenize(item.category)
            val allMemoryTokens = contentTokens.union(categoryTokens)

            var score = 0f

            // 1. Exact and root token matching (e.g. vegetable <-> vegetarian)
            var overlapCount = 0
            for (pt in promptTokens) {
                for (mt in allMemoryTokens) {
                    if (pt == mt || (pt.length >= 5 && mt.length >= 5 && pt.take(5) == mt.take(5))) {
                        overlapCount++
                        break
                    }
                }
            }
            if (overlapCount > 0) {
                score += overlapCount * 0.45f
            }

            // 2. Layer-specific topical boosts
            when (layer) {
                MemoryLayer.PROJECT -> {
                    if (isProjectContext) {
                        score += 0.55f
                        if (lowerPrompt.contains(item.category.lowercase())) {
                            score += 0.35f
                        }
                    } else if (overlapCount == 0) {
                        // Suppress technical project memory if topic is non-technical
                        score = 0f
                    }
                }

                MemoryLayer.EPISODIC -> {
                    if (isEpisodicContext) {
                        score += 0.50f
                    } else if (overlapCount == 0) {
                        score = 0f
                    }
                }

                MemoryLayer.SEMANTIC -> {
                    val itemHasFoodContent = FOOD_TRIGGERS.any { item.content.lowercase().contains(it) }
                    if (isFoodContext && itemHasFoodContent) {
                        score += 0.50f
                    } else if (overlapCount == 0) {
                        score = 0f
                    } else {
                        score += 0.20f
                    }
                }

                MemoryLayer.INTERACTION -> {
                    if (isStyleContext || overlapCount > 0) {
                        score += 0.50f
                    } else {
                        score = 0f
                    }
                }

                MemoryLayer.SHORT_TERM -> {
                    if (overlapCount > 0) score += 0.25f
                }
            }

            // 3. Confirmed vs Inferred weighting (only if memory is genuinely relevant)
            if (score > 0f && item.isConfirmed) {
                score += 0.1f
            }

            // Keep only if above threshold (Negative injection protection)
            if (score >= minRelevanceThreshold) {
                scored.add(ScoredMemory(memory = item, score = score))
            }
        }

        // Sort descending by relevance score, take up to maxResults
        return scored.sortedByDescending { it.score }
            .take(maxResults)
            .map { it.memory }
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .split(Regex("""[^a-zA-Z0-9\u0900-\u097F]+"""))
            .filter { it.length > 2 && !STOP_WORDS.contains(it) }
            .toSet()
    }
}
