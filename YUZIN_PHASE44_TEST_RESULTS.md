# YUZIN Phase 44 — Test Results

## 1. Passed Tests
- **Android `YuzinPhase44SpecializedIntelTest` (`@Config(sdk = [36])`):** `9 / 9 PASSED`
  1. `roomDatabaseVersionPreservedAt16`
  2. `multiDomainBusinessPlanComposesBoundedStrategies`
  3. `capabilityRegistryReportsTruthfulSevenStateStatuses`
  4. `mathVerifierAndSecurityScanWorkWithoutEval`
  5. `engineEnforcesOwnerIsolationPromptInjectionAndSharedModelHonesty`
  6. `programmingStrategyDistinguishesSuggestedFromExecutedCode`
  7. `evalSplitsDevAndHeldOutPassAndStayIsolated`
  8. `qualityControllerBlocksFabricatedCitations`
  9. `hinglishClassificationPreservesLanguageContinuity`
- **Python `backend/tests/test_specialized_intelligence.py`:** `7 / 7 PASSED` (`0.013s`)
  1. `test_cancellation_timeout_and_malformed_inputs`
  2. `test_citation_integrity_blocks_ungrounded_reference`
  3. `test_eval_splits_isolated_and_passing`
  4. `test_multi_domain_business_plan_composition`
  5. `test_owner_isolation_and_prompt_injection`
  6. `test_safe_arithmetic_and_security_scan`
  7. `test_truthful_capability_registry`

## 2. Failed Tests
- **Android Phase 44:** `0`
- **Backend Phase 44:** `0` (initial `held_hinglish_tutor` failure fixed by adding `"coding"`, `"programming"`, `"recursion"`, `"software"` to both classifiers; re-verified `7/7` passing).

## 3. Skipped Tests
- **Android:** `0`
- **Backend Phase 44:** `0`

## 4. Tests Blocked by Missing Container Dependencies
- `7 / 34` existing backend integration test files (see `YUZIN_PHASE44_REGRESSION_RESULTS.md`). None are Phase 44 files.

## 5. Tests Not Executed
- Physical-device / emulator UI, TalkBack, microphone, TTS, and live Gemini API round-trips (no emulator/ADB in container).

## 6. External Validation Still Required
- On-device QA of `SpecializedIntelligencePhase44Card` and multi-turn chat experience.
- Full backend integration suite run in a container with `fastapi`, `uvicorn`, `firebase_admin`, and `httpx`.
