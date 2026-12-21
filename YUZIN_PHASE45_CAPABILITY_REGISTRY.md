# Yuzin Phase 45 — Capability Registry

## Phase 44 Contract Preserved
- Android: `SpecializedCapabilityRegistry.buildSnapshot(...)` continues to return exactly **12** entries.
- Backend: `build_capability_registry(...)` continues to return exactly **12** entries.

## Extended Registry (21 Entries Total)
`buildExtendedSnapshot(...)` (Android) and `build_extended_capability_registry(...)` (Python) append **9** Phase 45 entries:
1. `cap_advanced_reasoning` — `AVAILABLE` (when model route available)
2. `cap_code_understanding` — `AVAILABLE`
3. `cap_debugging_assistant` — `AVAILABLE`
4. `cap_static_security_analysis` — `AVAILABLE`
5. `cap_architecture_analysis` — `AVAILABLE` (when model route available)
6. `cap_test_generation` — `AVAILABLE`
7. `cap_math_verification` — `AVAILABLE`
8. `cap_safe_code_execution_sandbox` — `NOT_CONFIGURED` (`available = false`)
9. `cap_solution_validation` — `AVAILABLE`

All entries set `externallyVerified = false`.
