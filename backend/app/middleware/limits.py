from __future__ import annotations

import json
from typing import Any

from app.core.errors import BadRequestError, PayloadTooLargeError


def parse_and_validate_json_body(raw_body: bytes, max_body_bytes: int) -> dict[str, Any]:
    if len(raw_body) > max_body_bytes:
        raise PayloadTooLargeError(
            f"Request payload ({len(raw_body)} bytes) exceeds limit of {max_body_bytes} bytes."
        )
    if not raw_body.strip():
        raise BadRequestError("EMPTY_REQUEST_BODY", "Request body must not be empty.")
    try:
        decoded = raw_body.decode("utf-8")
        parsed = json.loads(decoded)
    except UnicodeDecodeError as exc:
        raise BadRequestError("INVALID_ENCODING", "Request body must be valid UTF-8.") from exc
    except json.JSONDecodeError as exc:
        raise BadRequestError("INVALID_JSON", "Malformed JSON request body.") from exc
    if not isinstance(parsed, dict):
        raise BadRequestError("INVALID_REQUEST_BODY", "Request JSON root must be an object.")
    return parsed


def validate_transport_security(
    scheme: str,
    forwarded_proto: str | None,
    require_https: bool,
    trust_proxy_headers: bool,
) -> bool:
    if not require_https:
        return True
    effective_scheme = (
        forwarded_proto.split(",")[0].strip().lower()
        if trust_proxy_headers and forwarded_proto
        else scheme.strip().lower()
    )
    return effective_scheme == "https"
