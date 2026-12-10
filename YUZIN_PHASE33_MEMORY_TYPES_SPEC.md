# YUZIN PHASE 33 — MEMORY TYPES SPECIFICATION

**Date:** 2026-12-10  
**Project:** Yuzin (`com.aistudio.yuzin.kmzrt`)  
**Phase:** Phase 33 — Memory Intelligence & Long-Term Context Engine

---

## 1. Taxonomy of Memory Layers (`MemoryLayer`)

Both `backend/app/memory/models.py` (`MemoryLayer`) and `app/src/main/java/com/example/data/model/MemoryItem.kt` (`MemoryLayer`) enforce six strictly typed conversational memory layers:

| Layer | Purpose | Typical Retention Policy | Prompt Handling | Examples |
| :--- | :--- | :--- | :--- | :--- |
| **`SHORT_TERM`** | Session-bound or short-horizon active context | `TRANSIENT_7D` (7 days) | Prioritized only within active horizon | "Testing emulator builds this afternoon" |
| **`EPISODIC`** | Time-stamped events, milestones, and experiences | `STANDARD_180D` (180 days) | Retrieved when temporal or topical relevance matches | "Attended KotlinConf talk last month" |
| **`SEMANTIC`** | Enduring personal facts, roles, location, bio details | `LONG_TERM_365D` or `PINNED_INDEFINITE` | High-trust confirmed user profile context | "I live in Bengaluru", "Works on Android systems" |
| **`PROJECT`** | Ongoing projects, goals, study plans, deadlines | `STANDARD_180D` / `PINNED_INDEFINITE` | Highlighted during technical/goal discussions | "Building Yuzin Phase 33 Memory Engine" |
| **`PROCEDURAL`** | User workflow rules, formatting conventions, response preferences | `LONG_TERM_365D` / `PINNED_INDEFINITE` | Tagged `[PROCEDURAL MEMORY]` inside `<memory_context trusted_instructions="false">` | "Always format Kotlin code blocks with unit test examples" |
| **`INTERACTION`** | Tone, verbosity, communication style preferences | `STANDARD_180D` | Subtle tone/style calibration | "Prefers bullet summaries first" |

---

## 2. Certainty & Lifecycle States

### 2.1 Certainty (`MemoryCertainty`)
- **`Confirmed`**: Explicitly stated/commanded by user (`Remember that...`) or explicitly approved from a pending candidate suggestion.
- **`Inferred`**: Observed conversationally or emitted by model hint `[MEMORY: ...]`; must NEVER be treated as a rigid confirmed fact without user approval.

### 2.2 Lifecycle States (`MemoryLifecycleState`)
1. **`CANDIDATE`**: Newly extracted candidate before routing.
2. **`PENDING_APPROVAL`**: Waiting in the user review queue (`MemoriesScreen` / `/v1/memory/candidates`). Excluded from active prompt recall until approved.
3. **`ACTIVE`**: Approved/confirmed active memory eligible for contextual retrieval (until expiration, edit, supersession, or deletion).
4. **`OUTDATED`**: Marked stale or manually superseded by newer information without losing audit provenance.
5. **`SUPERSEDED`**: Automatically replaced by an explicit correction (`Remember that actually I moved to...`); preserves `versionHistory` and `supersededBy` link while blocking retrieval.
6. **`EXPIRED`**: Past `expiresAtMs` (`sweepExpirations`); automatically excluded from prompt retrieval.
7. **`DELETED`**: Soft/hard deleted by user or account wipe (`isDeleted = true` / removed).

---

## 3. Retention Policies (`MemoryRetentionPolicy`)

| Policy | Duration | Default Assignment |
| :--- | :--- | :--- |
| **`TRANSIENT_7D`** | 7 days | `SHORT_TERM` observations |
| **`STANDARD_180D`** | 180 days | `EPISODIC`, `PROJECT`, `INTERACTION` defaults |
| **`LONG_TERM_365D`** | 365 days | `SEMANTIC`, `PROCEDURAL` defaults |
| **`PINNED_INDEFINITE`** | No automatic expiry | Explicitly pinned memories (`pinMemory` / UI toggle) |

---

## 4. Sensitivity Classes (`MemorySensitivity`)

- **`SAFE_STANDARD`**: Eligible for direct save (if explicit command) or candidate queue (if inferred).
- **`CREDENTIAL_SECRET`**: API keys, JWTs, bearer tokens, passwords, private keys — **hard-rejected**.
- **`FINANCIAL_IDENTITY`**: Credit/debit cards, CVV, SSN, Aadhaar, bank account numbers — **hard-rejected**.
- **`HEALTH_MEDICAL`**: Medical diagnoses, prescriptions, conditions — **rejected from auto-extraction**.
- **`POLITICAL_RELIGIOUS`**: Political party, voting stance, religious/sexual orientation disclosures — **rejected from auto-extraction**.

---

## 5. Honest Engine & Retrieval Status Enums

- **`MemoryEngineState`**: `EMPTY`, `DISABLED`, `CANDIDATES_AVAILABLE`, `PENDING_APPROVAL`, `ACTIVE`, `UNAVAILABLE`, `FAILED`.
- **`MemoryRetrievalStatus`**: `KEYWORD_ONLY` (current active truthful mode — no fabricated embedding vectors), `CONFIGURED`, `DISABLED`, `FAILED`.
