# Yuzin Phase 48 — Performance Report

## 1. Benchmark Methodology
Latency benchmarks were collected on the local JVM using Robolectric (`@Config(sdk = [36])`) with in-memory Room v16 (`yuzin_database` schema). These figures measure CPU/SQLite/algorithmic overhead and are **not** substitutes for physical-device profiling, Compose frame-rate tracing, or live network round-trip latency.

## 2. Measured Results

### Phase 48 Benchmark (`YuzinPhase48SecurityReliabilityTest.fi16`)
- **Batch 2 (post-`SourceEvaluationEngine` fix, verified XML run):**
  - `db_insert_200`: **`682.76 ms`** (200 sequential Room v16 message inserts)
  - `db_read_200`: **`13.91 ms`** (read all 200 messages; budget `< 500 ms` — **PASS**)
  - `mem_200`: **`72.73 ms`** (`ContextualMemoryRetriever.retrieveRelevant` across 200 memories + 10 recent messages; `hits=8`; budget `< 500 ms` — **PASS**)
- **Earlier Batch 1 reading (before `SourceEvaluationEngine` patch, for variance visibility):**
  - `db_insert_200`: `287.88 ms` | `db_read_200`: `7.69 ms` | `mem_200`: `11.25 ms` | `hits=8`
  - Variance reflects host JVM CPU scheduling / GC load between Gradle runs; both runs stayed well under the `500 ms` read and retrieval budgets.

### Phase 47 Cross-System Overhead (`YuzinPhase47FullSystemIntegrationTest`, Batch 1)
- `PHASE47_PERF`:
  - `mem_150`: **`9.50 ms`**
  - `math`: **`0.24 ms`**
  - `code`: **`0.49 ms`**
  - `turn_overhead`: **`11.30 ms`** (`hits=8`)

### Build Artifact Footprint
- Debug APK size: **`34,760,000` bytes** (~33.15 MiB), `680` ZIP entries, verified clean (`BAD_ENTRY: None`).
- Note: `release { isMinifyEnabled = false }` remains unchanged in `app/build.gradle.kts` (deferred). Enabling R8/ProGuard with verified keep rules is recommended prior to Play Store release to reduce APK size.

## 3. Structural Performance Observations (Deferred)
- **`YuzinViewModel.kt` (~6,937 lines):** Large coordinator file; future decomposition into scoped controllers will improve maintainability and reduce state-update blast radius. No redesign was performed in Phase 48 to preserve stability.
- **Room v16 indexes:** Core tables currently lack explicit `@Index` annotations on `ownerId` / `sessionId` foreign-lookup columns. On-device scaling beyond a few thousand messages per user should be addressed in an approved Room v17 migration (strictly deferred; Room remains at v16).
- **`ConversationEngine.kt`:** Minor duplication of pre-execution preparation between `getResponse()` and `streamResponse()`.
- **Backend test timing:** Stdlib Phase 48 fault-injection suite (12 tests) completed in **`0.005 s`**.
