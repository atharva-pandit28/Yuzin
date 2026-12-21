# YUZIN Phase 44 — Domain Capabilities

All 12 internal task categories are implemented in `SpecializedDomain` (Kotlin & Python) and backed by reusable strategies in `DomainReasoningStrategies.kt` / `strategies.py`:

1. **General Knowledge & Everyday** — concise unified assistance respecting detected language.
2. **Research & Evidence-Based** — maps claims to retrieved evidence only; flags missing live web access.
3. **Programming & Engineering** — explanation, debugging, architecture, test plan, static security smell scan (`hardcoded_secret`, `raw_sql_concat`, `shell_or_eval`, `weak_crypto`, `insecure_http`), and explicit caveat that suggested code is not executed.
4. **Mathematics & Logical Reasoning** — safe recursive-descent arithmetic evaluator (`+`, `-`, `*`, `/`, `^`, parentheses; zero `eval`), equation mismatch checking, and honest symbolic-heuristic caveat.
5. **Science & Technical** — units, regime boundaries, established consensus vs open hypotheses.
6. **Writing & Communication** — tone/clarity/structure guidance in English, Hindi, and Hinglish preserving user intent.
7. **Education & Tutoring** — progressive breakdown, worked example, understanding check caveat (explanation != mastery).
8. **Planning & Productivity** — goal decomposition, dependencies, confirmation-gated Phase 42 task rules, no calendar sync claimed.
9. **Business & Decision Support** — assumptions, trade-offs, risks, non-advisory disclaimer.
10. **Creative & Brainstorming** — diverse structured angles; IP clearance requires human review.
11. **Personal Assistance** — consent-gated owner memories only; avoids intrusiveness or emotional dependency.
12. **Document Analysis & Grounded Q&A** — owner-scoped approved library passages wrapped as untrusted data.
