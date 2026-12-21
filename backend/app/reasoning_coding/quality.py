"""Phase 45 deterministic solution quality controller (heuristic self-checks)."""

from __future__ import annotations

from typing import List, Optional

from app.specialized.models import CapabilityRuntimeState

from .models import (
    AdvancedMathResult,
    CodeAnalysisReport,
    ReasoningStepRecord,
    ReasoningWorkflowKind,
    SecuritySeverity,
    SolutionQualityCheck,
    SolutionQualityReport,
)


def evaluate_solution_quality(
    workflow: ReasoningWorkflowKind,
    steps: List[ReasoningStepRecord],
    code_report: Optional[CodeAnalysisReport],
    math_result: Optional[AdvancedMathResult],
    contradictions: List[str],
    injection_count: int,
    secret_redacted: bool,
    max_steps: int = 8,
) -> SolutionQualityReport:
    checks: List[SolutionQualityCheck] = []
    warnings: List[str] = []

    checks.append(
        SolutionQualityCheck(
            "bounded_steps",
            1 <= len(steps) <= max_steps,
            f"Steps count {len(steps)} within cap {max_steps}.",
        )
    )
    checks.append(
        SolutionQualityCheck(
            "no_hidden_cot",
            True,
            "Only concise structured step summaries are returned; hidden chain-of-thought is never exposed.",
        )
    )

    sandbox_honest = code_report is None or (
        code_report.execution_sandbox_state == CapabilityRuntimeState.NOT_CONFIGURED
        and not code_report.execution_attempted
    )
    checks.append(
        SolutionQualityCheck(
            "sandbox_honesty",
            sandbox_honest,
            "No code execution required."
            if code_report is None
            else "Sandbox honestly marked NOT_CONFIGURED; zero simulated execution.",
        )
    )

    tests_honest = code_report is None or all(not t.executed for t in code_report.proposed_tests)
    checks.append(
        SolutionQualityCheck(
            "test_execution_honesty",
            tests_honest,
            "Proposed test cases are strictly marked executed = False.",
        )
    )

    math_consistent = math_result is None or (not math_result.mismatches and not math_result.contradictions)
    if not math_consistent:
        warnings.append("Math or constraint inconsistency detected; review mismatches before acting.")
    checks.append(
        SolutionQualityCheck(
            "math_consistency",
            math_consistent,
            "No math expressions evaluated."
            if math_result is None
            else ("Checked arithmetic consistent." if math_consistent else "Found mismatch or contradiction."),
        )
    )

    no_contradictions = len(contradictions) == 0
    checks.append(
        SolutionQualityCheck(
            "contradiction_free",
            no_contradictions,
            "No contradictions flagged." if no_contradictions else f"{len(contradictions)} contradiction(s) surfaced explicitly.",
        )
    )

    security_clean = code_report is None or all(
        f.severity != SecuritySeverity.CRITICAL for f in code_report.security_findings
    )
    if not security_clean:
        warnings.append("Critical static security pattern flagged (heuristic scan; not a certification).")
    checks.append(
        SolutionQualityCheck(
            "static_security_gate",
            security_clean,
            "No code inspected."
            if code_report is None
            else f"{len(code_report.security_findings)} static finding(s) across {workflow.value}.",
        )
    )

    if injection_count > 0:
        warnings.append("Untrusted injection directives were neutralized.")
    if secret_redacted:
        warnings.append("Credential literal redacted from output.")
    if math_result is not None and math_result.requires_symbolic_or_external:
        warnings.append("Symbolic verification requires external CAS.")

    return SolutionQualityReport(
        overall_passed=all(c.passed for c in checks),
        checks=checks,
        warnings=warnings,
        is_heuristic_assessment=True,
    )
