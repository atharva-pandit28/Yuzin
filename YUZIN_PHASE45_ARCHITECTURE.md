# Yuzin Phase 45 — Architecture

## Design Principles
1. **Reuse, Do Not Duplicate:** Builds directly on Phase 43 (`RetrievedContentSanitizer`, `UnifiedKnowledgeCoordinator`) and Phase 44 (`SpecializedCapabilityRegistry`, `DomainReasoningStrategies.evaluateArithmetic`).
2. **One Unified Companion:** Keeps Gemini Firebase AI Logic as the active production chat route; Phase 45 diagnostics live compactly in `AdvancedStudioScreen`.
3. **Cross-Platform Parity:** Mirrors models, rules, workflow routing, verification, quality checks, and evaluation splits between Kotlin and pure-stdlib Python.
4. **Honest Boundaries:** Never claims compiler AST parsing, code execution, formal symbolic proofs, or external security certification.

## Android Components
- `app/src/main/java/com/example/domain/reasoning/ReasoningCodingModels.kt`
- `app/src/main/java/com/example/domain/reasoning/StaticCodeAndDebugAnalyzer.kt`
- `app/src/main/java/com/example/domain/reasoning/AdvancedMathVerifier.kt`
- `app/src/main/java/com/example/domain/reasoning/AdvancedReasoningEngine.kt`
- `app/src/main/java/com/example/domain/specialized/SpecializedCapabilityRegistry.kt` (`buildExtendedSnapshot`)
- `app/src/main/java/com/example/ui/viewmodel/YuzinViewModel.kt` (thin delegators & `StateFlow`s)
- `app/src/main/java/com/example/ui/screens/studio/ReasoningCodingPhase45Card.kt`
- `app/src/main/java/com/example/ui/screens/settings/AdvancedStudioScreen.kt`

## Python Backend Components
- `backend/app/reasoning_coding/__init__.py`
- `backend/app/reasoning_coding/models.py`
- `backend/app/reasoning_coding/code_analyzer.py`
- `backend/app/reasoning_coding/math_verifier.py`
- `backend/app/reasoning_coding/quality.py`
- `backend/app/reasoning_coding/engine.py`
- `backend/tests/test_reasoning_coding.py`
