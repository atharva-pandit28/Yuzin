# YUZIN PHASE 47: CROSS-SYSTEM INTEGRATION MATRIX

| Connection | Owner | Inputs / Outputs | Boundary / Failure Handling | Status |
|---|---|---|---|---|
| **Knowledge Engine ↔ Research Intelligence** | `ConversationEngine` + `ResearchPlanner` | Query + prior sources → `KnowledgeGapReport` / `ResearchPlan` | Skipped on distress; untrusted URLs rejected by `SourceEvaluationEngine` | `VERIFIED` |
| **Knowledge Engine ↔ Memories** | `PersonalityPromptBuilder` | Separate prompt XML blocks (`<memory_context>` vs knowledge chunks) | `trusted_instructions="false"`, sanitized by `RetrievedContentSanitizer` | `VERIFIED` |
| **Memories ↔ Personal Assistant** | `PersonalAssistantCoordinator` | Approved `MemoryItem`s → goal/task context | Owner-scoped (`ownerId`); no duplicate memory DB | `VERIFIED` |
| **Emotional Intel ↔ Conversation Engine** | `ConversationEngine.conversationIntelEngine` | Turn text/history → `ConversationAnalysisResult` | Humor/debate suspended on distress; `onConversationIntelligenceTurn` | `VERIFIED` |
| **Personalization ↔ Conversation Engine (NEW P47)** | `YuzinViewModel` → `personalizationDirectiveProvider` | `(ownerId, msg, memories, emotion, isVoice)` → bounded directive (`<= 400` chars) | Owner-checked, `try/catch` safe, skipped during distress, zero duplicate store | `VERIFIED` |
| **Agent Orchestration ↔ Personal Assistant** | `AgentExecutionEngine` + `ActionSafetyManager` | `AgentTaskStep` → confirmation/execution result | Low risk allowed; HIGH risk requires matching-owner explicit confirmation | `VERIFIED` |
| **Specialized Intel ↔ Reasoning** | `SpecializedIntelligenceEngine` | `MultiDomainPlan` using shared `DomainReasoningStrategies` | Shared active Gemini model; explicit disclaimer | `VERIFIED` |
| **Coding Intel ↔ Response Validation (NEW P47)** | `ConversationEngine.buildReasoningAssessment` | `PROGRAMMING_CODE` prompt (`<= 12k` chars) → static warning hints | Never executes code; credential patterns redacted | `VERIFIED` |
| **Math Verifier ↔ Reasoning (NEW P47)** | `ConversationEngine.buildReasoningAssessment` | `MATHEMATICS` prompt → verified eq / mismatch / boundary notes | Safe recursive-descent parser (no `eval`) | `VERIFIED` |
| **Teacher Council ↔ Evaluation Engine** | `TeacherCouncilCoordinator` / backend `TeacherRegistry` | Teacher specs & held-out eval isolation | `automaticSwitchingAllowed = false`; `groq_teacher` separate & unconfigured | `VERIFIED` (offline contract) |
| **Controlled Model Adaptation ↔ Model Registry** | `ModelAdaptationCoordinator` | Adaptation candidates → human-approved gate | Auto-promotion disabled | `VERIFIED` |
| **Voice Pipeline ↔ Unified Conversation** | `VoiceConversationController` + `SpokenResponseFormatter` + `NaturalSpeechPreparer` | Transcript → `ConversationEngine` → clean TTS text | Preserves SpeechRecognizer & TextToSpeechService | `VERIFIED` |
| **Reminders ↔ Personal Assistant** | `DailyPlanningEngine` + `ScheduledReminder` | `RichTaskItem` + `ScheduledReminder` → `DailyPlanSummary` | Room v16 preserved; owner-filtered | `VERIFIED` |
| **Android ↔ Backend Proxy (Groq)** | `YuzinBackendClient` / `GroqBackendProxySlotAdapter` | `baseUrl = ""`, `isAvailable = false` | Returns `POLICY_LOCKED_TO_GEMINI`; live Groq not connected | `NOT_CONFIGURED` |
