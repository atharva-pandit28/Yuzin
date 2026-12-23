package com.example.domain.observability

import com.example.domain.knowledge.evolution.CapabilityLifecycleState

data class SubsystemObservabilityEntry(
    val id: String,
    val title: String,
    val state: CapabilityLifecycleState,
    val detail: String
)

data class IntelligenceObservabilitySnapshot(
    val capturedAtMillis: Long,
    val entries: List<SubsystemObservabilityEntry>,
    val note: String = "Truthful runtime status only — no fake readiness percentages."
)

/**
 * Phase 50 Unified Intelligence Observability Hub.
 * Reports honest lifecycle states for all 10 intelligence subsystems:
 * Gemini, Groq, Teacher Council, Knowledge Engine, Research Engine,
 * Memory Engine, Personalization, Model Adaptation, Evaluation, Background Scheduler.
 */
object IntelligenceObservabilityHub {

    fun buildSnapshot(
        geminiLiveVerified: Boolean,
        geminiConfigured: Boolean,
        groqConfigured: Boolean = false,
        teacherCouncilActiveCount: Int = 0,
        knowledgeEngineAvailable: Boolean = true,
        researchAdapterAvailableCount: Int = 0,
        memoryEngineActive: Boolean = true,
        personalizationActive: Boolean = true,
        realTrainingInfraConfigured: Boolean = false,
        evaluationExecuted: Boolean = false,
        schedulerActive: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): IntelligenceObservabilitySnapshot {
        val entries = listOf(
            SubsystemObservabilityEntry(
                id = "gemini",
                title = "Gemini (Firebase AI Logic)",
                state = when {
                    geminiLiveVerified -> CapabilityLifecycleState.VERIFIED
                    geminiConfigured -> CapabilityLifecycleState.CONFIGURED_NOT_VERIFIED
                    else -> CapabilityLifecycleState.UNAVAILABLE
                },
                detail = when {
                    geminiLiveVerified -> "Live probe verified in current session."
                    geminiConfigured -> "Client configured; awaiting verified live device call / App Check token."
                    else -> "FirebaseApp not initialized."
                }
            ),
            SubsystemObservabilityEntry(
                id = "groq",
                title = "Groq",
                state = if (groqConfigured) CapabilityLifecycleState.CONFIGURED_NOT_VERIFIED
                else CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
                detail = if (groqConfigured) "Server-side key configured; auto-fallback disabled."
                else "Optional backend adapter implemented; server-side Groq credentials not configured."
            ),
            SubsystemObservabilityEntry(
                id = "teacher_council",
                title = "Teacher Council",
                state = if (teacherCouncilActiveCount > 0) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
                detail = "$teacherCouncilActiveCount external teacher(s) active (OpenAI / Claude / Groq server-side only)."
            ),
            SubsystemObservabilityEntry(
                id = "knowledge_engine",
                title = "Knowledge Engine",
                state = if (knowledgeEngineAvailable) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.UNAVAILABLE,
                detail = "Versioned, approval-gated local RAG & evolution engine ready (Room v16)."
            ),
            SubsystemObservabilityEntry(
                id = "research_engine",
                title = "Research Engine",
                state = if (researchAdapterAvailableCount > 0) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
                detail = if (researchAdapterAvailableCount > 0) "$researchAdapterAvailableCount retrieval adapter(s) available."
                else "No live external retrieval provider configured."
            ),
            SubsystemObservabilityEntry(
                id = "memory_engine",
                title = "Memory Engine",
                state = if (memoryEngineActive) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.UNAVAILABLE,
                detail = "Owner-scoped, consent-gated autobiographical recall active."
            ),
            SubsystemObservabilityEntry(
                id = "personalization",
                title = "Personalization",
                state = if (personalizationActive) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.UNAVAILABLE,
                detail = "5-bucket adaptive learning with explicit correction superseding active."
            ),
            SubsystemObservabilityEntry(
                id = "model_adaptation",
                title = "Model Adaptation",
                state = if (realTrainingInfraConfigured) CapabilityLifecycleState.CONFIGURED_NOT_VERIFIED
                else CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
                detail = "Controlled proposals & audits ready; neural training disabled without approved GPU infra."
            ),
            SubsystemObservabilityEntry(
                id = "evaluation",
                title = "Evaluation",
                state = if (evaluationExecuted) CapabilityLifecycleState.VERIFIED
                else CapabilityLifecycleState.IMPLEMENTED,
                detail = if (evaluationExecuted) "Deterministic dev & held-out evaluation executed."
                else "Benchmark & regression suites implemented; tap run to execute."
            ),
            SubsystemObservabilityEntry(
                id = "background_scheduler",
                title = "Background Scheduler",
                state = if (schedulerActive) CapabilityLifecycleState.AVAILABLE
                else CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
                detail = if (schedulerActive) "Consent-gated schedule active with cadence bounds."
                else "Idle until user explicitly enables a consented refresh schedule."
            )
        )
        return IntelligenceObservabilitySnapshot(
            capturedAtMillis = nowMillis,
            entries = entries
        )
    }
}
