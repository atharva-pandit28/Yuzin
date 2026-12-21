# Yuzin Phase 46 — Security & Privacy

## Enforced Controls
- **Account / Owner Isolation:** Backend raises `ValueError` on blank `owner_id`; Android scopes all memories, tasks, goals, preferences, suggestions, and feedback by `ownerId`. Diagnostics emit truncated SHA-256 `ownerIdHash` (8 hex chars).
- **Sensitive Data Blocking:** Medical diagnoses, medications, political affiliation, religion, sexual orientation, passwords, API keys, tokens, credit cards, SSNs, and Aadhaar patterns are blocked via Phase 33 `MemoryPrivacyFilter` (Android) and regex/sanitizer gates (Python).
- **Prompt Injection Protection:** Preference values, goal titles, milestones, and notes pass through Phase 43 `RetrievedContentSanitizer` / `sanitize_retrieved_content`.
- **No Private Training / No Weight Edits:** `privateConversationTrainingEnabled = false`, `modelWeightsModified = false`.
- **No External Tracking / Background Polling:** `backgroundAiJobsEnabled = false`, `externalCalendarConnected = false`, `externalEmailConnected = false`, `locationAccessUsed = false`.
- **Confirmation Gating:** Consequential proactive actions keep `requiresConfirmation = true`.
