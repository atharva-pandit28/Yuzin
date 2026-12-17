# YUZIN PHASE 36 — UNIFIED PROVIDER INTERFACE REPORT

**Date:** 2026-12-14  
**Files:**
- `backend/app/providers/base.py`
- `app/src/main/java/com/example/domain/orchestration/UnifiedModelContracts.kt`

---

## 1. Canonical Contracts

### 1.1 Runtime State Taxonomy (7 States)
Aligned identically between Python `ProviderRuntimeState` and Kotlin `ProviderRuntimeState`:
1. `NOT_CONFIGURED`
2. `CONFIGURED`
3. `AVAILABLE`
4. `TEMPORARILY_UNAVAILABLE`
5. `RATE_LIMITED`
6. `AUTHENTICATION_FAILED`
7. `UNSUPPORTED` *(added in Phase 36)*

### 1.2 Request Contract (`NormalizedProviderRequest` / `UnifiedModelRequest`)
Includes backwards-compatible existing chat fields plus unified Phase 36 fields:
- Identity & routing: `request_id` / `requestId`, `owner_uid` / `ownerUid`, `task_type` / `taskType`, `model_id` / `targetModelId`
- Continuity & grounding: `system_instructions` / `systemInstruction`, `history` / `historyTurns`, `earlierConversationSummary`, `memory_context` / `memoryContextLines`, `knowledge_context` / `knowledgePassages`, `knowledgeCitations`
- Structured & tool constraints: `structured_output_schema` / `structuredOutputSchemaJson`, `tool_planning_required` / `requiresToolPlanning`
- Execution controls: `stream_preferred` / `streamPreferred`, `deadline_epoch_ms` / `deadlineMillis`, `max_output_tokens` / `maxOutputTokens`, `redactedSensitiveFieldCount`

### 1.3 Response & Streaming Contracts
- **Non-streaming (`NormalizedProviderResponse` / `UnifiedModelResponse`):** `content`/`text`, `provider_id`/`providerId`, `model_id`/`modelId`, `usage`, `estimated_cost_usd`/`estimatedCostUsd`, `latency_ms`/`latencyMs`, `structured_output`/`structuredOutputJson`, `completion_status`/`completionStatus` (`COMPLETED`, `FAILED`, `CANCELLED`, `UNAVAILABLE`), `error_category`/`errorCategory`.
- **Streaming (`NormalizedStreamChunk` / `UnifiedStreamEvent`):** Partial chunks (`Partial`) and terminal completion (`Completed` / `is_final=True` with usage and `finish_reason`).

---

## 2. Verification Classification

- **Implemented and locally verified:** Enum parity (7 states), contract instantiation, default `stream()` wrapping `generate()`, and error normalization in both `unittest` and Robolectric.
