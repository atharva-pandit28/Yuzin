# YUZIN PHASE 35 — TEST REPORT

## 1. Android Unit, Robolectric & Compose Suites

All **51 Android unit/Robolectric/Compose test suites** executed cleanly on the final Phase 35 codebase in `app/build/test-results/testDebugUnitTest/` (aggregated after final edit):

- **Total Suites:** `51`
- **Total Tests:** `838`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`

### Highlighted Phase Suites Verified in This Run
- `com.example.YuzinPhase35AgentOrchestrationTest`: **9/9 passed** (classifier 8-intent + injection tests, schema & permission availability checks, >5 step / unknown dep / cycle rejection, single-use confirmation / expiry / cross-owner / self-approval defenses, pause/resume/partial-failure/retry-without-duplication/owner-purge lifecycle, timeout/cancel/idempotency/audit-redaction, offline dev+heldout evals, Compose UI cards + 48dp accessibility targets).
- `com.example.YuzinPhase34ConversationIntelTest`: **9/9 passed**
- `com.example.YuzinPhase33MemoryEngineTest`: **9/9 passed**
- `com.example.YuzinPhase32KnowledgeEngineTest`: **7/7 passed**
- `com.example.YuzinPhase31EvaluationDashboardTest`: **5/5 passed**
- `com.example.YuzinPhase29BackendIntegrationTest`: **4/4 passed**
- `com.example.YuzinPhase28_8AdvancedStudioConsolidationTest`: **8/8 passed**

## 2. Backend Suites (`python3 -m unittest`)

- **Executed pure-stdlib modules (`18/25`):** `test_agent_api_and_safety`, `test_agent_orchestration`, `test_auth_and_security`, `test_contracts_and_validation`, `test_conversation_intel`, `test_conversation_intel_api`, `test_eval_datasets_and_scoring`, `test_http_end_to_end`, `test_knowledge_ingestion`, `test_knowledge_retrieval`, `test_knowledge_security_lifecycle`, `test_memory_intelligence`, `test_memory_security_and_api`, `test_multiprocess_and_restart`, `test_persistent_storage`, `test_prompt_builder_and_context`, `test_providers_and_usage`, `test_rate_limit_and_concurrency`.
- **Result:** **74/74 tests PASSED in 38.874s (`OK`)** on the final build.
- **Container-Gated Backend Modules (`7/25`):** `test_asgi_uvicorn`, `test_eval_history_ownership_and_policy`, `test_eval_reliability_engine`, `test_eval_runner_and_comparison`, `test_firebase_admin_sdk`, `test_groq_orchestration_and_streaming`, `test_groq_provider` (require external `fastapi`, `uvicorn`, `httpx`, `firebase_admin` pip packages absent in this offline build container).

## 3. APK Build & Signing Verification

| Artifact | Size (bytes) | SHA-256 |
| :--- | :--- | :--- |
| `app/build/outputs/apk/debug/app-debug.apk` | `33,024,378` | `618c730814b23672adbaa2bd4edde8e5d8f2828ef52b4d9b3175b644a887344d` |
| `app/build/outputs/apk/debug/yuzin-debug.apk` | `33,024,378` | `618c730814b23672adbaa2bd4edde8e5d8f2828ef52b4d9b3175b644a887344d` |
| `./yuzin-debug.apk` | `33,024,378` | `618c730814b23672adbaa2bd4edde8e5d8f2828ef52b4d9b3175b644a887344d` |

- `aapt2 dump badging`: `package: name='com.aistudio.yuzin.kmzrt' versionCode='1' versionName='1.0' compileSdkVersion='36' minSdkVersion:'24' targetSdkVersion:'36'`
- `apksigner verify`: Verified Android Debug certificate (`SHA-256: 939a96abb9b5f24612e68e1a65043fc9af87ec3c3cb85e108618a7028ca30949`).
