from __future__ import annotations

import re
from typing import Any, Iterable

_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(r"(?i)\bbearer\s+[A-Za-z0-9\-._~+/]+=*"), "Bearer [REDACTED_TOKEN]"),
    (re.compile(r"\beyJ[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{6,}(?:\.[A-Za-z0-9_-]*)?"), "[REDACTED_JWT]"),
    (re.compile(r"\bAIza[A-Za-z0-9_-]{10,}\b"), "[REDACTED_GOOGLE_KEY]"),
    (re.compile(r"\b(?:gsk|sk|hf|ghp|gho|ghu|ghs|ghr|xoxb|xoxp)[-_][A-Za-z0-9_-]{8,}\b"), "[REDACTED_API_KEY]"),
    (re.compile(r"\bya29\.[A-Za-z0-9_.\-]{10,}\b"), "[REDACTED_OAUTH_TOKEN]"),
    (re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z ]*PRIVATE KEY-----"), "[REDACTED_PRIVATE_KEY]"),
    (re.compile(r"(?i)([?&](?:key|token|auth|access_token|id_token|signature|sig|X-Goog-Signature)=)[^&\s]+"), r"\1[REDACTED]"),
    (re.compile(r"(?i)\b(password|passwd|secret|api_key|apikey|token|authorization)\s*[:=]\s*[^\s,;]+"), r"\1=[REDACTED]"),
    (re.compile(r"\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b"), "[REDACTED_EMAIL]"),
)

_SENSITIVE_KEY_NAMES = {
    "authorization",
    "x-firebase-appcheck",
    "x-api-key",
    "api_key",
    "apikey",
    "openai_api_key",
    "anthropic_api_key",
    "groq_api_key",
    "token",
    "id_token",
    "access_token",
    "refresh_token",
    "password",
    "secret",
    "private_key",
    "client_secret",
    "credential",
    "credentials",
}


def redact_text(raw: str, max_length: int = 512, extra_secrets: Iterable[str] = ()) -> str:
    if not raw:
        return ""
    cleaned = raw
    for secret in extra_secrets:
        if secret and len(secret) >= 4:
            cleaned = cleaned.replace(secret, "[REDACTED_SECRET]")
    for pattern, replacement in _PATTERNS:
        cleaned = pattern.sub(replacement, cleaned)
    return cleaned[:max_length]


def redact_mapping(data: dict[str, Any], extra_secrets: Iterable[str] = ()) -> dict[str, Any]:
    sanitized: dict[str, Any] = {}
    extra = tuple(extra_secrets)
    for key, value in data.items():
        if key.strip().lower() in _SENSITIVE_KEY_NAMES:
            sanitized[key] = "[REDACTED]"
        elif isinstance(value, dict):
            sanitized[key] = redact_mapping(value, extra)
        elif isinstance(value, list):
            sanitized[key] = [
                redact_mapping(item, extra)
                if isinstance(item, dict)
                else (redact_text(item, extra_secrets=extra) if isinstance(item, str) else item)
                for item in value
            ]
        elif isinstance(value, str):
            sanitized[key] = redact_text(value, extra_secrets=extra)
        else:
            sanitized[key] = value
    return sanitized
