# YUZIN Phase 44 — Regression Results

## Android Regression Suites (Robolectric `@Config(sdk = [36])`)
| Test Suite | Tests | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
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
| **TOTAL** | **95** | **0** | **0** | **0** |

## Python Backend Test Discovery (`backend/tests/test_*.py`)
- **Total Files:** `34`
- **Passed:** `27 / 34` (including `test_specialized_intelligence.py`, `test_knowledge_intel.py`, `test_personal_assistant.py`)
- **Code/Logic Failures:** `0 / 34`
- **Blocked Strictly by Missing Optional Wheels (`fastapi`, `uvicorn`, `firebase_admin`, `httpx`):** `7 / 34`
  - `backend/tests/test_asgi_uvicorn.py`
  - `backend/tests/test_eval_history_ownership_and_policy.py`
  - `backend/tests/test_eval_reliability_engine.py`
  - `backend/tests/test_eval_runner_and_comparison.py`
  - `backend/tests/test_firebase_admin_sdk.py`
  - `backend/tests/test_groq_orchestration_and_streaming.py`
  - `backend/tests/test_groq_provider.py`
