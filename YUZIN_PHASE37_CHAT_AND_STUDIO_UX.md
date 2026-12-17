# YUZIN PHASE 37: CHAT & ADVANCED STUDIO RESEARCH UX

**Components:** `ChatScreen.kt`, `ChatMessageBubble.kt`, `ChatStreamingIndicator.kt`, `ChatMessageList.kt`, `StudioResearchIntelScreen.kt`, `AdvancedStudioScreen.kt`, `YuzinNavigationShell.kt`

---

## 1. Chat Experience Enhancements

### 1.1 Active Progress & Cancellation (`ChatScreen.kt`, `ChatStreamingIndicator.kt`)
- When a research task is in a non-terminal `ResearchLifecycleStage` (`RESEARCHING`, `REVIEWING_SOURCES`, `COMPARING_EVIDENCE`, `PREPARING_FINDINGS`), `ChatScreen` renders a compact `chat_research_progress_pill` banner showing the current stage label, query context, and a **`48.dp`-height Cancel button** (`testTag("chat_research_cancel_button")`) wired to `viewModel.cancelActiveResearch()`.
- `ChatStreamingIndicator` reflects the live `researchStage` alongside response generation.

### 1.2 Verification Badges, Citations & Save CTA (`ChatMessageBubble.kt`)
- Verified grounded messages display the `Web grounded` badge plus source count and clickable links (`SourceEvaluationEngine.isSafeOpenableUrl`).
- When more than 2 sources are attached, an accessible `View all` / `Show fewer` toggle keeps bubbles scannable.
- When search failed or returned no verified URLs (`ResearchStatus.UNAVAILABLE` / `NO_RESULTS`), renders an explicit **`Unverified / Unavailable`** chip instead of implying verification.
- Verified grounded assistant messages expose **`Save to Knowledge Library`** (`minHeight = 48.dp`, `testTag("chat_save_research_knowledge_btn")`) that creates a pending `KnowledgeIngestionProposal` without auto-saving.

---

## 2. Advanced Studio Research Diagnostics (`StudioResearchIntelScreen.kt`)

- Preserves the **5-tab `StudioSection`** top bar verified by `YuzinPhase28_8AdvancedStudioConsolidationTest`.
- Adds an entry card `studio_entry_research_intelligence` in `AdvancedStudioScreen` navigating to `YuzinDestination.RESEARCH_INTEL` (`BackHandler` supported).
- `StudioResearchIntelContent` displays:
  - Retrieval adapter status cards (`Configured` / `Available` / `Live Web` / `Unconfigured` honest labels).
  - Pending Knowledge Library proposals with **`Approve`** and **`Reject`** actions.
  - Recent research task sessions with verification status, citation coverage, and latency.
  - Offline benchmark runners for `research-dev-v1` and `research-heldout-v1` (`Run Dev Eval`, `Run Heldout Eval`) displaying 8 evaluation metrics and confirming `zero fabricated benchmarks`.
