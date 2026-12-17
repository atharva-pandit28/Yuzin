# YUZIN PHASE 39: OPEN MODELS CATALOG & COMPATIBILITY REPORT

## 1. Implementation Summary
- **Backend Module:** `backend/app/model_adaptation/model_catalog.py` (`OpenModelCatalog`, `OpenModelSpec`, `ModelSuitabilityReport`)
- **Android Counterpart:** `baseCatalog` & compatibility evaluator in `app/src/main/java/com/example/domain/adaptation/ModelAdaptationCoordinator.kt`

## 2. Curated Model Catalog (7 Verified Specifications)
| Model ID | Params | License | Commercial Ship Allowed | Min VRAM QLoRA | Min VRAM LoRA |
|---|---:|---|:---:|---:|---:|
| `qwen2.5-1.5b-instruct` | 1.5B | Apache-2.0 | Yes | 6.0 GB | 10.0 GB |
| `qwen2.5-3b-instruct` | 3.0B | Qwen Research License | No | 8.0 GB | 14.0 GB |
| `qwen2.5-7b-instruct` | 7.6B | Apache-2.0 | Yes | 12.0 GB | 24.0 GB |
| `qwen2.5-coder-7b-instruct` | 7.6B | Apache-2.0 | Yes | 12.0 GB | 24.0 GB |
| `llama-3.2-3b-instruct` | 3.2B | Llama 3.2 Community License | Yes | 8.0 GB | 16.0 GB |
| `gemma-2-2b-it` | 2.6B | Gemma Terms of Use | Yes | 8.0 GB | 14.0 GB |
| `mistral-7b-instruct-v0.3` | 7.2B | Apache-2.0 | Yes | 12.0 GB | 24.0 GB |

## 3. Compatibility & Integrity Rules
- Evaluates task specialization alignment, language coverage (`en`, `hi`, `code`, `multilingual`), context window limits (e.g., flags 8K limitation on `gemma-2-2b-it` for long multi-document RAG), VRAM/quantization requirements, and commercial license gates (`qwen2.5-3b-instruct` marked `commercial_use_allowed = False`).
- Every entry includes explicit `known_limitations` and `unverified_warnings` (such as unverified Hinglish score or unverified hosted GPU SLA before real execution).
- **Zero Fake Benchmarks or Weight Downloads:** No weights are downloaded in Android or backend containers; compatibility evaluation is advisory metadata gating.

## 4. Verified Endpoints & Tests
- `GET /v1/model-adaptation/models/catalog`
- `POST /v1/model-adaptation/models/compatibility`
- Verified by `YuzinPhase39ModelAdaptationTests.test_3_open_model_catalog_compatibility_and_strategy_advisor` (PASSED).
