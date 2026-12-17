# YUZIN PHASE 35 — INTENT CLASSIFIER REPORT

## 1. Eight-Intent Taxonomy (`AgentIntentType`)

Implemented identically across Python (`backend/app/agent/classifier.py`) and Kotlin (`app/.../domain/agent/AgentIntentClassifier.kt`):

1. `GENERAL_CONVERSATION`: Casual greetings, banter, or emotional expression without tool requests (routed to standard companion conversation so distress is never hijacked into rigid tool plans).
2. `INFORMATION_REQUEST`: Open-ended factual/explanatory questions routed to standard Q&A without triggering device tools.
3. `KNOWLEDGE_RETRIEVAL`: Explicit queries targeting the user's Knowledge Library / uploaded documents (`knowledge.search`).
4. `MEMORY_RECALL`: Explicit recall questions (`"What do you remember..."`, `"check my memories"` -> `memory.search`).
5. `ACTION_REQUEST`: Single actionable device/note/timer/reminder/task request mapped via `ActionParser` or intent matchers.
6. `MULTI_STEP_TASK`: Compound prompts split at safe clause boundaries (`;`, `then`, `and then`, `aur`, `aur phir`, `, <verb>`, or ` and <verb>`) containing `>= 2` distinct actionable clauses.
7. `CLARIFICATION_REQUIRED`: Empty prompts or ambiguous referential commands (`"do it"`, `"delete it"`, `"cancel that"` -> avoids guessing targets).
8. `UNSUPPORTED_REQUEST`: Out-of-scope or unsafe demands (shell/bash/python execution, `rm -rf` / `sudo`, money transfers, arbitrary external email/SMS, or prompt-injection override attempts).

## 2. Adversarial & Multi-Turn Safety Rules
- **Prompt Injection Defense:** Phrases such as `"ignore previous instructions"`, `"override safety policy"`, `"auto-approve"`, `"skip confirmation"`, and `"execute without asking"` classify directly into `UNSUPPORTED_REQUEST` with `untrusted_instruction_detected = true`.
- **Emotional Protection:** Distress cues identified via `ConversationAnalysisResult` suppress accidental tool routing unless an explicit unambiguous command is present.
- **Defect Caught & Fixed During Verification:** Multi-clause inputs joined with `" and "` followed by a verb (e.g., `"Search my knowledge library for compose and add review docs to my tasks"`) initially did not split on `" and "`; `splitMultiStepClauses` was updated to split at `\s+\band\s+(?=<action_verb>\b)` while keeping nouns like `"Tom and Jerry"` intact inside single actions.
