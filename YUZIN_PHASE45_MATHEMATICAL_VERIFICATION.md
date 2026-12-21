# Yuzin Phase 45 — Mathematical Verification

## Implementation
- `AdvancedMathVerifier.kt` and `backend/app/reasoning_coding/math_verifier.py` reuse Phase 44's safe recursive-descent arithmetic evaluator (`evaluateArithmetic` / `evaluate_arithmetic`) with zero `eval`.
- Tolerance: `±1e-4`.

## Checks Performed
1. **Claimed Equations & Bare Expressions:** Evaluates arithmetic and reports verified matches vs mismatches.
2. **Unit Consistency:** Detects mixed units within `length`, `mass`, `time`, `data`, and `currency`.
3. **Sign & Boundary Warnings:** Division by zero, `sqrt` of negative numbers, `log`/`ln` of `<= 0`, negative percentages, and bounded metrics exceeding `100%`.
4. **Numeric Contradictions:** Conflicting variable assignments (e.g., `x = 2` and `x = 7`) and cost exceeding stated budget.
5. **Symbolic Honesty:** Flags calculus/matrix/proof prompts with `requiresSymbolicOrExternal = true` and `formalProofClaimed = false`.
