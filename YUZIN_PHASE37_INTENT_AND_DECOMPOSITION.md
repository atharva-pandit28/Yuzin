# YUZIN PHASE 37: INTENT DETECTION & QUERY DECOMPOSITION

**Project:** Yuzin  
**Components:** `ResearchIntentAnalyzer` (`backend/app/research/intent.py`), `ResearchQueryClassifier` (`ResearchProvider.kt`), `ResearchPlanner` (`ResearchPlanner.kt`), `AiTaskClassifier` (`AiTaskClassifier.kt`)  

---

## 1. Purpose & Boundary with General Reasoning

Not every prompt deserves external search latency or external query exposure:
- **Casual greetings** (`"How are you doing today?"`, `"Good morning!"`), **device actions** (`"Set a timer for 5 minutes"`), **mathematics**, **personal memory lookups**, and **static conceptual architecture questions** (`"Compare SQL vs NoSQL trade-offs for an offline-first mobile app"`) must NOT trigger external retrieval in `AUTO` mode.
- External research triggers in `AUTO` mode when the prompt asks for **current/time-sensitive facts**, **fact verification / fact checks**, **technical or official documentation**, **clinical/scientific studies**, **current product/benchmark pricing**, **financial valuation/revenue**, or **explicit deep research** (`ResearchMode.ALWAYS`).

---

## 2. Intent Classification Signals

### 2.1 Android (`ResearchQueryClassifier` + `ResearchPlanner`)
- `ResearchQueryClassifier.shouldTriggerResearch(query, mode)` preserves `ResearchMode.OFF` (never search), `ResearchMode.ALWAYS` (always search), and `ResearchMode.AUTO` (time-sensitive + research verification keywords while excluding casual phrases).
- `ResearchPlanner.plan(...)` classifies queries into 11 `ResearchDomain` buckets:
  - `CURRENT_AFFAIRS`, `POLITICS_POLICY`, `LEGAL_CIVIC`, `SCIENCE_TECH`, `BUSINESS_ECONOMICS`, `PRODUCT_COMPARISON`, `HISTORICAL`, `ACADEMIC`, `HEALTH_MEDICAL`, `DOCUMENT_CONTEXT`, `GENERAL_STATIC`.
- Selects one of 5 `RetrievalStrategy` plans:
  - `MODEL_KNOWLEDGE_ONLY`, `SINGLE_SEARCH_CURRENT`, `MULTI_SOURCE_DEEP`, `DOCUMENT_GROUNDED`, `FOLLOWUP_REUSE_PRIOR_SOURCES`.
- Distinguishes explicit **follow-up queries** over prior verified session sources so repeated clarifying questions reuse prior citations rather than firing duplicate searches unless fresh updates are requested.

### 2.2 Backend (`ResearchIntentAnalyzer`)
- Evaluates request category (`current_events`, `comparison`, `technical_docs`, `fact_verification`, `historical_research`, `academic_evidence`, `multi_source_summary`, `general_static`, `casual_or_device`).
- Respects `force_research=True` / `force_research=False` and avoids false-positive triggers on greetings and Android device-control phrasing.

---

## 3. Bounded Sub-Question Decomposition

Complex or multi-part questions are decomposed strictly within hard Phase 37 limits (`MAX_SUB_QUESTIONS = 4`):
- Splits on multiple `?` delimiters, semicolons (`;`), and conjunctions introducing secondary clauses (`and how/what/why/who/when/which`).
- Deduplicates short or redundant fragments (`length >= 8`) and caps the resulting plan at at most **4** sub-questions.
- If a query is concise and single-faceted, keeps `[sanitizedQuery]` (1 sub-question) to avoid redundant adapter fan-out.

---

## 4. External Query Privacy Scrubbing

Before any query string leaves the local boundary (`ResearchIntelligenceCoordinator.sanitizeExternalQuery`, `ResearchIntentAnalyzer.sanitize_external_query`):
- Strips self-disclosed personal attributes (`my name/email/phone/password/token/secret/address/salary/doctor is ...`).
- Redacts email addresses and token patterns (`AIza...`, `sk-...`, `gsk_...`).
- For short pronoun follow-ups (`it`, `they`, `their`, `them`, `those`, `both`), resolves context using the sanitized prior active topic rather than attaching unrelated private memories.
- Normalizes whitespace and caps external query length to `260` characters on Android (`300` on backend).
