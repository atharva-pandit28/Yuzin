# YUZIN PHASE 35 — ARCHITECTURE

## 1. System Position & Subsystem Boundaries

Yuzin separates five clean intelligence concerns without collapsing them into a shared mutable store:

| Concern | Subsystem | Persistence | Phase |
| :--- | :--- | :--- | :--- |
| Conversation Turns | Conversation History | Room `conversation_messages` / sessions | Core |
| Uploaded / Grounded Docs | Knowledge Engine (Hybrid RAG) | Room chunks / backend `KnowledgeEngine` | Phase 32 |
| Consent-Gated User Facts | Memory Intelligence | Room `memories` / backend `MemoryEngine` | Phase 33 |
| Tone, Affect & Language | Conversation & Emotional Intel | Stateless analysis + diagnostics | Phase 34 |
| Intent, Plan, Tools & Safety | **Agent Orchestration** | **In-memory task/audit state + existing `ActionHistoryItem`** | **Phase 35** |

## 2. Dual-Runtime Architecture

```
User Turn
   │
   ▼
AgentIntentClassifier (8 intents + prompt-injection defense)
   ├── GENERAL_CONVERSATION / INFORMATION_REQUEST / CLARIFICATION_REQUIRED
   │     └─► Existing Gemini Firebase AI Logic chat pipeline (unchanged)
   ├── UNSUPPORTED_REQUEST
   │     └─► Honest refusal response + audit log (no tool execution)
   ├── ACTION_REQUEST (single-step)
   │     └─► Existing ActionParser + ActionExecutor / pending confirmation flows
   └── MULTI_STEP_TASK (or explicit agent plan)
         │
         ▼
   BoundedTaskPlanner (<= 5 steps, schema validation, DAG cycle check)
         │
         ▼
   ActionSafetyManager / ActionSafetyEngine (LOW / MEDIUM / HIGH tiers)
         │
         ├── LOW (read-only) ──────► Parallel execution (max 2 workers)
         └── MEDIUM / HIGH ────────► Pauses in AWAITING_CONFIRMATION
                                     Requires fresh single-use owner confirmation
                                           │
                                           ▼
                                   AgentExecutionEngine
                                     • Revalidates owner, state, fingerprint
                                     • Runs via DeviceActionRunner / Knowledge / Memory
                                     • Bounded timeout & step retry
                                     • Redacts secrets/PII in audit events
                                     • Reports honest COMPLETED / PARTIAL / FAILED
```

## 3. Backward Compatibility & Separation Guarantees
- Room schema remains strictly **v16**; no schema bump or destructive migration was introduced.
- Production Android chat remains on **Gemini via Firebase AI Logic**.
- `StudioSection` remains at 5 tabs (`OVERVIEW`, `KNOWLEDGE`, `TRAINING`, `EVALUATION`, `DIAGNOSTICS`) while `StudioAgentIntelScreen` is mounted on `YuzinDestination.AGENT_INTEL`.
