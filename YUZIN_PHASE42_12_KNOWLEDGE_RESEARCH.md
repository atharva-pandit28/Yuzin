# Yuzin Phase 42: Knowledge & Research Integration

## Provenance-Preserving Task Creation
- `PersonalAssistantCoordinator.createTaskFromVerifiedSource(...)` converts verified insights from **Phase 32 Knowledge Library** (`TaskProvenance.KNOWLEDGE`) or **Phase 37 Research Intelligence** (`TaskProvenance.RESEARCH`) into tasks while preserving:
  - `provenance` (`RESEARCH` or `KNOWLEDGE`)
  - `sourceTitle` (capped 160 chars)
  - `sourceUrl` (capped 500 chars)
  - `description` (summary capped 1,000 chars)
- The UI displays provenance badges (`Source: <title> (Research)` / `(Knowledge Library)`) directly inside `RichTaskRowCard`.
- Unverified research claims are never auto-saved as user commitments; creation always requires explicit user action.
