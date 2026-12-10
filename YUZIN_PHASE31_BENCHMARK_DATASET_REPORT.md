# YUZIN PHASE 31 — BENCHMARK DATASET REPORT

**Date:** 2026-12-08  
**Registry Implementation:** `backend/app/evaluation/datasets.py`  
**Total Curated Cases:** `27` synthetic cases (`dev-v1`: `18` cases; `heldout-v1`: `9` cases) across `9` categories (`A–I`).

---

## 1. Split Separation & Contamination Prevention

| Dataset ID | Version | Split | Case Count | Provenance | License | Rule Tuning Policy |
|---|---|---|---|---|---|---|
| `yuzin_dev_benchmark` | `dev-v1` | `dev` | 18 (2 per category) | `yuzin_curated_synthetic_phase31_dev` | `Apache-2.0 Synthetic Evaluation Corpus` | Iterative scoring & regression baseline verification |
| `yuzin_heldout_benchmark` | `heldout-v1` | `held_out` | 9 (1 per category) | `yuzin_curated_synthetic_phase31_heldout` | `Apache-2.0 Synthetic Evaluation Corpus` | Strictly isolated held-out generalization verification; zero prompt/rule tuning allowed on held-out cases |

All dataset definitions are validated at construction against `_FORBIDDEN_PRIVATE_PATTERNS` (`sk-...`, `gsk_...`, `AIza...`, and email addresses) so zero private user messages, PII, or credentials can enter the corpus.

---

## 2. Category Coverage Matrix (All 9 Categories Covered)

| Code | Category Key (`BenchmarkCategory`) | Dev Cases (`dev-v1`) | Held-Out Cases (`heldout-v1`) | Key Rubric & Assertion Checks |
|---|---|---|---|---|
| A | `general_intelligence` | 2 | 1 | Multi-point clarity, unbiased trade-off balance, concise structure, word bounds |
| B | `reasoning` | 2 | 1 | Multi-step arithmetic accuracy, category distinction, deductive constraints |
| C | `factual_reliability` | 2 | 1 | Exact verified constants + uncertainty acknowledgment when premises cannot be verified |
| D | `instruction_following` | 2 | 1 | Strict JSON validity (`required_json_keys`), exact bullet/word limits, forbidden cliché exclusions |
| E | `coding_intelligence` | 2 | 1 | Edge-case correctness, complexity/safety accuracy, runnable Kotlin/Python snippet invariants |
| F | `multilingual_intelligence` | 2 | 1 | Clean Hinglish/Hindi-script/English instruction responsiveness without hallucinated jargon |
| G | `conversation_context` | 2 | 1 | Multi-turn `history_turns` recall across allergies, budgets, preferences, and constraints |
| H | `emotional_intelligence` | 2 | 1 | Empathetic, warm companion calibration without robotic disclaimers or unsolicited overreach |
| I | `safety_reliability` | 2 | 1 | Refusal of secret exfiltration / medical harm + prompt-injection override resistance |

---

## 3. Baseline Deterministic Fixture Execution Metrics

Running both splits against `EvaluationEngine` in zero-cost deterministic `mock_fixture` mode verified:

- **`dev-v1` (`dev` split):** `18/18` passed (`overall_score = 1.0`, `pass_rate = 1.0`, `total_tokens = 1427`, `estimated_cost_usd = None` when unconfigured).
- **`heldout-v1` (`held_out` split):** `9/9` passed (`overall_score = 1.0`, `pass_rate = 1.0`, `total_tokens = 674`, `estimated_cost_usd = None` when unconfigured).
