# YUZIN Phase 44 — Reasoning Policy

## Adaptive Reasoning Depth (`ReasoningDepthLevel`)
| Level | Max Domains | Max Snippets | Budget (ms) | Assumption Check | Alternatives | Result Check |
| --- | --- | --- | --- | --- | --- | --- |
| `CONVERSATIONAL` | 1 | 2 | 1,500 | No | No | No |
| `INFORMATIONAL` | 2 | 4 | 3,000 | No | No | Domain-dependent |
| `ANALYTICAL` | 3 | 6 | 5,000 | Yes | Yes | Domain-dependent |
| `DEEP_TECHNICAL` | 3 | 6 | 6,000 | Yes | No | Domain-dependent |
| `RESEARCH_HEAVY` | 4 | 8 | 8,000 | Yes | No | Yes |
| `HIGH_IMPACT_DECISION` | 4 | 8 | 8,000 | Yes | Yes | Yes |

## Guardrails
- `hiddenChainOfThoughtExposed` is always `false`.
- `claimsDeepModelUsed` is always `false` (never implies a separate reasoning model ran merely because a complexity label was selected).
- Simple conversational turns stay crisp and avoid unnecessary multi-domain overhead.
