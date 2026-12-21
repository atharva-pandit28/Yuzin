# Yuzin Phase 45 — Test Results

## Android Robolectric Suite (`@Config(sdk = [36])`)
**Command:** `./gradlew :app:testDebugUnitTest --tests ... --no-daemon`  
**Total:** `105` tests, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESSFUL`).

| Suite | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `YuzinPhase32KnowledgeEngineTest` | 7 | 0 | 0 | 0 |
| `YuzinPhase33MemoryEngineTest` | 9 | 0 | 0 | 0 |
| `YuzinPhase34ConversationIntelTest` | 9 | 0 | 0 | 0 |
| `YuzinPhase35AgentOrchestrationTest` | 9 | 0 | 0 | 0 |
| `YuzinPhase36ModelOrchestrationTest` | 7 | 0 | 0 | 0 |
| `YuzinPhase37ResearchIntelligenceTest` | 10 | 0 | 0 | 0 |
| `YuzinPhase41VoiceIntelligenceTest` | 12 | 0 | 0 | 0 |
| `YuzinPhase42PersonalAssistantTest` | 13 | 0 | 0 | 0 |
| `YuzinPhase43KnowledgeIntelTest` | 10 | 0 | 0 | 0 |
| `YuzinPhase44SpecializedIntelTest` | 9 | 0 | 0 | 0 |
| `YuzinPhase45ReasoningCodingTest` | 10 | 0 | 0 | 0 |

## Python Backend Suite (`PYTHONPATH=backend`)
- `backend.tests.test_reasoning_coding`: **8/8 passed** (`0.096s`).
- Full discovery: **35 total, 28 passed, 0 code failures, 7 blocked by missing optional wheels**:
  - `test_asgi_uvicorn`
  - `test_eval_history_ownership_and_policy`
  - `test_eval_reliability_engine`
  - `test_eval_runner_and_comparison`
  - `test_firebase_admin_sdk`
  - `test_groq_orchestration_and_streaming`
  - `test_groq_provider`

## Note on Fixed First-Run Issues
1. `StaticCodeAndDebugAnalyzer.kt` / `code_analyzer.py`: removed trailing `\b` after `\(` in `sec_unsafe_input_handling`.
2. `engine.py`: added `check_bounds()` right after `extra_steps_hook()` returned.
3. `YuzinPhase45ReasoningCodingTest.kt`: replaced `YuzinDatabase` / `BINARY`-retention reflection with in-memory `AppDatabase` version check (`16`) and `Long` IDs on `MemoryItem`.
