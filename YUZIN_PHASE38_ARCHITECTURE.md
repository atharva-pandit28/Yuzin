# YUZIN PHASE 38 — ARCHITECTURE SPECIFICATION

## 1. Executive Summary
Phase 38 establishes Yuzin's **Teacher Council & Continuous Learning Intelligence** architecture across both the Python backend (`backend/app/teacher_council/`) and Android Jetpack Compose Studio (`com.example.domain.teachercouncil`, `com.example.ui.screens.studio`).

The architecture enforces strict operational boundaries:
- **Active Production Chat Preserved:** Android user conversation remains locked to **Gemini via Firebase AI Logic** (`allowAutomaticSwitching = false`).
- **Teachers Are Non-Production Learning Resources:** External AI providers (`openai_teacher`, `claude_teacher`, plus council participant `groq_teacher`) operate solely server-side inside the Teacher Council.
- **No Fake Availability:** Without server-side API keys (`OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GROQ_API_KEY`), adapters report `NOT_CONFIGURED`. Consumer ChatGPT/Claude subscriptions do not grant API access.
- **Zero Automatic Promotion:** Curated training data, dry-run experiments, and model registry artifacts require explicit human review and explicit human promotion approval (`human_approved = true` naming artifact, version, verified eval report ID, and target).

## 2. System Topology

```
Android Client (Kotlin / Jetpack Compose)
├── Production Chat -> Gemini via Firebase AI Logic (locked)
├── TeacherCouncilCoordinator (state + privacy/review/gate preview, 0 keys)
├── StudioTeacherCouncilScreen -> AdvancedStudioScreen & YuzinNavigationShell
└── Sends authenticated requests via Firebase Auth + App Check
        │
        ▼ (HTTPS / JSON, UID-checked, redacted)
Python Backend (backend/app/teacher_council/)
├── TeacherCouncilEngine (TeacherCouncilHook, owner-isolated state)
│   ├── TeacherRegistry & TeacherCapabilityRegistry (Phase 36 ProviderRegistry bridge)
│   ├── TeacherRequestCoordinator & TeacherCostController
│   ├── TeacherResponseCollector (partial-failure & cancellation support)
│   ├── TeacherComparisonEngine (10-dimension rubric + Phase 37 claim verification)
│   ├── IndependentQualityController (blocks self-approval, PII, restricted licenses)
│   ├── DatasetCurationEngine (13 categories, SHA-256 dedupe, held-out leak guard)
│   ├── LearningExperimentManager & ModelGovernanceRegistry (dry-run + human gate)
│   ├── DailyLearningScheduler (independent enable/pause, budget/request/retry caps)
│   └── TeacherCouncilEvaluationEngine (dev-v1 & heldout-v1 benchmarks)
└── External Teacher HTTPS Adapters (server-side keys only)
    ├── OpenAITeacherAdapter -> /v1/chat/completions
    └── ClaudeTeacherAdapter -> /v1/messages
```

## 3. Architectural Isolation Guarantees
1. **Conversation History** -> stored independently; private conversations are excluded from learning unless explicitly opted in.
2. **Knowledge Engine (Phase 32)** -> RAG documents/chunks are strictly blocked from entering candidate training datasets (`kb_doc_isolated = True`).
3. **Memory Intelligence (Phase 33)** -> user memories are never raw-exported into teacher prompts or training files.
4. **Teacher Council Dataset Curation** -> only sanitized, quality-checked, deduplicated, human-reviewed examples become `APPROVED` training items.
5. **Model Orchestration (Phase 36)** -> teacher council integration never alters production routing (`allowAutomaticSwitching = false`, unconfigured `"openai"` remains in `planned_providers`).
