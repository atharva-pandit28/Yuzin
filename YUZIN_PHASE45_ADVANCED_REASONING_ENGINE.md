# Yuzin Phase 45 — Advanced Reasoning Engine

## Workflows (10 Total)
`ReasoningWorkflowKind` covers:
1. `COMPLEX_QUESTION`
2. `TECHNICAL_TROUBLESHOOTING`
3. `PROGRAMMING_PROBLEM`
4. `CODE_REVIEW`
5. `ARCHITECTURE_DESIGN`
6. `MATH_PROBLEM`
7. `RESEARCH_TECHNICAL`
8. `MULTI_DOMAIN_PLANNING`
9. `TEST_AND_FAILURE_ANALYSIS`
10. `SECURITY_CODE_REVIEW`

## Key Mechanics
- Deterministic `selectWorkflow(query)` / `select_workflow(query)` routing.
- Explicit extraction of assumptions, constraints, alternatives, contradictions, and uncertainty notes.
- Owner-scoped grounding with SHA-256 `ownerIdHash` (first 8 hex chars) and strict `MemoryItem.ownerId == safeOwner` filtering.
- `hiddenChainOfThoughtExposed` is strictly `false`; only concise structured step summaries are emitted.
