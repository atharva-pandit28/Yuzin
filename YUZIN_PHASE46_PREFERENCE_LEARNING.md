# Yuzin Phase 46 — Controlled Preference Learning

## 6-State Provenance Hierarchy
1. `TEMPORARY_INSTRUCTION` (rank 6 — current turn only, **never persisted**)
2. `USER_CORRECTED` (rank 5 — confidence `1.0`, confirmed)
3. `EXPLICITLY_STATED` (rank 4 — confidence `0.95`, confirmed)
4. `REPEATED_BEHAVIOR` (rank 3 — confidence capped at `0.79`, **`confirmedByUser = false`**)
5. `UNCERTAIN_INFERENCE` (rank 2 — confidence `0.35`, unconfirmed)
6. `OUTDATED` (rank 1 — confidence capped at `0.2`, expired via TTL)

## Lifecycle & Conflict Resolution
- Confirmed preferences default to 365-day TTL; inferred preferences default to 30-day TTL and transition to `OUTDATED` when expired.
- Lower-rank inferences cannot silently overwrite higher-rank confirmed/corrected preferences (`requiresUserConfirmation = true`).
- Prompt-injection strings inside preference values are sanitized via `RetrievedContentSanitizer`.
