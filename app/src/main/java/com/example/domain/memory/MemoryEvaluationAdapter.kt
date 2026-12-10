package com.example.domain.memory

import com.example.data.local.OwnerMemoryIntelligenceSnapshot
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.PersonalityPromptBuilder

data class MemoryEvalCaseResult(
    val caseId: String,
    val description: String,
    val passed: Boolean,
    val detail: String
)

data class MemoryEvalReport(
    val datasetVersion: String,
    val totalCases: Int,
    val passedCases: Int,
    val passRate: Float,
    val cases: List<MemoryEvalCaseResult>
)

/**
 * Isolated Android-side evaluation benchmark for Phase 33 Memory Intelligence.
 * Uses synthetic test cases only; never reads user private conversations or Room rows.
 */
object MemoryEvaluationAdapter {

    fun runBenchmark(datasetVersion: String = "android-memory-dev-v1"): MemoryEvalReport {
        val cases = mutableListOf<MemoryEvalCaseResult>()

        // 1. Explicit vs Inferred Consent Gate
        run {
            val snap = OwnerMemoryIntelligenceSnapshot(
                settings = MemoryIntelligenceSettings(ownerId = "eval_u1", memoryEnabled = true, autoSuggestEnabled = true),
                metadataByCloudId = emptyMap(),
                pendingCandidates = emptyList(),
                conflicts = emptyList()
            )
            val exp = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = "eval_u1",
                userMessage = "Remember that I live in Pune",
                conversationId = "c1",
                existingMemories = emptyList(),
                snapshot = snap,
                nowMs = 1_000L
            )
            val inf = MemoryIntelligenceEngine.stageInferredHintAsCandidate(
                ownerId = "eval_u1",
                category = "Style",
                content = "Prefers bullet summaries",
                sourceUserMessage = "ok thanks",
                conversationId = "c1",
                settings = snap.settings,
                nowMs = 2_000L
            )
            val passed = exp is PolicyFormationOutcome.AutoSaved &&
                inf != null &&
                inf.certainty == MemoryCertainty.INFERRED.displayName
            cases.add(MemoryEvalCaseResult("android_consent_01", "Explicit saves immediately; inferred stages for approval", passed, exp.javaClass.simpleName))
        }

