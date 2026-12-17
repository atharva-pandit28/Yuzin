# YUZIN PHASE 37: COST CONTROL & PERFORMANCE DESIGN

---

## 1. Zero-Cost & Budget-Preserving Strategy

- **No paid external search APIs:** Phase 37 adds zero paid third-party search subscriptions (Bing/SerpAPI/Tavily/Exa). Live external web grounding reuses existing Firebase AI Logic search grounding when permitted, alongside zero-cost local `KnowledgeLibrarySourceAdapter`, `UserSuppliedSourceAdapter`, and optional injected slots.
- **No external calls for non-research prompts:** Casual chat, greetings, device actions, math, personal memory recall, and static textbook/conceptual questions bypass external retrieval completely in `ResearchMode.AUTO`.
- **Model routing preserved:** Phase 36 `allowAutomaticSwitching = false` and Phase 18 token/budget caps (`AiCostAndCacheEngine`) remain strictly enforced.

---

## 2. Caching, Deduplication & Latency Controls

- **Owner-scoped 5-minute TTL cache:** Repeat identical non-user-supplied research sub-questions within `300_000 ms` reuse cached `RetrievedSourceEvidence` per `(ownerUid, subQuestions)` (`fromCache = true`), saving redundant adapter latency while keeping `ownerUid` isolation strict. Note: time-sensitive queries in `ConversationEngine` still respect Phase 19's anti-stale-reply rule (`allowResponseCache = false`).
- **URL & domain deduplication:** Normalized URLs (`SourceEvaluationEngine.normalizeUrl`) and duplicate snippets are filtered before claim extraction so ranking complexity stays bounded to `<= 12` sources.
- **Follow-up reuse:** Conversational follow-ups over already-verified session sources (`RetrievalStrategy.FOLLOWUP_REUSE_PRIOR_SOURCES`) reuse prior citations unless the user explicitly asks for `"latest"`, `"updated"`, or `"verify again"`.
- **Verified benchmark & runtime observations (post-final edit):**
  - Offline Android Phase 37 evaluation suite (`30` total cases across `dev` + `heldout`) + 10 suite tests executed in **`8.061 s`** under Robolectric (`BUILD SUCCESSFUL`).
  - Full 20-module backend unit suite (`91` tests including Phase 37) completed in **`39.089 s`**.
