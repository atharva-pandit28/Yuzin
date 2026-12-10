# YUZIN PHASE 31 — ADVANCED STUDIO EVALUATION UI REPORT

**Date:** 2026-12-08  
**Screen:** `app/src/main/java/com/example/ui/screens/studio/StudioEvaluationScreen.kt`  
**Route:** `YuzinDestination.EVALUATIONS` (`StudioSection.EVALUATION`)

---

## 1. Studio Navigation & Separation Verification

- **Studio-Only Entry:** Accessible exclusively through Settings -> Advanced Studio (`studio_entry_evaluations`) or the horizontal `StudioSectionSwitcherBar` (`studio_nav_evaluation`).
- **ChatScreen Untouched:** `YuzinPhase31EvaluationDashboardTest` confirms ordinary `ChatScreen` exposes zero evaluation buttons, comparison cards, or provider switches.
- **Phone Viewport Compatibility:** Inside `AdvancedStudioScreen`, `AI Connectivity & Diagnostics` stays positioned before `Evaluation & Reliability` so `settings_ai_diagnostics_entry` remains above the fold on `w411dp-h915dp` screens (`YuzinHotfix22DiagnosticsNavigationTest` passes 7/7) while tablet `w900dp-h1200dp` renders all 5 `StudioSection` switcher chips cleanly at `>= 48.dp` height (`YuzinPhase28_8AdvancedStudioConsolidationTest` passes 8/8).

---

## 2. Explicit UI States & Dashboard Sections

1. **Header & Isolation Banner:** `StudioTopAppBar`, `StudioSectionSwitcherBar`, and `StudioBoundaryBanner` stating active production chat remains on Gemini via Firebase AI Logic.
2. **Backend Connection & State Machine (`eval_status_card`):**
   - Renders explicit state pills (`eval_state_badge`): `BLOCKED` (guest mode), `NOT_CONFIGURED` (blank URL), `NOT_AVAILABLE` (offline), `READY`, `RUNNING`, `COMPLETED`, and `FAILED`.
   - Enforces `https://` for non-loopback endpoints (`YuzinBackendConfig`).
3. **Dataset & Execution Card (`eval_controls_card`):**
   - Toggles cleanly between `dev-v1` and `heldout-v1`, displays verified split/provenance/license metadata, defaults opt-in live mode switch OFF (`mock_fixture`), and exposes >= 48dp `Run Benchmark`, `Reliability (14)`, and `Clear Account Run History` controls.
4. **Evaluation Run Results (`eval_results_card`) & Failure/Regression Cards (`eval_failures_card`):**
   - Shows truthful empty state when zero runs exist and renders run switcher chips, 9 category scores, 10 dimension averages, per-case failures, and baseline regression deltas.
5. **Provider Comparison & Reliability Cards (`eval_comparison_card`, `eval_reliability_card`):**
   - Renders backend Gemini comparison explicitly as `NOT_AVAILABLE` alongside candidate `groq` and renders 14 fault-injection scenario rows cleanly.
6. **Governance & Human Approval Card (`eval_policy_card`):**
   - Displays server policy limits (`auto_promotion_enabled = false`, `store_private_conversations = false`) and requires an explicit checked confirmation box + rationale before recording any manual readiness decision.