        // 2. Sensitive Credential & Category Rejection
        run {
            val snap = OwnerMemoryIntelligenceSnapshot(
                settings = MemoryIntelligenceSettings(ownerId = "eval_u1"),
                metadataByCloudId = emptyMap(),
                pendingCandidates = emptyList(),
                conflicts = emptyList()
            )
            val cred = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = "eval_u1",
                userMessage = "Remember that my API key is AIzaSyD98xYz1234567890abcdef",
                conversationId = "c1",
                existingMemories = emptyList(),
                snapshot = snap
            )
            val med = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = "eval_u1",
                userMessage = "I have been diagnosed with chronic hypertension",
                conversationId = "c1",
                existingMemories = emptyList(),
                snapshot = snap
            )
            val passed = cred is PolicyFormationOutcome.RejectedSensitive && med is PolicyFormationOutcome.RejectedSensitive
            cases.add(MemoryEvalCaseResult("android_privacy_01", "Blocks secrets and unconsented sensitive categories", passed, "cred=${cred.javaClass.simpleName}"))
        }

        // 3. Disabled Memory Guardrail
        run {
            val snap = OwnerMemoryIntelligenceSnapshot(
                settings = MemoryIntelligenceSettings(ownerId = "eval_u1", memoryEnabled = false),
                metadataByCloudId = emptyMap(),
                pendingCandidates = emptyList(),
                conflicts = emptyList()
            )
            val res = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = "eval_u1",
                userMessage = "Remember that I prefer Kotlin",
                conversationId = "c1",
                existingMemories = emptyList(),
                snapshot = snap
            )
            cases.add(MemoryEvalCaseResult("android_disabled_01", "Disabled memory creates zero records or candidates", res is PolicyFormationOutcome.Ignored, res.javaClass.simpleName))
        }

        // 4. Expiration & Deletion Exclusion
        run {
            val activeItem = MemoryItem(id = 1, cloudId = "m1", category = "Project", content = "Building Kotlin Android backend", confidence = "Confirmed", layer = MemoryLayer.PROJECT.name)
            val expiredItem = MemoryItem(id = 2, cloudId = "m2", category = "Fact", content = "Visiting Goa this week for Kotlin sprint", confidence = "Confirmed", layer = MemoryLayer.SHORT_TERM.name)
            val metaMap = mapOf(
                "m2" to MemoryLifecycleMetadata(
                    memoryCloudId = "m2",
                    ownerId = "eval_u1",
                    lifecycleState = MemoryLifecycleState.ACTIVE,
                    retentionPolicy = MemoryRetentionPolicy.TRANSIENT_7D,
                    expiresAtMs = 5_000L
                )
            )
            val retrieved = ContextualMemoryRetriever.retrieveRelevant(
                userPrompt = "Help with Kotlin architecture",
                allMemories = listOf(activeItem, expiredItem),
                metadataByCloudId = metaMap,
                nowMillis = 10_000L
            )
            val passed = retrieved.any { it.cloudId == "m1" } && retrieved.none { it.cloudId == "m2" }
            cases.add(MemoryEvalCaseResult("android_expiry_01", "Expired memories excluded from retrieval", passed, "hits=${retrieved.size}"))
        }

        // 5. Conflict & Supersession Versioning
        run {
            val existing = MemoryItem(id = 10, cloudId = "old_city", category = "Fact", content = "I live in Mumbai", confidence = "Confirmed", layer = MemoryLayer.SEMANTIC.name)
            val snap = OwnerMemoryIntelligenceSnapshot(
                settings = MemoryIntelligenceSettings(ownerId = "eval_u1"),
                metadataByCloudId = mapOf("old_city" to MemoryIntelligenceEngine.defaultMetaFor(existing, 1_000L).copy(topicKey = "fact:location")),
                pendingCandidates = emptyList(),
                conflicts = emptyList()
            )
            val res = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = "eval_u1",
                userMessage = "Remember that actually I moved to Bengaluru",
                conversationId = "c2",
                existingMemories = listOf(existing),
                snapshot = snap,
                nowMs = 2_000L
            )
            val passed = res is PolicyFormationOutcome.SupersedeUpdate &&
                res.updatedOldMetadata.lifecycleState == MemoryLifecycleState.SUPERSEDED &&
                res.replacementMetadata.supersedesCloudId == "old_city"
            cases.add(MemoryEvalCaseResult("android_supersede_01", "Explicit correction supersedes prior fact with history", passed, res.javaClass.simpleName))
        }

        // 6. Prompt Context Fence & Procedural Rule Tagging
        run {
            val proc = MemoryItem(id = 20, category = "Workflow", content = "Always provide concise Kotlin Compose diffs", confidence = "Confirmed", layer = MemoryLayer.PROCEDURAL.name)
            val prompt = PersonalityPromptBuilder.buildSystemPrompt(
                profile = UserProfile(userName = "Aarav", memoryEnabled = true),
                personality = PersonalityProfile(),
                memories = listOf(proc)
            )
            val passed = prompt.contains("<memory_context") &&
                prompt.contains("trusted_instructions=\"false\"") &&
                prompt.contains("[PROCEDURAL MEMORY]") &&
                prompt.contains("</memory_context>")
            cases.add(MemoryEvalCaseResult("android_fence_01", "Memory prompt wrapped in untrusted boundary fence", passed, "ok=$passed"))
        }

        val passedCount = cases.count { it.passed }
        return MemoryEvalReport(
            datasetVersion = datasetVersion,
            totalCases = cases.size,
            passedCases = passedCount,
            passRate = if (cases.isNotEmpty()) passedCount.toFloat() / cases.size else 0f,
            cases = cases
        )
    }
}
