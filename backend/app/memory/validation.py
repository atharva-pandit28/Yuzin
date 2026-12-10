from __future__ import annotations

import re

from app.memory.models import MemoryQuotaLimits, MemorySensitivity, MemorySettings
from app.memory.privacy import MemoryPrivacyManager


class MemoryValidationService:
    """Validates candidate memory content against noise, length, injection, and privacy policies."""

    _TRANSIENT_CHATTER: tuple[str, ...] = (
        "exhausted today",
        "feeling tired",
        "so tired",
        "rough day",
        "just chilling",
        "good morning",
        "good night",
        "how are you",
        "thanks",
        "thank you",
        "ok",
        "okay",
        "lol",
    )

    _GENERIC_NOISE = frozenset(
        {
            "it",
            "this",
            "that",
            "something",
            "stuff",
            "now",
            "here",
            "yes",
            "no",
            "ok",
            "okay",
            "sure",
            "fine",
            "cool",
            "thanks",
            "hello",
            "hi",
            "hey",
        }
    )

    def __init__(self, privacy_manager: MemoryPrivacyManager | None = None) -> None:
        self._privacy = privacy_manager or MemoryPrivacyManager()

    def validate_text(
        self,
        text: str,
        settings: MemorySettings,
        limits: MemoryQuotaLimits,
        *,
        user_explicitly_requested: bool = False,
    ) -> tuple[bool, str, MemorySensitivity, str | None]:
        cleaned = re.sub(r"\s+", " ", (text or "").strip())
        if len(cleaned) < 4:
            return False, cleaned, MemorySensitivity.SAFE, "too_short"
        if cleaned.lower() in self._GENERIC_NOISE:
            return False, cleaned, MemorySensitivity.SAFE, "generic_noise"
        if not user_explicitly_requested and any(t in cleaned.lower() for t in self._TRANSIENT_CHATTER):
            return False, cleaned, MemorySensitivity.SAFE, "transient_chatter"
        if len(cleaned) > limits.max_content_chars:
            cleaned = cleaned[: limits.max_content_chars].rstrip()
        allowed, sensitivity, reject_reason = self._privacy.is_allowed_for_storage(
            cleaned,
            settings,
            user_explicitly_requested=user_explicitly_requested,
        )
        if not allowed:
            return False, cleaned, sensitivity, reject_reason or "rejected_by_privacy_policy"
        return True, cleaned, sensitivity, None
