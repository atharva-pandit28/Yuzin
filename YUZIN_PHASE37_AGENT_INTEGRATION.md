# YUZIN PHASE 37: AGENT ORCHESTRATION INTEGRATION

**Components:** `AgentToolRegistry.kt`, `AgentExecutionEngine.kt` (Android); `backend/app/agent/registry.py`, `backend/app/agent/executor.py`, `backend/app/agent/engine.py` (Backend)

---

## 1. Registered Bounded Tool: `research.investigate`

Phase 37 integrates research as a first-class, bounded, read-only Phase 35 agent capability without modifying Phase 36 model orchestration (`allowAutomaticSwitching = false`) or bypassing existing risk gates:

- **Tool ID:** `research.investigate`
- **Risk Tier:** `LOW` (read-only retrieval & synthesis; external Knowledge Library writes remain gated behind explicit user approval).
- **Android (`AgentToolRegistry.kt`):** Registered alongside the existing 16 tools (total 17 tools, preserving `YuzinPhase35AgentOrchestrationTest` assertions).
- **Android Execution (`AgentExecutionEngine.kt`):**
  - Accepts optional `researchCoordinator: ResearchIntelligenceCoordinator?`.
  - When `research.investigate` executes via `submitAndExecute(...)`, delegates directly to `researchCoordinator.investigate(ownerUid = ownerId, query = query, mode = ResearchMode.ALWAYS)` when configured.
  - Falls back cleanly with an honest diagnostic error if `researchCoordinator` is absent or cancelled mid-plan, updating the Phase 35 `AgentExecutionState` step trace transparently (`DONE` / `PARTIAL` / `FAILED`).
- **Backend Execution (`backend/app/agent/`):**
  - `AgentEngine` wires `ResearchIntelligenceEngine` into `research.investigate` in `AgentToolRegistry` and `AgentExecutor`, obeying owner isolation (`owner_uid`), `MAX_PLAN_STEPS = 5`, cancellation checks, and structured step summaries with `overall_evidence_status` and `citation_coverage_ratio`.
