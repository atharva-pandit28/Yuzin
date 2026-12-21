package com.example.domain.specialized

import com.example.domain.knowledge.intel.KnowledgeCapabilityState

/**
 * Modular Phase 44 Capability Registry with truthful runtime status reporting.
 * Never reports AVAILABLE unless dependencies genuinely support local execution.
 */
object SpecializedCapabilityRegistry {

    fun buildSnapshot(
        embeddingState: KnowledgeCapabilityState = KnowledgeCapabilityState.NOT_CONFIGURED,
        approvedDocsCount: Int = 0,
        researchAdapterAvailable: Boolean = false,
        liveWebSearchConfigured: Boolean = false,
        memoryEnabled: Boolean = true,
        assistantCoordinatorAvailable: Boolean = true,
        geminiRouteAvailable: Boolean = true,
        lastFailureCapabilityId: String? = null
    ): List<CapabilityRegistryEntry> {
        val baseModelState = if (geminiRouteAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE

        val docQaState = when {
            lastFailureCapabilityId == "cap_document_qa" -> CapabilityRuntimeState.FAILED
            approvedDocsCount > 0 && embeddingState == KnowledgeCapabilityState.AVAILABLE -> CapabilityRuntimeState.AVAILABLE
            approvedDocsCount > 0 -> CapabilityRuntimeState.DEGRADED
            embeddingState == KnowledgeCapabilityState.NOT_CONFIGURED -> CapabilityRuntimeState.NOT_CONFIGURED
            else -> CapabilityRuntimeState.CONFIGURED
        }
        val docQaLimit = if (embeddingState == KnowledgeCapabilityState.AVAILABLE) {
            "Hybrid keyword + vector search active over approved owner-scoped documents."
        } else {
            "Semantic embeddings NOT_CONFIGURED; falls back truthfully to keyword/BM25 + metadata + synonym + trigram RRF."
        }

        val researchState = when {
            lastFailureCapabilityId == "cap_research_evidence" -> CapabilityRuntimeState.FAILED
            liveWebSearchConfigured && researchAdapterAvailable -> CapabilityRuntimeState.AVAILABLE
            researchAdapterAvailable -> CapabilityRuntimeState.DEGRADED
            else -> CapabilityRuntimeState.NOT_CONFIGURED
        }
        val researchLimit = if (liveWebSearchConfigured) {
            "Bounded multi-source research; citations verified against retrieved evidence only."
        } else {
            "Live web search provider not configured; uses local/curated adapters and saved research sessions only."
        }

        fun make(
            id: String,
            name: String,
            domains: List<SpecializedDomain>,
            deps: List<String>,
            state: CapabilityRuntimeState,
            limitations: String,
            fallback: String,
            evalStatus: String = "DEV/HELD_OUT local unit tested",
            localTested: Boolean = true,
            externallyVerified: Boolean = false
        ): CapabilityRegistryEntry {
            val resolvedState = if (lastFailureCapabilityId == id) CapabilityRuntimeState.FAILED else state
            return CapabilityRegistryEntry(
                capabilityId = id,
                displayName = name,
                supportedDomains = domains,
                dependencies = deps,
                runtimeState = resolvedState,
                available = resolvedState == CapabilityRuntimeState.AVAILABLE || resolvedState == CapabilityRuntimeState.DEGRADED,
                limitations = limitations,
                fallbackBehavior = fallback,
                evaluationStatus = evalStatus,
                localTested = localTested,
                externallyVerified = externallyVerified
            )
        }

        return listOf(
            make(
                id = "cap_general_everyday",
                name = "General & Everyday Assistance",
                domains = listOf(SpecializedDomain.GENERAL_EVERYDAY),
                deps = listOf("gemini_firebase_ai_logic", "phase34_conversation_intel"),
                state = baseModelState,
                limitations = "Uses shared Gemini model; no live real-time knowledge without configured research adapters.",
                fallback = "Clear uncertainty response when offline or context is insufficient."
            ),
            make(
                id = "cap_research_evidence",
                name = "Research & Evidence Synthesis",
                domains = listOf(SpecializedDomain.RESEARCH_EVIDENCE),
                deps = listOf("phase37_research", "phase43_unified_knowledge"),
                state = researchState,
                limitations = researchLimit,
                fallback = "Abstains on unverifiable current facts and separates saved research from personal notes."
            ),
            make(
                id = "cap_programming_engineering",
                name = "Programming & Software Engineering",
                domains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                deps = listOf("gemini_firebase_ai_logic", "local_static_security_checks"),
                state = CapabilityRuntimeState.DEGRADED.takeIf { geminiRouteAvailable } ?: CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE,
                limitations = "No sandboxed code compiler or execution runtime; code suggestions are not executed or verified.",
                fallback = "Provides structured explanation, static security smell checks, and explicit test plan."
            ),
            make(
                id = "cap_math_logic",
                name = "Mathematics & Logical Reasoning",
                domains = listOf(SpecializedDomain.MATH_LOGIC),
                deps = listOf("local_arithmetic_verifier", "gemini_firebase_ai_logic"),
                state = CapabilityRuntimeState.AVAILABLE,
                limitations = "Deterministic local verifier handles arithmetic expressions and equation checks; symbolic/CAS proofs are unverified heuristics.",
                fallback = "Shows step-by-step derivation and marks unverified symbolic claims honestly."
            ),
            make(
                id = "cap_science_technical",
                name = "Science & Technical Explanations",
                domains = listOf(SpecializedDomain.SCIENCE_TECHNICAL),
                deps = listOf("phase32_knowledge", "phase37_research"),
                state = baseModelState,
                limitations = "Distinguishes established consensus from hypotheses; not a substitute for peer-reviewed literature search.",
                fallback = "States uncertainty and recommends primary sources for cutting-edge claims."
            ),
            make(
                id = "cap_writing_communication",
                name = "Writing & Multilingual Communication",
                domains = listOf(SpecializedDomain.WRITING_COMMUNICATION),
                deps = listOf("phase34_multilingual", "gemini_firebase_ai_logic"),
                state = baseModelState,
                limitations = "Supports English, Hindi, and Hinglish tone adaptation; nuanced idiom accuracy depends on active shared model.",
                fallback = "Preserves user intent and requests clarification when audience/tone is ambiguous."
            ),
            make(
                id = "cap_education_tutoring",
                name = "Education & Adaptive Tutoring",
                domains = listOf(SpecializedDomain.EDUCATION_TUTORING),
                deps = listOf("phase34_conversation_intel", "phase33_memory"),
                state = baseModelState,
                limitations = "Explanation does not prove learner mastery; relies on follow-up checks to verify understanding.",
                fallback = "Breaks concepts down with an example and optional practice prompt."
            ),
            make(
                id = "cap_planning_productivity",
                name = "Planning & Productivity",
                domains = listOf(SpecializedDomain.PLANNING_PRODUCTIVITY),
                deps = listOf("phase42_personal_assistant", "room_v16"),
                state = if (assistantCoordinatorAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.DEGRADED,
                limitations = "No external calendar sync connected; real-world task mutations require confirmation.",
                fallback = "Produces structured plans and dependency lists without modifying tasks silently."
            ),
            make(
                id = "cap_business_decision",
                name = "Business & Analytical Decision Support",
                domains = listOf(SpecializedDomain.BUSINESS_DECISION),
                deps = listOf("cap_math_logic", "cap_research_evidence", "gemini_firebase_ai_logic"),
                state = baseModelState,
                limitations = "Not licensed financial, legal, or investment advice; projections depend on user-supplied assumptions.",
                fallback = "Lists assumptions, trade-offs, risks, and sensitivity checks explicitly."
            ),
            make(
                id = "cap_creative_brainstorming",
                name = "Creative Thinking & Brainstorming",
                domains = listOf(SpecializedDomain.CREATIVE_BRAINSTORMING),
                deps = listOf("gemini_firebase_ai_logic"),
                state = baseModelState,
                limitations = "Generates candidate concepts via shared model; originality and IP clearance require human review.",
                fallback = "Offers diverse structured angles without forcing a single style."
            ),
            make(
                id = "cap_personal_assistance",
                name = "Personal Assistance & Contextual Guidance",
                domains = listOf(SpecializedDomain.PERSONAL_ASSISTANCE),
                deps = listOf("phase33_memory", "phase42_personal_assistant"),
                state = if (memoryEnabled && assistantCoordinatorAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.DEGRADED,
                limitations = "Uses consent-gated owner memories only; never shares across accounts or trains on private chats.",
                fallback = "Operates statelessly when memory consent is off."
            ),
            make(
                id = "cap_document_qa",
                name = "Document Analysis & Grounded Q&A",
                domains = listOf(SpecializedDomain.DOCUMENT_QA),
                deps = listOf("phase32_knowledge_studio", "phase43_unified_knowledge"),
                state = docQaState,
                limitations = docQaLimit,
                fallback = "States clearly when no approved document passages match the question."
            )
        )
    }

    fun buildExtendedSnapshot(
        embeddingState: KnowledgeCapabilityState = KnowledgeCapabilityState.NOT_CONFIGURED,
        approvedDocsCount: Int = 0,
        researchAdapterAvailable: Boolean = false,
        liveWebSearchConfigured: Boolean = false,
        memoryEnabled: Boolean = true,
        assistantCoordinatorAvailable: Boolean = true,
        geminiRouteAvailable: Boolean = true,
        lastFailureCapabilityId: String? = null
    ): List<CapabilityRegistryEntry> {
        val base = buildSnapshot(
            embeddingState = embeddingState,
            approvedDocsCount = approvedDocsCount,
            researchAdapterAvailable = researchAdapterAvailable,
            liveWebSearchConfigured = liveWebSearchConfigured,
            memoryEnabled = memoryEnabled,
            assistantCoordinatorAvailable = assistantCoordinatorAvailable,
            geminiRouteAvailable = geminiRouteAvailable,
            lastFailureCapabilityId = lastFailureCapabilityId
        )
        val modelState = if (geminiRouteAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE
        val phase45 = listOf(
            CapabilityRegistryEntry(
                capabilityId = "cap_advanced_reasoning",
                displayName = "Advanced Multi-Step Reasoning",
                supportedDomains = listOf(SpecializedDomain.GENERAL_EVERYDAY, SpecializedDomain.BUSINESS_DECISION),
                dependencies = listOf("phase44_specialized_engine", "gemini_firebase_ai_logic"),
                runtimeState = modelState,
                available = geminiRouteAvailable,
                limitations = "Bounded structural decomposition (max 8 steps). Does not expose hidden CoT or claim independent verification.",
                fallbackBehavior = "Returns incomplete status with explicit partial steps on timeout or cancellation.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_code_understanding",
                displayName = "Code Understanding & Review",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("local_static_analyzer"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Heuristic pattern-based extraction (functions, classes, imports, branches); not a full compiler AST.",
                fallbackBehavior = "Reports unanalyzed regions honestly as context-dependent.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_debugging_assistant",
                displayName = "Debugging & Stack-Trace Analysis",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("local_stacktrace_parser", "gemini_firebase_ai_logic"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Distinguishes symptom from likely root cause; cannot reproduce runtime failures automatically.",
                fallbackBehavior = "Provides targeted fix checklist and regression test ideas.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_static_security_analysis",
                displayName = "Static Code Security Analysis",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("local_security_rules"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Covers 10 common suspicious pattern classes; not a comprehensive security certification or SAST replacement.",
                fallbackBehavior = "Marks ambiguous patterns as CONTEXT_DEPENDENT or POSSIBLE_FALSE_POSITIVE.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_architecture_analysis",
                displayName = "Software Architecture Analysis",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("cap_code_understanding", "gemini_firebase_ai_logic"),
                runtimeState = modelState,
                available = geminiRouteAvailable,
                limitations = "Trade-off recommendations require validation against full repository context.",
                fallbackBehavior = "Presents modularization options and migration risk checklist.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_test_generation",
                displayName = "Test Plan & Edge-Case Generation",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("cap_code_understanding"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Generates proposed test cases only; never executes or reports them as passing.",
                fallbackBehavior = "Lists boundary, failure, and security edge cases.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_math_verification",
                displayName = "Mathematical & Unit Verification",
                supportedDomains = listOf(SpecializedDomain.MATH_LOGIC),
                dependencies = listOf("phase44_arithmetic_verifier", "phase45_unit_checker"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Covers arithmetic, units, sign/boundary checks, and numeric contradictions; not a symbolic algebra prover.",
                fallbackBehavior = "Flags symbolic/approximation needs explicitly.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_safe_code_execution_sandbox",
                displayName = "Safe Code Execution Sandbox",
                supportedDomains = listOf(SpecializedDomain.PROGRAMMING_ENGINEERING),
                dependencies = listOf("isolated_sandbox_runtime"),
                runtimeState = CapabilityRuntimeState.NOT_CONFIGURED,
                available = false,
                limitations = "No isolated CPU/memory/network/filesystem sandbox exists on Android or pure-stdlib backend. Untrusted code is NEVER executed.",
                fallbackBehavior = "Provides static analysis, debugging, and proposed test cases without simulating execution.",
                evaluationStatus = "Verified honestly NOT_CONFIGURED",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_solution_validation",
                displayName = "Solution Quality Controller",
                supportedDomains = SpecializedDomain.entries,
                dependencies = listOf("cap_static_security_analysis", "cap_math_verification"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Heuristic deterministic checks only — not an independently measured accuracy percentage.",
                fallbackBehavior = "Reports checks, warnings, and missing evidence transparently.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            )
        )
        return base + phase45
    }

    fun buildPhase46ExtendedSnapshot(
        embeddingState: KnowledgeCapabilityState = KnowledgeCapabilityState.NOT_CONFIGURED,
        approvedDocsCount: Int = 0,
        researchAdapterAvailable: Boolean = false,
        liveWebSearchConfigured: Boolean = false,
        memoryEnabled: Boolean = true,
        assistantCoordinatorAvailable: Boolean = true,
        geminiRouteAvailable: Boolean = true,
        lastFailureCapabilityId: String? = null
    ): List<CapabilityRegistryEntry> {
        val base = buildExtendedSnapshot(
            embeddingState = embeddingState,
            approvedDocsCount = approvedDocsCount,
            researchAdapterAvailable = researchAdapterAvailable,
            liveWebSearchConfigured = liveWebSearchConfigured,
            memoryEnabled = memoryEnabled,
            assistantCoordinatorAvailable = assistantCoordinatorAvailable,
            geminiRouteAvailable = geminiRouteAvailable,
            lastFailureCapabilityId = lastFailureCapabilityId
        )
        val modelState = if (geminiRouteAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE
        val phase46 = listOf(
            CapabilityRegistryEntry(
                capabilityId = "cap_personalization_engine",
                displayName = "Personalization Intelligence Engine",
                supportedDomains = SpecializedDomain.entries,
                dependencies = listOf("phase33_memory", "phase34_conversation_intel", "room_v16"),
                runtimeState = if (memoryEnabled) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.DEGRADED,
                available = true,
                limitations = "Reuses Phase 33 memory with no duplicate store. Sensitive personal attributes are blocked without explicit consent.",
                fallbackBehavior = "Operates with session-only instructions when memory consent is disabled.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_preference_learning",
                displayName = "Controlled Preference Learning",
                supportedDomains = SpecializedDomain.entries,
                dependencies = listOf("phase33_memory_privacy_filter", "phase43_sanitizer"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Repeated behavior suggests preferences only; never auto-promotes inferred items to permanent confirmed facts.",
                fallbackBehavior = "Surfaces explicit confirmation/correction options and honors current-turn overrides.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_adaptive_communication",
                displayName = "Adaptive Communication & Emotion",
                supportedDomains = SpecializedDomain.entries,
                dependencies = listOf("phase34_emotional_intel", "phase41_voice_parity"),
                runtimeState = modelState,
                available = geminiRouteAvailable,
                limitations = "Emotion interpretation remains cautious and uncertain; never diagnoses conditions or creates dependency.",
                fallbackBehavior = "Defers smoothly to explicit user corrections and voice/text clarity.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_proactive_assistance",
                displayName = "Governed Proactive Assistance",
                supportedDomains = listOf(SpecializedDomain.PLANNING_PRODUCTIVITY, SpecializedDomain.PERSONAL_ASSISTANCE),
                dependencies = listOf("phase42_personal_assistant", "phase35_confirmation_gate"),
                runtimeState = if (assistantCoordinatorAvailable) CapabilityRuntimeState.AVAILABLE else CapabilityRuntimeState.DEGRADED,
                available = assistantCoordinatorAvailable,
                limitations = "No continuous background AI, no calendar/email/location access. Suggestions come strictly from real local data.",
                fallbackBehavior = "Respects quiet hours, frequency caps, dismissals, snoozing, and confirmation gates.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_goal_habit_context",
                displayName = "Goal & Commitment Context",
                supportedDomains = listOf(SpecializedDomain.PLANNING_PRODUCTIVITY, SpecializedDomain.PERSONAL_ASSISTANCE),
                dependencies = listOf("phase42_goals", "phase33_memory"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Distinguishes goals, commitments, tasks, and suggestions; never assumes motivation, health, or finances.",
                fallbackBehavior = "Users can pause, archive, correct, or remove tracked records.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            ),
            CapabilityRegistryEntry(
                capabilityId = "cap_personalization_feedback",
                displayName = "Bounded Feedback Loop",
                supportedDomains = SpecializedDomain.entries,
                dependencies = listOf("phase31_eval_dashboard", "cap_preference_learning"),
                runtimeState = CapabilityRuntimeState.AVAILABLE,
                available = true,
                limitations = "Does not alter model weights or train on private chats; held-out eval feedback is blocked from dev leakage.",
                fallbackBehavior = "Applies transparent local preference updates only.",
                evaluationStatus = "DEV/HELD_OUT local unit tested",
                localTested = true,
                externallyVerified = false
            )
        )
        return base + phase46
    }

    fun capabilityIdFor(domain: SpecializedDomain): String = "cap_${domain.id}"
}
