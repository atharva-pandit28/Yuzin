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

    private val BILINGUAL_SYNONYMS: Map<String, Set<String>> = buildMap {
        fun group(vararg terms: String) {
            val s = terms.toSet()
            terms.forEach { put(it, s) }
        }
        group("kotlin", "android", "compose", "coroutine", "room", "gradle", "jetpack")
        group("vegetarian", "vegetable", "vegan", "plant", "diet", "shakahari", "शाकाहारी")
        group("goal", "target", "aim", "dream", "lakshya", "लक्ष्य", "exam", "interview")
        group("project", "app", "build", "startup", "architecture", "system", "प्रोजेक्ट")
        group("language", "hindi", "hinglish", "english", "bhasha", "भाषा", "tone", "style")
        group("fitness", "workout", "gym", "run", "health", "exercise", "व्यायाम")
        group("study", "exam", "upsc", "jee", "learning", "revision", "पढ़ाई")
        group("coffee", "tea", "chai", "caffeine", "कॉफी", "चाय")
        group("live", "lives", "lived", "moved", "based", "reside", "resides", "location", "city")
    }

    data class ScoredMemory(
        val memory: MemoryItem,
        val score: Float
    )

    /**
     * Retrieves up to [maxResults] relevant memories for the current prompt.
     * Supports multilingual/concept matching, duplicate suppression, confirmed priority,
     * and recent-turn referential expansion without negative injection into unrelated turns.
     */
    @JvmOverloads
    fun retrieveRelevant(
        userPrompt: String,
        allMemories: List<MemoryItem>,
        maxResults: Int = 8,
        minRelevanceThreshold: Float = 0.25f,
        recentMessages: List<com.example.data.model.ConversationMessage> = emptyList(),
        metadataByCloudId: Map<String, MemoryLifecycleMetadata> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<MemoryItem> {
        val activePool = allMemories.filter { item ->
            if (item.isDeleted) return@filter false
            val meta = metadataByCloudId[item.cloudId]
            if (meta != null && !meta.isRetrievable(nowMillis)) return@filter false
            true
        }
        if (activePool.isEmpty()) return emptyList()

        val lowerPrompt = userPrompt.lowercase()
        val isBroadPersonalRecall = listOf(
            "what do you remember", "do you remember about me", "my memories",
            "about me", "know about me", "याद है", "मेरे बारे", "यादें"
        ).any { lowerPrompt.contains(it) }
        if (isBroadPersonalRecall) {
            return deduplicateMemories(
                activePool.sortedWith(
                    compareByDescending<MemoryItem> { metadataByCloudId[it.cloudId]?.pinned == true }
                        .thenByDescending { it.isConfirmed }
                        .thenByDescending { it.timestamp }
                )
            ).take(maxResults)
        }

        val basePromptTokens = tokenize(userPrompt)
        val isGreetingOrCasualStatus = lowerPrompt.trimEnd('!', '.', '?', ' ') in setOf(
            "hi", "hey", "hello", "yo", "sup", "ok", "okay", "thanks", "thank you",
            "nothing much", "not much", "just chilling", "good morning", "good evening"
        ) || lowerPrompt.contains("nothing just") || lowerPrompt.contains("kam kar raha") ||
            lowerPrompt.contains("kaam kar raha") || lowerPrompt.contains("exhausted today")

        if (isGreetingOrCasualStatus) {
            return emptyList()
        }

        val isReferentialFollowUp = recentMessages.isNotEmpty() && (
            basePromptTokens.size <= 3 ||
                lowerPrompt.contains("about this") ||
                lowerPrompt.contains("about that") ||
                lowerPrompt.contains("do you think") ||
                lowerPrompt.contains("why") ||
                lowerPrompt.contains("second one") ||
                lowerPrompt.contains("first one") ||
                lowerPrompt.contains("iska ") ||
                lowerPrompt.contains("ye ")
            )
        val recentWindowText = if (isReferentialFollowUp) {
            recentMessages.takeLast(3).joinToString(" ") { it.text }
        } else ""
        val combinedLower = "$lowerPrompt ${recentWindowText.lowercase()}".trim()
        val promptTokens = if (recentWindowText.isNotBlank()) {
            basePromptTokens.union(tokenize(recentWindowText))
        } else {
            basePromptTokens
        }
        val expandedPromptTokens = promptTokens.flatMap { expandMemorySynonyms(it) }.toSet()

        val isProjectContext = PROJECT_TRIGGERS.any { combinedLower.contains(it) }
        val isFoodContext = FOOD_TRIGGERS.any { combinedLower.contains(it) }
        val isEpisodicContext = EPISODIC_TRIGGERS.any { combinedLower.contains(it) }
        val isStyleContext = STYLE_TRIGGERS.any { combinedLower.contains(it) }

        val scored = mutableListOf<ScoredMemory>()

        for (item in activePool) {
            val layer = item.memoryLayer
            val meta = metadataByCloudId[item.cloudId]
            val contentTokens = tokenize(item.content)
            val categoryTokens = tokenize(item.category)
            val allMemoryTokens = contentTokens.union(categoryTokens)

            var score = 0f

            // 1. Exact, stemmed, prefix, and bilingual synonym overlap
            var overlapCount = 0
            for (pt in expandedPromptTokens) {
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
                        if (combinedLower.contains(item.category.lowercase())) {
                            score += 0.35f
                        }
                    } else if (overlapCount == 0) {
                        score = 0f
                    }
                }

                MemoryLayer.PROCEDURAL -> {
                    if (isProjectContext || isStyleContext || overlapCount > 0) {
                        score += 0.52f
                    } else {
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

            // 3. Confirmed & pinned weighting (only if memory is genuinely relevant)
            if (score > 0f && item.isConfirmed) {
                score += 0.1f
            }
            if (score > 0f && meta != null) {
                val decayedImp = MemoryIntelligenceEngine.computeDecayedImportance(
                    meta = meta,
                    layer = layer,
                    confirmed = item.isConfirmed,
                    nowMs = nowMillis
                )
                score += (decayedImp * 0.15f) + if (meta.pinned) 0.12f else 0f
            }

            // Keep only if above threshold (Negative injection protection)
            if (score >= minRelevanceThreshold) {
                scored.add(ScoredMemory(memory = item, score = score))
            }
        }

        val sorted = scored
            .sortedWith(
                compareByDescending<ScoredMemory> { it.score }
                    .thenByDescending { it.memory.isConfirmed }
                    .thenByDescending { it.memory.timestamp }
            )
            .map { it.memory }

        return deduplicateMemories(sorted).take(maxResults)
    }

    private fun deduplicateMemories(items: List<MemoryItem>): List<MemoryItem> {
        if (items.size <= 1) return items
        val seen = mutableSetOf<String>()
        val result = mutableListOf<MemoryItem>()
        for (item in items) {
            val normalized = item.content.lowercase()
                .replace(Regex("""[^a-z0-9\u0900-\u097F]+"""), " ")
                .trim()
            if (seen.add(normalized)) {
                result.add(item)
            }
        }
        return result
    }

    private fun expandMemorySynonyms(token: String): Set<String> {
        val exact = BILINGUAL_SYNONYMS[token]
        if (exact != null) return exact
        for ((k, group) in BILINGUAL_SYNONYMS) {
            if (token.length >= 5 && k.length >= 5 && token.take(5) == k.take(5)) {
                return group + token
            }
        }
        return setOf(token)
    }

    private fun stem(token: String): String {
        if (token.any { it in '\u0900'..'\u097F' } || token.length <= 4) return token
        return when {
            token.endsWith("ing") && token.length > 6 -> token.dropLast(3)
            token.endsWith("es") && token.length > 5 -> token.dropLast(2)
            token.endsWith("s") && !token.endsWith("ss") && token.length > 4 -> token.dropLast(1)
            else -> token
        }
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .split(Regex("""[^a-zA-Z0-9\u0900-\u097F]+"""))
            .filter { it.length > 2 && !STOP_WORDS.contains(it) }
            .map { stem(it) }
            .toSet()
    }
}
