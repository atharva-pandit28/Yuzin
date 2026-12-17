# YUZIN PHASE 36 — CONSOLIDATED TEST REPORT

**Date:** 2026-12-14  
**Environment:** Offline Linux build container (no Android emulator/ADB, no live Firebase staging, no internet/PyPI wheels for `fastapi`, `httpx`, `uvicorn`, `firebase_admin`).

---

## 1. Android Unit / Robolectric / Compose Test Verification

Executed sequentially after recovery and all final source edits using conservative flags (`--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`), preserving and summing JUnit XML results from all 52 suites under `app/src/test/java/com/example/`:

- **Total Suites Executed & Passed:** **52 / 52**
- **Total Tests Passed:** **845 / 845**
- **Failures:** **0**
- **Errors:** **0**
- **Skipped:** **0**

### Key Phase 36 & Regression Suite Highlights
| Suite | Tests | Passed | Notes |
|---|---:|---:|---|
| `YuzinPhase36ModelOrchestrationTest` | 7 | 7 | Runtime states, capability registry, routing lock, context continuity + redaction fix, dev/heldout eval (10/10 each), Room v16 + zero secret scan, Compose Studio UI + navigation |
| `YuzinPhase35AgentOrchestrationTest` | 9 | 9 | Phase 35 regression |
| `YuzinPhase34ConversationIntelTest` | 9 | 9 | Phase 34 regression |
| `YuzinPhase33MemoryEngineTest` | 9 | 9 | Phase 33 regression |
| `YuzinPhase32KnowledgeEngineTest` | 7 | 7 | Phase 32 regression |
| `YuzinPhase31EvaluationDashboardTest` | 5 | 5 | Phase 31 regression |
| `YuzinPhase29BackendIntegrationTest` | 4 | 4 | Backend contract regression |
| `YuzinPhase28_8AdvancedStudioConsolidationTest` | 8 | 8 | Preserved 5-tab `StudioSection` contract |
| `YuzinFirebaseAiDiagnosticsTest` | 11 | 11 | Firebase AI Logic diagnostics preserved |
| Remaining 43 Android suites (`ExampleUnitTest` .. `YuzinWakeAndVoiceTest`) | 776 | 776 | All 0 fail, 0 err, 0 skip |

---

## 2. Python Backend Test Verification (`backend/tests/`)

Dependency inspection in container:
- `fastapi`: MISSING (`ModuleNotFoundError`)
- `httpx`: MISSING (`ModuleNotFoundError`)
- `uvicorn`: MISSING (`ModuleNotFoundError`)
- `firebase_admin`: MISSING (`ModuleNotFoundError`)
- `pytest`: MISSING (`ModuleNotFoundError`)

### 2.1 Runnable Offline Suites (`19 / 19` Suites Passed — `82 / 82` Tests)
Executed cleanly via `PYTHONPATH=backend python3 -m unittest`:
- `test_unified_orchestration_and_routing`: **8 passed** *(new Phase 36 suite)*
- `test_agent_api_and_safety`: **4 passed**
- `test_agent_orchestration`: **5 passed**
- `test_auth_and_security`: **9 passed**
- `test_contracts_and_validation`: **3 passed**
- `test_conversation_intel`: **8 passed**
- `test_conversation_intel_api`: **2 passed**
- `test_eval_datasets_and_scoring`: **3 passed**
- `test_http_end_to_end`: **1 passed**
- `test_knowledge_ingestion`: **5 passed**
- `test_knowledge_retrieval`: **5 passed**
- `test_knowledge_security_lifecycle`: **3 passed**
- `test_memory_intelligence`: **7 passed**
- `test_memory_security_and_api`: **3 passed**
- `test_multiprocess_and_restart`: **2 passed**
- `test_persistent_storage`: **4 passed**
- `test_prompt_builder_and_context`: **5 passed**
- `test_providers_and_usage`: **3 passed**
- `test_rate_limit_and_concurrency`: **2 passed**

### 2.2 Container Wheel-Gated Suites (`7` Modules / `13` Test Cases — Blocked by Environment)
Per instruction, arbitrary PyPI wheels were **not** installed into the offline container:
1. `test_asgi_uvicorn` (1): requires `uvicorn` / `fastapi`
2. `test_eval_history_ownership_and_policy` (3): requires `fastapi`
3. `test_eval_reliability_engine` (2): requires `httpx` (`httpx.MockTransport`)
4. `test_eval_runner_and_comparison` (4): requires `httpx` (`httpx.MockTransport`)
5. `test_firebase_admin_sdk` (1): requires `firebase_admin`
6. `test_groq_orchestration_and_streaming` (1): requires `httpx` / `fastapi`
7. `test_groq_provider` (1): requires `httpx`

---

## 3. Debug APK Build & Signature Verification

Built cleanly via `./gradlew assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false --console=plain -q`:
- `app/build/outputs/apk/debug/app-debug.apk`: **33,614,728 bytes** — SHA-256 `862a32132838cbd7573941933a65ade419c57aed00fe2fa6d6124dd84d21f558`
- `app/build/outputs/apk/debug/yuzin-debug.apk`: **33,614,728 bytes** — SHA-256 `862a32132838cbd7573941933a65ade419c57aed00fe2fa6d6124dd84d21f558`
- `./yuzin-debug.apk`: **33,614,728 bytes** — SHA-256 `862a32132838cbd7573941933a65ade419c57aed00fe2fa6d6124dd84d21f558`
- **Badging (`aapt2`):** `package: name='com.aistudio.yuzin.kmzrt' versionCode='1' versionName='1.0' compileSdkVersion='36' minSdkVersion='24' targetSdkVersion='36'`
- **Signature (`apksigner`):** `Verifies`, `Verified using v2 scheme (APK Signature Scheme v2): true`, `CN=Android Debug, O=Android, C=US` (`SHA-256: 939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`).
