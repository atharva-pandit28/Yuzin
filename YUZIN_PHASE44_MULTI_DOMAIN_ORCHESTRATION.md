# YUZIN Phase 44 — Multi-Domain Orchestration

## Bounded Composition
- Maximum composed domains per turn: `MAX_COMPOSED_DOMAINS = 4`.
- Weighted keyword, phrase, arithmetic-expression, and document-presence scoring selects 1 primary domain and up to 3 secondary domains deterministically.
- **Verified Example (Android & Python Tests):**  
  Query: *"Build a business plan involving financial calculations and market research"*  
  Composed Domains: `BUSINESS_DECISION` + `MATH_LOGIC` + `RESEARCH_EVIDENCE` + `WRITING_COMMUNICATION`  
  Selected Depth: `HIGH_IMPACT_DECISION` (`budgetMillis = 8000`)
- All composed guidance is merged into a single coherent internal directive (`unifiedPromptDirective`) so Yuzin responds once in a unified voice.
- **Defect Caught & Fixed During Testing:** Initial keyword list missed `"coding"`, `"programming"`, `"recursion"`, and `"software"`, causing a held-out Hinglish tutoring+coding query to miss `PROGRAMMING_ENGINEERING`; fixed identically in both Kotlin and Python.
