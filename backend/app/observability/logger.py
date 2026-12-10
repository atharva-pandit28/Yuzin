from __future__ import annotations

from dataclasses import dataclass, field
import hashlib
import json
import logging
import threading
import time
from typing import Any, Callable, Iterable

from app.security.redaction import redact_mapping, redact_text


def pseudonymous_uid_hash(uid: str | None) -> str:
    if not uid:
        return "anonymous"
    return hashlib.sha256(uid.encode("utf-8")).hexdigest()[:12]


@dataclass
class StructuredEvent:
    timestamp_ms: int
    level: str
    event: str
    request_id: str
    fields: dict[str, Any] = field(default_factory=dict)

    def to_json(self) -> str:
        payload = {
            "ts_ms": self.timestamp_ms,
            "level": self.level,
            "event": self.event,
            "request_id": self.request_id,
            **self.fields,
        }
        return json.dumps(payload, separators=(",", ":"), sort_keys=True)


class StructuredLogger:
    """
    Privacy-preserving structured logger.
    Automatically redacts secrets, tokens, emails, and private prompts by default.
    """

    def __init__(
        self,
        logger_name: str = "yuzin.backend",
        extra_secrets: Iterable[str] = (),
        clock_ms: Callable[[], int] | None = None,
        keep_memory_buffer: bool = True,
        log_private_content: bool = False,
    ) -> None:
        self._logger = logging.getLogger(logger_name)
        self._extra_secrets = tuple(extra_secrets)
        self._clock_ms = clock_ms or (lambda: int(time.time() * 1000))
        self._lock = threading.Lock()
        self._buffer: list[StructuredEvent] = []
        self._keep_buffer = keep_memory_buffer
        self._log_private_content = False if not log_private_content else False

    def log(
        self,
        level: str,
        event: str,
        request_id: str,
        **fields: Any,
    ) -> StructuredEvent:
        clean_fields = redact_mapping(dict(fields), self._extra_secrets)
        record = StructuredEvent(
            timestamp_ms=self._clock_ms(),
            level=level.upper(),
            event=redact_text(event, max_length=120, extra_secrets=self._extra_secrets),
            request_id=request_id or "none",
            fields=clean_fields,
        )
        if self._keep_buffer:
            with self._lock:
                self._buffer.append(record)
                if len(self._buffer) > 500:
                    del self._buffer[: len(self._buffer) - 500]
        py_level = getattr(logging, record.level, logging.INFO)
        self._logger.log(py_level, record.to_json())
        return record

    def recent_events(self) -> list[StructuredEvent]:
        with self._lock:
            return list(self._buffer)
