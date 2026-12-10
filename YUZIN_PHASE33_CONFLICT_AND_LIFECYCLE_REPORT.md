# YUZIN PHASE 33 — CONFLICT RESOLUTION & LIFECYCLE REPORT

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Non-Destructive Conflict & Contradiction Handling

Previous memory helpers overwrote conflicting entries silently. Phase 33 replaces destructive overwrites with structured topic tracking, contradiction detection, and non-destructive supersession (`dedup_conflict.py` & `MemoryIntelligenceEngine.kt`):

### 1.1 Topic Key Derivation (`deriveTopicKey`)
Memories are normalized onto canonical topic keys such as:
- `location` (`lives in`, `live in`, `lived in`, `resides in`, `moved to`, `based in`)
- `role_work` (`work as`, `works as`, `job`, `role`, `profession`, `engineer`, `developer`)
- `preferred_language` (`speak`, `language`, `hinglish`, `hindi`, `english`)
- `preference:<subject>` (`favorite ...`, `prefer ...`)
- `project:<slug>` / `category:<norm>`

### 1.2 Contradiction Resolution Paths
| Case | Trigger | Behavior | State After |
| :--- | :--- | :--- | :--- |
| **Exact / Near-Duplicate** | Same topic + matching semantic tokens | Deduplicated (`DuplicateIgnored`); updates timestamp without duplicating records | 1 `ACTIVE` record |
| **Ambiguous Contradiction** | Same topic key with conflicting value (e.g., `"I live in Mumbai"` followed by `"I live in Hyderabad"`) without explicit override phrasing | Leaves original record intact; creates an **`OPEN` `MemoryConflict`** record visible in `MemoriesScreen` & `/v1/memory/conflicts` | Original stays `ACTIVE`; `engineState = PENDING_APPROVAL` |
| **Explicit Correction** | Contradictory value paired with correction markers (`"actually"`, `"moved to"`, `"changed to"`, `"no longer"`, `"switched to"`, `"update"`) | Marks prior record **`SUPERSEDED`**, appends `MemoryVersionEntry` to `versionHistory`, links `supersededBy`, deletes/replaces active Room projection cleanly, and promotes new value | Old = `SUPERSEDED` (excluded from retrieval); New = `ACTIVE` |

---

## 2. User Conflict Actions (`resolveConflict`)

Users resolve open conflicts explicitly from `MemoriesScreen` or `POST /v1/memory/conflicts/{id}/resolve`:
1. **`KEEP_EXISTING`**: Closes conflict as `RESOLVED_KEPT_EXISTING`, preserves original memory untouched.
2. **`REPLACE_WITH_NEW`**: Marks original memory `SUPERSEDED` (preserving version history), inserts/activates the new value.
3. **`KEEP_BOTH`**: Closes conflict as `RESOLVED_KEPT_BOTH`, promotes proposed memory alongside existing item (useful when both facts hold true across contexts).

---

## 3. Expiration Sweep & Lifecycle Controls

- **`sweepExpirations`**: Evaluates `expiresAtMs <= nowMs` for non-pinned records; transitions expired records to `MemoryLifecycleState.EXPIRED` so `ContextualMemoryRetriever` and `backend/app/memory/retrieval.py` immediately exclude them.
- **Pin / Unpin (`setPinned`)**: Pinning sets `pinned = true` and `retentionPolicy = PINNED_INDEFINITE` (`expiresAtMs = null`); unpinning restores policy-appropriate TTL.
- **Verified Coverage**:
  - `YuzinPhase33MemoryEngineTest` Test 05 (ambiguous conflict -> `KEEP_EXISTING` -> explicit `actually I moved to Bengaluru` -> `SUPERSEDED` + `versionHistory` + exclusion from retrieval).
  - `YuzinPhase33MemoryEngineTest` Test 06 (`TRANSIENT_7D` expiration sweep excluding `exp_1` while keeping `act_1`).
  - `test_memory_intelligence.py` (backend dedup, conflict resolution, supersession, and TTL expiry).
