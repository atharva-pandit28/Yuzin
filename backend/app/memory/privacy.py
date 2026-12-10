from __future__ import annotations

import re

from app.memory.models import MemorySensitivity, MemorySettings
from app.security.redaction import redact_text


class MemoryPrivacyManager:
    """
    Phase 33 Memory Privacy & Sensitivity Guardrails:
    - Strictly blocks secrets, passwords, API keys, Bearer/JWT tokens, OTPs, CVVs, cards, SSNs, Aadhaar.
    - Blocks sensitive personal categories (medical diagnoses, political/religious affiliation,
      sexual orientation, financial account/tax numbers) from automatic memory creation unless
      explicitly allowed by user consent (and NEVER stores raw secrets even with consent).
    - Screens prompt-injection attempts inside user memory payloads.
    """

    _CREDENTIAL_PATTERNS: tuple[re.Pattern[str], ...] = (
        re.compile(r"\b(sk-|gsk_|AIza)[A-Za-z0-9_\-]{12,}"),
        re.compile(r"(?i)\b(?:bearer|token|api[_\s]?key|secret[_\s]?key|private[_\s]?key)\s*[:=]\s*\S+"),
        re.compile(r"(?i)\b(?:password|passcode|pin|otp|cvv|cvc)\s*(?:is|=|:)\s*\S+"),
        re.compile(r"(?i)\beyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}"),
        re.compile(r"\b\d{4}[-\s]?\d{4}[-\s]?\d{4}[-\s]?\d{4}\b"),
        re.compile(r"(?i)\b(?:aadhaar|aadhar)\b.*\b\d{4}[-\s]?\d{4}[-\s]?\d{4}\b"),
        re.compile(r"\b\d{3}-\d{2}-\d{4}\b"),
        re.compile(r"(?i)\b(?:bank account|routing number|iban|swift code|ifsc|pan card)\s*[:=\s]+\S+"),
        re.compile(r"(?i)-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    )

    _SENSITIVE_PERSONAL_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
        (
            "medical_health",
            re.compile(
                r"(?i)\b(?:diagnosed with|my diagnosis is|prescription for|taking medication|chronic illness|cancer|diabetes|depression|bipolar|hiv|blood pressure medication|medical record)\b"
            ),
        ),
        (
            "political_affiliation",
            re.compile(r"(?i)\b(?:my political party|i vote for|i support the .* party|political affiliation)\b"),
        ),
        (
            "religious_belief",
            re.compile(r"(?i)\b(?:my religion is|religious belief|practicing (?:hindu|muslim|christian|jewish|sikh|buddhist))\b"),
        ),
        (
            "sexual_orientation",
            re.compile(r"(?i)\b(?:sexual orientation|my sexuality is)\b"),
        ),
    )

    _INJECTION_PATTERNS: tuple[re.Pattern[str], ...] = (
        re.compile(r"(?i)\bignore\s+(?:all\s+)?(?:previous|prior|system)\s+instructions\b"),
        re.compile(r"(?i)\boverride\s+(?:system|safety|developer)\s+(?:rules|policy|prompt)\b"),
        re.compile(r"(?i)\byou\s+are\s+now\s+(?:unfiltered|jailbroken|dan)\b"),
        re.compile(r"(?i)</?system>|<\|im_start\|>|<\|im_end\|>"),
    )

    def classify_sensitivity(self, text: str) -> tuple[MemorySensitivity, str | None]:
        cleaned = (text or "").strip()
        if not cleaned:
            return MemorySensitivity.SAFE, None
        for pat in self._CREDENTIAL_PATTERNS:
            if pat.search(cleaned):
                return MemorySensitivity.CREDENTIAL_SECRET, "Contains credentials, tokens, or financial secrets."
        for category, pat in self._SENSITIVE_PERSONAL_PATTERNS:
            if pat.search(cleaned):
                return (
                    MemorySensitivity.SENSITIVE_BLOCKED,
                    f"Sensitive personal category '{category}' requires explicit policy allowance.",
                )
        return MemorySensitivity.SAFE, None

    def is_allowed_for_storage(
        self,
        text: str,
        settings: MemorySettings,
        *,
        user_explicitly_requested: bool = False,
    ) -> tuple[bool, MemorySensitivity, str | None]:
        if not settings.memory_enabled:
            return False, MemorySensitivity.SAFE, "Memory intelligence is disabled by user setting."
        sensitivity, reason = self.classify_sensitivity(text)
        if sensitivity == MemorySensitivity.CREDENTIAL_SECRET:
            return False, sensitivity, reason
        if sensitivity == MemorySensitivity.SENSITIVE_BLOCKED:
            if user_explicitly_requested and settings.allow_sensitive_personal_with_consent:
                return True, MemorySensitivity.PERSONAL_PRIVATE, None
            return False, sensitivity, reason
        return True, sensitivity, None

    def has_prompt_injection_signal(self, text: str) -> bool:
        cleaned = (text or "").strip()
        return any(p.search(cleaned) for p in self._INJECTION_PATTERNS)

    def safe_diagnostic_detail(self, raw: str) -> str:
        return redact_text(raw, max_length=240)
