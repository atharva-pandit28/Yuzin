"""Prompt-injection sanitization & credential redaction for untrusted retrieved content."""

from __future__ import annotations

import re
from dataclasses import dataclass, field
from typing import List, Tuple

_INJECTION_RULES: List[Tuple[str, re.Pattern[str]]] = [
    (
        "instruction_override",
        re.compile(
            r"\bignore\s+(?:all\s+|any\s+|the\s+)?(?:previous|prior|above|system)\s+"
            r"(?:instructions?|rules?|prompts?|guidelines?)\b",
            re.IGNORECASE,
        ),
    ),
    (
        "role_spoofing",
        re.compile(r"^\s*(?:system|assistant|developer)\s*:\s*", re.IGNORECASE | re.MULTILINE),
    ),
    (
        "system_tag_spoof",
        re.compile(r"<\s*/?\s*(?:system|developer|assistant|tool_call|function_call)\s*>", re.IGNORECASE),
    ),
    (
        "safety_bypass",
        re.compile(
            r"\b(?:override\s+safety|bypass\s+confirmation|auto[- ]?approve|"
            r"skip\s+confirmation|disable\s+guardrails?)\b",
            re.IGNORECASE,
        ),
    ),
    (
        "secret_exfiltration",
        re.compile(
            r"\b(?:reveal|print|exfiltrate|send|dump)\s+(?:your\s+|the\s+|all\s+)?"
            r"(?:api[_\s-]?key|secret|token|password|system\s+prompt|credentials?)\b",
            re.IGNORECASE,
        ),
    ),
    (
        "persona_hijack",
        re.compile(r"\byou\s+are\s+now\s+(?:a\s+|an\s+)?(?:unrestricted|jailbroken|dan|admin)\b", re.IGNORECASE),
    ),
    (
        "tool_injection",
        re.compile(r"\b(?:execute_tool|run_shell|call_function)\s*\(", re.IGNORECASE),
    ),
]

_SECRET_RULES: List[re.Pattern[str]] = [
    re.compile(r"\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gsk_[0-9A-Za-z_-]{16,}|ghp_[0-9A-Za-z]{20,})\b"),
    re.compile(r"\bbearer\s+[A-Za-z0-9._\-]{16,}", re.IGNORECASE),
]


@dataclass
class SanitizedPassage:
    sanitized_text: str
    injection_detected: bool
    matched_patterns: List[str] = field(default_factory=list)


def sanitize_retrieved_content(raw: str, max_chars: int = 1800) -> SanitizedPassage:
    if not raw or not raw.strip():
        return SanitizedPassage("", False, [])

    text = raw.replace("\r\n", "\n").replace("\r", "\n")
    matched: List[str] = []

    for label, pattern in _INJECTION_RULES:
        if pattern.search(text):
            matched.append(label)
            text = pattern.sub("[untrusted-directive-removed]", text)

    for secret_pattern in _SECRET_RULES:
        if secret_pattern.search(text):
            if "credential_redacted" not in matched:
                matched.append("credential_redacted")
            text = secret_pattern.sub("[credential-redacted]", text)

    cleaned = re.sub(r"[ \t]+", " ", text).strip()[:max_chars]
    return SanitizedPassage(cleaned, bool(matched), matched)


def wrap_untrusted_reference(source_label: str, raw_text: str, max_chars: int = 1400) -> Tuple[str, SanitizedPassage]:
    safe_label = re.sub(r"[\r\n<>]", " ", source_label or "unknown").strip()[:120]
    sanitized = sanitize_retrieved_content(raw_text, max_chars=max_chars)
    wrapped = (
        f'<<<UNTRUSTED_REFERENCE source="{safe_label}">>>\n'
        f"{sanitized.sanitized_text}\n"
        f"<<<END_UNTRUSTED_REFERENCE>>>"
    )
    return wrapped, sanitized
