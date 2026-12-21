"""Phase 45 static code understanding, stack-trace parser, 10-category security scan, and test proposals.

Never compiles or executes untrusted code. Sandbox state is always NOT_CONFIGURED.
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from typing import List, Tuple

from app.knowledge_intel.sanitizer import sanitize_retrieved_content
from app.specialized.models import CapabilityRuntimeState

from .models import (
    CodeAnalysisReport,
    CodeUnderstandingSummary,
    FindingConfidence,
    SecuritySeverity,
    StackTraceAnalysis,
    StaticSecurityFinding,
    TestCaseProposal,
)


@dataclass(frozen=True)
class _SecurityRule:
    rule_id: str
    category: str
    severity: SecuritySeverity
    base_confidence: FindingConfidence
    pattern: re.Pattern[str]
    explanation: str
    remediation: str


_SECURITY_RULES: List[_SecurityRule] = [
    _SecurityRule(
        "sec_hardcoded_credentials",
        "hardcoded_credentials",
        SecuritySeverity.CRITICAL,
        FindingConfidence.CONFIRMED_STATIC_PATTERN,
        re.compile(
            r"(?:\b(?:api[_-]?key|secret|password|passwd|auth[_-]?token|private[_-]?key)\s*[:=]\s*[\"'][^\"']{6,}[\"']"
            r"|\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{16,}|ghp_[0-9A-Za-z]{20,})\b)",
            re.IGNORECASE,
        ),
        "Possible hardcoded credential, token, or API key literal detected in source text.",
        "Move secrets to environment variables or a secure vault; rotate any exposed key.",
    ),
    _SecurityRule(
        "sec_unsafe_input_handling",
        "unsafe_input_handling",
        SecuritySeverity.MEDIUM,
        FindingConfidence.CONTEXT_DEPENDENT,
        re.compile(
            r"(?:\b(?:readLine|getParameter|req\.query|req\.body|intent\.getStringExtra)\b|\binput\s*\(|!!(?=\s|$|\.|[,;)]))",
            re.IGNORECASE,
        ),
        "External input or unchecked non-null assertion appears without visible validation in this snippet.",
        "Validate type, bounds, allowed characters, and nullability before passing external input downstream.",
    ),
    _SecurityRule(
        "sec_injection_risks",
        "injection_risks",
        SecuritySeverity.HIGH,
        FindingConfidence.POTENTIAL_VULNERABILITY,
        re.compile(
            r"(?:\b(?:SELECT|INSERT|UPDATE|DELETE)\b[^;\n]*(?:\+|\$\{|\bf\"|%\s*\()"
            r"|\brawQuery\s*\(|\binnerHTML\s*=|\bdangerouslySetInnerHTML\b|\bMarkup\s*\()",
            re.IGNORECASE,
        ),
        "Dynamic query or HTML/template concatenation indicates a potential SQL, script, or markup injection vector.",
        "Use parameterized queries/prepared statements and safe framework text bindings or escaping.",
    ),
    _SecurityRule(
        "sec_insecure_deserialization",
        "insecure_deserialization",
        SecuritySeverity.HIGH,
        FindingConfidence.POTENTIAL_VULNERABILITY,
        re.compile(
            r"(?:\bObjectInputStream\b|\bpickle\.loads?\s*\(|\bmarshal\.loads?\s*\(|\byaml\.load\s*\((?![^)]*SafeLoader))",
            re.IGNORECASE,
        ),
        "Potentially unsafe object deserialization API detected; untrusted payloads may trigger code execution.",
        "Use strict schema-validated formats (JSON/Protobuf) or safe loaders (e.g., yaml.safe_load).",
    ),
    _SecurityRule(
        "sec_missing_authz_checks",
        "missing_authorization_checks",
        SecuritySeverity.HIGH,
        FindingConfidence.CONTEXT_DEPENDENT,
        re.compile(
            r"(?:\ballow[_ -]?all\b|@PermitAll|\bskip[_ -]?auth\b|\bdisable[_ -]?auth\b"
            r"|allow\s+read,\s*write\s*:\s*if\s+true|\bno\s+auth\s+check\b|\bTODO[:\s]+auth)",
            re.IGNORECASE,
        ),
        "Bypassed, overly permissive, or missing authorization guard pattern detected.",
        "Enforce explicit authenticated identity and owner/role checks server-side and in security rules.",
    ),
    _SecurityRule(
        "sec_sensitive_data_exposure",
        "sensitive_data_exposure",
        SecuritySeverity.MEDIUM,
        FindingConfidence.POTENTIAL_VULNERABILITY,
        re.compile(
            r"(?:\b(?:Log\.[deiwv]|println|print|console\.log|logger\.(?:info|debug|warn|error))\s*\([^)]*"
            r"(?:password|passwd|secret|token|api[_-]?key|credential|ssn)"
            r"|http://(?!localhost|127\.0\.0\.1|10\.0\.2\.2))",
            re.IGNORECASE,
        ),
        "Potential exposure of sensitive values in logs or unencrypted HTTP transport detected.",
        "Redact credentials/PII before logging and enforce HTTPS/TLS for remote network traffic.",
    ),
    _SecurityRule(
        "sec_unsafe_file_operations",
        "unsafe_file_operations",
        SecuritySeverity.MEDIUM,
        FindingConfidence.CONTEXT_DEPENDENT,
        re.compile(
            r"(?:\.\./|\.\.\\|\bFile\s*\(\s*(?:req|user|input|param|path|filename)"
            r"|\bopen\s*\(\s*(?:req|user|input|param|path|filename)|\bcreateTempFile\b)",
            re.IGNORECASE,
        ),
        "Path traversal sequence or file operation using potentially untrusted path input detected.",
        "Canonicalize paths, verify they remain under an allowed base directory, and reject '..' traversal segments.",
    ),
    _SecurityRule(
        "sec_dangerous_shell_invocation",
        "dangerous_shell_invocation",
        SecuritySeverity.HIGH,
        FindingConfidence.CONFIRMED_STATIC_PATTERN,
        re.compile(
            r"(?:\bRuntime\.getRuntime\s*\(\s*\)\s*\.exec\s*\(|\bProcessBuilder\s*\(|\bos\.system\s*\("
            r"|\bsubprocess\.\w+\s*\([^)]*shell\s*=\s*True|\beval\s*\(|\bexec\s*\()",
            re.IGNORECASE,
        ),
        "Dynamic shell command execution or runtime code evaluation API detected.",
        "Avoid eval/exec/shell=True; prefer direct library APIs or strict allowlisted argument arrays.",
    ),
    _SecurityRule(
        "sec_weak_crypto",
        "weak_crypto",
        SecuritySeverity.MEDIUM,
        FindingConfidence.CONFIRMED_STATIC_PATTERN,
        re.compile(
            r"(?:\b(?:MD5|SHA-?1|DES|RC4)\b|AES/ECB|\bhashlib\.(?:md5|sha1)\b)",
            re.IGNORECASE,
        ),
        "Legacy/weak cryptographic hash or cipher mode detected.",
        "Use SHA-256/SHA-512, AES-GCM, and Argon2id/scrypt/PBKDF2 for passwords.",
    ),
    _SecurityRule(
        "sec_inadequate_error_handling",
        "inadequate_error_handling",
        SecuritySeverity.LOW,
        FindingConfidence.CONTEXT_DEPENDENT,
        re.compile(
            r"(?:catch\s*\([^)]*\)\s*\{\s*(?://[^\n]*)?\s*\}|\bexcept(?:\s+\w+)?\s*:\s*pass\b)",
            re.IGNORECASE | re.DOTALL,
        ),
        "Empty catch or silent except: pass block may swallow failures and hide security or data-loss bugs.",
        "Handle exceptions explicitly, preserve cancellation exceptions, and surface safe actionable errors.",
    ),
]

_COMMENT_RE = re.compile(r"(?://[^\n]*|/\*[\s\S]*?\*/|#[^\n]*)")


def looks_like_code_or_trace(text: str) -> bool:
    if not text or not text.strip():
        return False
    return bool(
        re.search(
            r"(```|\bfun\s+\w+\s*\(|\bdef\s+\w+\s*\(|\bclass\s+\w+|\bfunction\s+\w+|\bSELECT\s+.+\s+FROM\b"
            r"|\bimport\s+[\w.]+|\btry\s*\{|\bcatch\s*\(|Exception\b|Traceback \(most recent call last\)"
            r"|\bGradle\b|\bbuild failed\b|\bstack ?trace\b|\bsecurity review\b|\bcode review\b|\brefactor\b|\bdebug\b)",
            text,
            re.IGNORECASE,
        )
    )


def detect_language(text: str) -> str:
    if re.search(r"\b(fun\s+\w+|val\s+\w+|var\s+\w+|data class|suspend fun)\b", text):
        return "Kotlin"
    if re.search(r"\b(def\s+\w+|elif\b|except\b|Traceback \(most recent call last\)|from\s+\w+\s+import)", text):
        return "Python"
    if re.search(r"\b(public\s+class|private\s+static|System\.out\.println|NullPointerException)", text):
        return "Java"
    if re.search(r"\b(function\s+\w+|const\s+\w+|let\s+\w+|console\.log|dangerouslySetInnerHTML)", text):
        return "JavaScript/TypeScript"
    if re.search(r"\b(SELECT\s+.+\s+FROM|INSERT\s+INTO|UPDATE\s+\w+\s+SET|DELETE\s+FROM)\b", text, re.IGNORECASE):
        return "SQL"
    if re.search(r"(implementation\s*\(|build\.gradle|FAILURE:\s+Build failed)", text, re.IGNORECASE):
        return "Gradle/Kotlin DSL"
    if re.search(r"\b(bash|sh\s+-c|#!/bin/(?:ba)?sh|subprocess|os\.system)\b", text):
        return "Shell"
    return "Unknown/Plaintext"


def scan_security(source: str) -> List[StaticSecurityFinding]:
    if not source or not source.strip():
        return []
    lines = source.replace("\r\n", "\n").split("\n")
    findings: List[StaticSecurityFinding] = []
    for rule in _SECURITY_RULES:
        match = rule.pattern.search(source)
        if not match:
            continue
        line_no = source[: match.start()].count("\n") + 1
        line_text = lines[line_no - 1].strip() if 0 <= line_no - 1 < len(lines) else ""
        is_comment = line_text.startswith("//") or line_text.startswith("#") or line_text.startswith("*")
        is_example = bool(re.search(r"\b(?:example|dummy|placeholder|sample|mock|fake)\b", line_text, re.IGNORECASE))
        if is_comment and rule.rule_id != "sec_missing_authz_checks":
            confidence = FindingConfidence.POSSIBLE_FALSE_POSITIVE
        elif is_example and rule.rule_id == "sec_hardcoded_credentials":
            confidence = FindingConfidence.POSSIBLE_FALSE_POSITIVE
        else:
            confidence = rule.base_confidence
        findings.append(
            StaticSecurityFinding(
                rule_id=rule.rule_id,
                category=rule.category,
                severity=rule.severity,
                confidence=confidence,
                explanation=rule.explanation,
                remediation=rule.remediation,
                line_number=line_no,
            )
        )
    findings.sort(key=lambda f: f.severity.rank, reverse=True)
    return findings


def parse_stack_trace(text: str) -> StackTraceAnalysis:
    java_match = re.search(r"([A-Za-z0-9_.$]+(?:Exception|Error)):\s*([^\n]+)", text)
    py_header = bool(re.search(r"Traceback \(most recent call last\):", text))
    py_err = re.search(r"^([A-Za-z_][A-Za-z0-9_]*(?:Error|Exception)):\s*(.+)$", text, re.MULTILINE)
    gradle_fail = bool(re.search(r"FAILURE:\s*Build failed with an exception\.", text))
    frames = [
        m.group(0).strip()[:120]
        for m in re.finditer(r"(?:^\s*at\s+[^\n]+|^\s*File\s+\"[^\"]+\",\s+line\s+\d+[^\n]*)", text, re.MULTILINE)
    ][:5]

    if not java_match and not py_header and not py_err and not gradle_fail and not frames:
        return StackTraceAnalysis(
            detected=False,
            error_type="None",
            symptom_summary="No stack trace or compiler failure header detected.",
            likely_root_cause="Not applicable — static inspection only.",
            suggested_fix_steps=[],
            regression_risks=[],
            top_frames=[],
        )

    if gradle_fail:
        error_type = "GradleBuildFailure"
    elif java_match:
        error_type = java_match.group(1).rsplit(".", 1)[-1]
    elif py_err:
        error_type = py_err.group(1)
    else:
        error_type = "RuntimeStackTrace"

    raw_detail = (java_match.group(2) if java_match else (py_err.group(2) if py_err else "Check logs")).strip()
    safe_detail = sanitize_retrieved_content(raw_detail, max_chars=180).sanitized_text

    if "NullPointer" in error_type or "AttributeError" in error_type:
        root_cause = "Dereferenced a null/None value before validating initialization or response shape."
    elif any(k in error_type for k in ("IndexOutOfBounds", "IndexError", "KeyError")):
        root_cause = "Collection or map access assumed an index/key existed without bounds or membership checking."
    elif "ClassCast" in error_type or "TypeError" in error_type:
        root_cause = "Incompatible runtime type passed across a function boundary or deserialization step."
    elif "Security" in error_type or "Permission" in error_type:
        root_cause = "Missing runtime permission, manifest declaration, or authorization check."
    elif "Gradle" in error_type or "Unresolved" in error_type:
        root_cause = "Missing dependency, mismatched import/symbol, or incompatible version catalog entry."
    elif "Timeout" in error_type:
        root_cause = "Blocking I/O or slow downstream operation exceeded configured execution budget."
    else:
        root_cause = "Likely defect near the top application frame; verify preconditions and input assumptions."

    return StackTraceAnalysis(
        detected=True,
        error_type=error_type,
        symptom_summary=f"{error_type}: {safe_detail}",
        likely_root_cause=root_cause,
        suggested_fix_steps=[
            "Inspect the top application frame first (distinguishing library internals from your code).",
            "Add explicit precondition/null/bounds checks around the failing line before mutating state.",
            f"Write a minimal failing regression unit test reproducing '{error_type}' before applying the fix.",
        ],
        regression_risks=[
            "Silent fallback values can mask real contract violations upstream.",
            "Changing method signatures or nullability may affect callers outside this snippet.",
        ],
        top_frames=frames,
    )


def analyze_code(raw_input: str) -> CodeAnalysisReport:
    text = (raw_input or "").replace("\r\n", "\n").replace("\r", "\n")
    sanitized_check = sanitize_retrieved_content(text, max_chars=6000)
    comments_sanitized = any(
        sanitize_retrieved_content(m.group(0), max_chars=800).injection_detected
        for m in _COMMENT_RE.finditer(text)
    )
    language = detect_language(text)
    lines = text.split("\n")
    symbols: List[str] = []
    for m in re.finditer(r"\b(?:fun|def|function|class|interface|object|data class)\s+([A-Za-z_][A-Za-z0-9_]*)", text):
        sym = m.group(1)
        if sym not in symbols:
            symbols.append(sym)
        if len(symbols) >= 16:
            break
    imports: List[str] = []
    for m in re.finditer(r"^\s*(?:import|from)\s+([A-Za-z0-9_.*]+)", text, re.MULTILINE):
        imp = m.group(1)
        if imp not in imports:
            imports.append(imp)
        if len(imports) >= 12:
            break
    branch_count = len(re.findall(r"\b(?:if|else if|elif|when|switch|case|for|while|catch|except)\b", text))
    has_error_handling = bool(re.search(r"\b(?:try|catch|except|finally|runCatching|Result\.failure)\b", text))
    if re.search(r"\b(?:fun\s+main|def\s+main|if\s+__name__\s*==\s*['\"]__main__['\"]|public\s+static\s+void\s+main)\b", text):
        entry_note = "Explicit main entry point detected."
    elif symbols:
        entry_note = f"No main entry point; primary symbols start with {symbols[0]}."
    else:
        entry_note = "Snippet appears partial or declarative; full repository context not present."

    understanding = CodeUnderstandingSummary(
        language=language,
        line_count=len(lines),
        symbols=symbols,
        imports_or_deps=imports,
        branch_count=branch_count,
        has_error_handling=has_error_handling,
        likely_entry_note=entry_note,
        code_comments_sanitized=comments_sanitized,
    )
    stack_trace = parse_stack_trace(text)
    findings = scan_security(text)

    review_notes: List[str] = []
    if comments_sanitized:
        review_notes.append("Untrusted instruction-like directive detected inside code comments and neutralized as passive data.")
    if branch_count >= 6:
        review_notes.append(f"High branching count ({branch_count}) suggests decomposing nested logic for readability.")
    if not has_error_handling and len(lines) >= 6 and not stack_trace.detected:
        review_notes.append("No explicit error handling found in this snippet; verify failure modes.")
    if findings:
        review_notes.append(f"Static security scan flagged {len(findings)} concern(s); highest severity is {findings[0].severity.value}.")
    if re.search(r"\b(TODO|FIXME|HACK)\b", text):
        review_notes.append("Deferred maintenance marker (TODO/FIXME/HACK) present in code.")
    review_notes.append("Static review only — compile/runtime behavior depends on repository context not inspected here.")

    proposals: List[TestCaseProposal] = [
        TestCaseProposal(
            title=f"Nominal happy-path behavior for {symbols[0] if symbols else 'target unit'}",
            kind="functional",
            rationale="Confirms expected output on standard valid input.",
            executed=False,
        ),
        TestCaseProposal(
            title="Empty, null, and extreme boundary inputs",
            kind="edge_case",
            rationale="Guards against off-by-one errors, null dereferences, and empty collection failures.",
            executed=False,
        ),
    ]
    if stack_trace.detected:
        proposals.append(
            TestCaseProposal(
                title=f"Regression test reproducing {stack_trace.error_type}",
                kind="regression",
                rationale="Prevents re-introducing the reported failure symptom.",
                executed=False,
            )
        )
    if findings:
        proposals.append(
            TestCaseProposal(
                title=f"Security regression test for {findings[0].category}",
                kind="security",
                rationale=f"Verifies remediation blocks suspicious input ({findings[0].severity.value}).",
                executed=False,
            )
        )
    if has_error_handling:
        proposals.append(
            TestCaseProposal(
                title="Failure propagation and cancellation handling",
                kind="failure_mode",
                rationale="Ensures errors are surfaced safely without swallowing exceptions or cancellation.",
                executed=False,
            )
        )

    disclaimer = (
        "Code was statically inspected only (credential-like values redacted) — NOT compiled, executed, or passed in a sandbox."
        if "credential_redacted" in sanitized_check.matched_patterns
        else "Code was statically inspected only — NOT compiled, executed, or passed in a sandbox."
    )
    return CodeAnalysisReport(
        understanding=understanding,
        stack_trace=stack_trace,
        security_findings=findings,
        review_notes=review_notes,
        proposed_tests=proposals,
        execution_sandbox_state=CapabilityRuntimeState.NOT_CONFIGURED,
        execution_attempted=False,
        execution_disclaimer=disclaimer,
        security_certification_claimed=False,
    )
