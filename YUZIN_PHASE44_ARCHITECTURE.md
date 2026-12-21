# YUZIN Phase 44 — Architecture

## Architectural Design
Phase 44 adds a modular internal orchestration layer sitting cleanly beside — never replacing — existing Phase 32–43 systems:

- **Single Unified Companion:** No separate specialist personalities or user-facing mode switches in Chat.
- **Locked Active Model Route:** Production chat remains locked to **Gemini via Firebase AI Logic** (`sharedModelDisclaimer` explicitly states no separate specialist model was invoked).
- **Zero Schema Changes:** Room DB stays at `version = 16`; zero duplicate SQLite stores; zero new third-party dependencies.
- **Android / Backend Parity:** Kotlin (`domain/specialized/`) and pure-stdlib Python (`backend/app/specialized/`) implement matching contracts, 7-state registry, classifier, strategies, quality validator, and isolated DEV/HELD-OUT evaluations.

## Integration Map
- Phase 32 / 43 (`UnifiedKnowledgeCoordinator`) -> grounded approved Knowledge Library & Research snippets with `<<<UNTRUSTED_REFERENCE>>>` isolation.
- Phase 33 (`MemoryItem`) -> consent-gated owner-scoped memories only.
- Phase 34 (`ConversationIntelligenceEngine`) -> language/tone continuity (English, Hindi, Hinglish).
- Phase 36 (`ModelOrchestrationCoordinator`) -> preserved; Gemini route locked.
- Phase 37 (`ResearchIntelligenceCoordinator`) -> adapter availability feeds capability registry truthfully.
- Phase 42 (`PersonalAssistantCoordinator`) -> availability status and confirmation-gated task boundaries.
