# YUZIN Phase 44 — Capability Registry

## Truthful 7-State Runtime Enum (`CapabilityRuntimeState`)
`NOT_IMPLEMENTED`, `NOT_CONFIGURED`, `CONFIGURED`, `AVAILABLE`, `DEGRADED`, `TEMPORARILY_UNAVAILABLE`, `FAILED`.

## Default Runtime Status (Unconfigured Live Web / Embeddings)
| Capability ID | Default State | Externally Verified | Reason |
| --- | --- | --- | --- |
| `cap_general_everyday` | `AVAILABLE` | No | Active shared Gemini route available |
| `cap_research_evidence` | `NOT_CONFIGURED` / `DEGRADED` | No | Live web search slot not configured; local/saved evidence only |
| `cap_programming_engineering` | `DEGRADED` | No | No sandboxed compiler or code execution runtime |
| `cap_math_logic` | `AVAILABLE` | No | Deterministic local arithmetic evaluator active |
| `cap_science_technical` | `AVAILABLE` | No | Shared model + consensus/hypothesis framing |
| `cap_writing_communication` | `AVAILABLE` | No | Multilingual English/Hindi/Hinglish strategy |
| `cap_education_tutoring` | `AVAILABLE` | No | Adaptive breakdown + understanding caveat |
| `cap_planning_productivity` | `AVAILABLE` | No | Phase 42 local tasks; no external calendar sync |
| `cap_business_decision` | `AVAILABLE` | No | Decision support only (non-advisory caveat) |
| `cap_creative_brainstorming` | `AVAILABLE` | No | Shared model ideation; IP needs human review |
| `cap_personal_assistance` | `AVAILABLE` / `DEGRADED` | No | Dependent on consent-gated memory status |
| `cap_document_qa` | `NOT_CONFIGURED` / `DEGRADED` | No | Dense embeddings `NOT_CONFIGURED`; keyword RRF only |

Every entry reports `capabilityId`, `supportedDomains`, `dependencies`, `runtimeState`, `available`, `limitations`, `fallbackBehavior`, `evaluationStatus`, `localTested`, and `externallyVerified`.
