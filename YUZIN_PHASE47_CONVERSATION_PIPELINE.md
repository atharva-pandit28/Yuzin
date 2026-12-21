# YUZIN PHASE 47: UNIFIED CONVERSATION PIPELINE

Every user turn follows a bounded, intent-aware pipeline in `ConversationEngine.kt` (supporting both `getResponse()` and `streamResponse()`):

1. **Input & Safety Pre-Check:** Trimming, owner resolution (`profile.ownerId`), distress detection (`PersonalityPromptBuilder.isDistressContext`).
2. **Context Resolution & Intent Detection:** `DialogueContextTracker.analyze()` (language, Hindi/Hinglish code-mixing, referents) → `AiTaskClassifier.classify()` (10 `AiTaskCategory` values including `MATHEMATICS`, `PROGRAMMING_CODE`, `PERSONAL_MEMORY`, `CURRENT_INFO`, `DEEP_RESEARCH`).
3. **Exact Local Short-Circuit:** `OfflineKnowledgeBase.resolveTimeOrDateQuery()` handles clock/date queries locally (`LOCAL_CLOCK`) without wasting tokens.
4. **Bounded Research & Knowledge Retrieval:** `ResearchPlanner.plan()` + `UniversalKnowledgeEngine.analyzeQuery()` + `prepareKnowledgeRagBundle()` (`KnowledgeGapAnalyzer`, `MultiDocumentReasoningEngine`) skipped on distress/casual/action turns.
5. **Reasoning & Static Verification (Upgraded in Phase 47):** `AdvancedReasoningEngine.assess()` enriched with:
   - Phase 45 `AdvancedMathVerifier.verify()` on `MATHEMATICS` turns (equations, mismatches, boundary warnings).
   - Bounded Phase 45 `StaticCodeAndDebugAnalyzer.analyze()` on `PROGRAMMING_CODE` turns (`<= 12,000` chars with code/stack-trace cues; zero code execution, credential redaction).
6. **Memory Retrieval:** `ContextualMemoryRetriever.retrieveRelevant()` activates when `profile.memoryEnabled && (classification.usesPersonalMemory || isDistress)`.
7. **Emotion-Aware & Personalization Calibration (Upgraded in Phase 47):**
   - `conversationIntelEngine.analyzeTurn()` computes tone, empathy, humor/debate guardrails, and language continuity.
   - Optional `personalizationDirectiveProvider` merges Phase 46 `AdaptiveCommunicationPlan.directiveSummary` (capped at 400 chars, suppressed during distress).
   - Approved behaviour examples merged via `approvedBehaviourExamplesProvider`.
8. **Prompt Assembly & History Budgeting:** `PersonalityPromptBuilder.buildSystemPrompt()` separates `<memory_context trusted_instructions="false">` from knowledge and history; `costAndCacheEngine.trimConversationHistory()` bounds history (`1100` tokens casual / `3000` tokens complex).
9. **Provider Execution:** Active production chat stays strictly on **Gemini via Firebase AI Logic** (`gemini-3.8-flash` default, `gemini-3.5-flash-lite` fallback, opt-in `gemini-4-argon`). Hard token-budget gate falls back honestly to local response when exceeded.
10. **Response Delivery, Sanitization & Lifecycle Callbacks:** Strips internal `[MEMORY:...]` tags during streaming; dispatches `onKnowledgeIntelligenceTurn`, `onConversationIntelligenceTurn`, `onProviderExecutionOutcome`, and `onResearchLifecycleUpdate` callbacks.
11. **Voice Consistency:** `SpokenResponseFormatter.format()` + `NaturalSpeechPreparer.prepareForSpeech()` align voice output with text without altering intent.
