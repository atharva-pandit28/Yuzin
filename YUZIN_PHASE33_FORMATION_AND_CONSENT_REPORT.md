# YUZIN PHASE 33 — MEMORY FORMATION & CONSENT REPORT

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Consent-First Memory Formation Pipeline

Phase 33 eliminates silent, unconsented background memory accumulation. Every user utterance or model `[MEMORY: ...]` hint flows through deterministic consent and safety gates in `MemoryIntelligenceEngine` (Android) and `MemoryEngine` (backend):

```
User Turn / Hint
   │
   ├─► 1. Master Toggle Gate (profile.memoryEnabled == false?)
   │        └─ YES ──► PolicyFormationOutcome.Disabled (0 writes, 0 candidates)
   │
   ├─► 2. Privacy & Sensitivity Screen (MemoryPrivacyFilter / privacy.py)
   │        └─ Sensitive (Secret / Financial / Medical / Political)
   │               ──► PolicyFormationOutcome.RejectedSensitive + UI rejection notice
   │
   ├─► 3. Explicit Command vs. Inferred Hint Classification
   │        ├─ Explicit ("Remember that...", "Note that...", "Always...")
   │        │     ├─ No conflict ──► Direct ACTIVE Confirmed Save (Room + Sidecar / Store)
   │        │     └─ Topic match:
   │        │           ├─ Explicit correction ("actually", "moved to", "instead")
   │        │           │     ──► PolicyFormationOutcome.SupersedeUpdate (preserves history)
   │        │           └─ Ambiguous contradiction
   │        │                 ──► PolicyFormationOutcome.ConflictDetected (stays OPEN)
   │        │
   │        └─ Inferred Observation / [MEMORY: ...] Hint
   │              ├─ autoSuggestEnabled == false ──► Ignored (0 candidates)
   │              └─ autoSuggestEnabled == true  ──► Stage PENDING_APPROVAL Candidate
   │                                                 (NEVER auto-promoted to active Room)
```

---

## 2. Safeguards Implemented

1. **Master Pause Guarantee (`memoryEnabled = false`)**:
   - Blocks new memory extraction, blocks candidate staging, skips system prompt injection (`Memory recall is paused by user.`), and reports `MemoryEngineState.DISABLED`.
   - Verified in `YuzinPhase33MemoryEngineTest` Test 02 and `test_memory_intelligence.py`.
2. **Explicit Opt-In Candidate Review Queue**:
   - Inferred insights (`stageInferredHint` / model `[MEMORY: ...]` emissions in `YuzinViewModel`) are stored only in `pendingCandidates` (`PENDING_APPROVAL`) and never written into active Room `memories` until the user clicks **Approve** (with optional inline content editing) or **Reject**.
   - Verified in `YuzinPhase33MemoryEngineTest` Test 01 and Test 09.
3. **Auto-Suggest & Procedural Toggles**:
   - Users can independently disable `autoSuggestEnabled` (stops staging inferred suggestions while keeping manual/explicit saves) or `allowProceduralMemories` inside `MemoriesScreen` Settings or `/v1/memory/settings`.
4. **Transient Noise Suppression**:
   - Casual greetings ("hi", "hello", "good morning", "ok", "thanks") and ephemeral chit-chat never pollute long-term memory or candidate queues (`validation.py` + `MemoryFormationEngine.kt`).

---

## 3. Audit Trail & Provenance

Every approved, manually added, or superseded memory tracks:
- `sourceConversationId` / `sourceContext`
- `createdAtMs`, `updatedAtMs`, `expiresAtMs`
- `sensitivity` classification
- `retentionPolicy`
- `versionHistory` entries recording approval/edit/supersession events without leaking raw credentials.
