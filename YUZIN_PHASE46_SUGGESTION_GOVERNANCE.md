# Yuzin Phase 46 — Proactive Suggestion Governance

## Suggestion Metadata
Every `GovernedProactiveSuggestion` carries `sourceContext`, `reasonForSuggestion`, `relevanceScore`, `freshnessLabel`, `priority`, `requiredPermission`, `actionRisk`, `requiresConfirmation`, `dismissed`, `snoozedUntilMillis`, `suppressedReason`, and `expiresAtMillis`.

## User Controls & Guardrails
- Global enable/disable switch (`ProactiveGovernancePrefs.enabled`).
- Quiet hours window with midnight wrap-around support (e.g., `22:00`–`07:00`).
- Daily suggestion frequency cap (`maxSuggestionsPerDay`).
- Per-category allowlist.
- Dismissal tracking prevents repeating dismissed suggestions.
- Snooze timer suppresses until target timestamp (clamped `[1m, 7d]`).
- Deduplication by ID and automatic expiry drop.
- Consequential actions remain confirmation-gated (`requiresConfirmation = true`).
