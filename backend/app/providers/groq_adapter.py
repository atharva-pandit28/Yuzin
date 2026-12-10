from __future__ import annotations

import json
import random
import threading
import time
from typing import Any, Callable, Iterator

try:
    import httpx
except ImportError:  # pragma: no cover - optional when running stdlib-only suites
    httpx = None  # type: ignore[assignment]

from app.core.config import BackendSettings
from app.providers.base import (
    AiProviderAdapter,
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    NormalizedProviderUsage,
    NormalizedStreamChunk,
    ProviderAdapterError,
    ProviderCapabilities,
    ProviderRuntimeState,
    ProviderRuntimeStatus,
)
from app.security.redaction import redact_text
from app.services.prompt_builder import AssembledPrompt, DefaultPromptBuilder


_GROQ_MODELS_CONTEXT_LIMITS: dict[str, int] = {
    "llama-3.3-70b-versatile": 131_072,
    "llama-3.1-8b-instant": 131_072,
}


def _extract_non_negative_int(raw: Any) -> int | None:
    if isinstance(raw, bool) or not isinstance(raw, int) or raw < 0:
        return None
    return raw


def _parse_usage_dict(raw_usage: Any) -> NormalizedProviderUsage:
    if not isinstance(raw_usage, dict):
        return NormalizedProviderUsage(tokens_reported_by_provider=False)
    prompt_tokens = _extract_non_negative_int(raw_usage.get("prompt_tokens"))
    completion_tokens = _extract_non_negative_int(raw_usage.get("completion_tokens"))
    total_tokens = _extract_non_negative_int(raw_usage.get("total_tokens"))
    if total_tokens is None and prompt_tokens is not None and completion_tokens is not None:
        total_tokens = prompt_tokens + completion_tokens
    reported = (
        prompt_tokens is not None
        or completion_tokens is not None
        or total_tokens is not None
    )
    return NormalizedProviderUsage(
        prompt_tokens=prompt_tokens,
        completion_tokens=completion_tokens,
        total_tokens=total_tokens,
        tokens_reported_by_provider=reported,
    )


def _parse_retry_after_seconds(raw_header: str | None) -> int | None:
    if not raw_header or not raw_header.strip():
        return None
    text = raw_header.strip()
    try:
        parsed = float(text)
        if parsed > 0:
            return max(1, int(round(parsed)))
    except ValueError:
        return None
    return None


class GroqProviderAdapter(AiProviderAdapter):
    """
    Production Phase 30 Groq OpenAI-compatible Chat Completions adapter.
    - Uses server-side GROQ_API_KEY exclusively
    - Enforces timeouts, bounded exponential backoff + jitter retries, Retry-After, cancellation
    - Supports both non-streaming JSON generation and real incremental SSE streaming
    - Never probes paid inference endpoints during readiness checks
    """

    handles_own_retries: bool = True

    def __init__(
        self,
        settings: BackendSettings,
        *,
        transport: httpx.BaseTransport | None = None,
        prompt_builder: DefaultPromptBuilder | None = None,
        sleep_fn: Callable[[float], None] | None = None,
        jitter_fn: Callable[[float, float], float] | None = None,
        clock_fn: Callable[[], float] | None = None,
    ) -> None:
        self._settings = settings
        self._transport = transport
        self._prompt_builder = prompt_builder or DefaultPromptBuilder()
        self._sleep_fn = sleep_fn
        self._jitter_fn = jitter_fn or random.uniform
        self._clock = clock_fn or time.monotonic
        self._client_lock = threading.Lock()
        self._client: httpx.Client | None = None
        self._state_lock = threading.Lock()
        self._last_state: str | None = None
        self._last_reason: str = ""
        self._last_error_code: str | None = None
        self._cooldown_until_mono: float | None = None
        self._cooldown_until_epoch_ms: int | None = None

        max_ctx = _GROQ_MODELS_CONTEXT_LIMITS.get(settings.groq_default_model, 131_072)
        self._caps = ProviderCapabilities(
            provider_id="groq",
            display_name="Groq Inference",
            supports_text_generation=True,
            supports_streaming=True,
            supports_tool_calling=True,
            supports_structured_output=True,
            supports_usage_reporting=True,
            max_context_window=max_ctx,
            default_model_id=settings.groq_default_model,
            supported_models=settings.groq_allowed_models,
        )

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def close(self) -> None:
        with self._client_lock:
            if self._client is not None:
                self._client.close()
                self._client = None

    def _get_client(self) -> httpx.Client:
        if httpx is None:
            raise ProviderAdapterError(
                code="PROVIDER_HTTP_CLIENT_UNAVAILABLE",
                message="httpx dependency is not installed in this Python runtime.",
                http_status=503,
                retryable=False,
                failure_category="dependency_missing",
            )
        with self._client_lock:
            if self._client is None:
                timeout = httpx.Timeout(
                    timeout=self._settings.groq_timeout_seconds,
                    connect=self._settings.groq_connect_timeout_seconds,
                )
                kwargs: dict[str, Any] = {
                    "base_url": self._settings.groq_base_url,
                    "timeout": timeout,
                }
                if self._transport is not None:
                    kwargs["transport"] = self._transport
                self._client = httpx.Client(**kwargs)
            return self._client

    def _attempt_timeout(self, deadline_mono: float) -> httpx.Timeout:
        remaining = max(0.05, deadline_mono - self._clock())
        read_timeout = min(self._settings.groq_timeout_seconds, remaining)
        connect_timeout = min(self._settings.groq_connect_timeout_seconds, read_timeout)
        return httpx.Timeout(timeout=read_timeout, connect=connect_timeout)

    def is_configured(self) -> tuple[bool, str]:
        if httpx is None:
            return False, "httpx_not_installed"
        if not self._settings.groq_enabled:
            return False, "groq_disabled_by_config"
        if not self._settings.groq_api_key.strip():
            return False, "missing_groq_api_key"
        issues = self._settings.groq_config_issues()
        if issues:
            return False, issues[0]
        return True, f"configured:{self._settings.groq_default_model}"

    def runtime_status(self) -> ProviderRuntimeStatus:
        configured, reason = self.is_configured()
        if not configured:
            return ProviderRuntimeStatus(
                configured=False,
                state=ProviderRuntimeState.NOT_CONFIGURED,
                reason=reason,
            )
        with self._state_lock:
            if self._last_state is None:
                return ProviderRuntimeStatus(
                    configured=True,
                    state=ProviderRuntimeState.CONFIGURED,
                    reason=reason,
                )
            if (
                self._last_state in {ProviderRuntimeState.RATE_LIMITED, ProviderRuntimeState.TEMPORARILY_UNAVAILABLE}
                and self._cooldown_until_mono is not None
                and self._clock() >= self._cooldown_until_mono
            ):
                self._last_state = None
                self._last_reason = reason
                self._last_error_code = None
                self._cooldown_until_mono = None
                self._cooldown_until_epoch_ms = None
                return ProviderRuntimeStatus(
                    configured=True,
                    state=ProviderRuntimeState.CONFIGURED,
                    reason="cooldown_elapsed",
                )
            return ProviderRuntimeStatus(
                configured=True,
                state=self._last_state,
                reason=self._last_reason or reason,
                last_error_code=self._last_error_code,
                cooldown_until_ms=self._cooldown_until_epoch_ms,
            )

    def _mark_available(self, model_id: str) -> None:
        with self._state_lock:
            self._last_state = ProviderRuntimeState.AVAILABLE
            self._last_reason = f"last_request_succeeded:{model_id}"
            self._last_error_code = None
            self._cooldown_until_mono = None
            self._cooldown_until_epoch_ms = None

    def _mark_failure(
        self,
        *,
        state: str,
        reason: str,
        error_code: str,
        cooldown_seconds: float | None = None,
    ) -> None:
        with self._state_lock:
            self._last_state = state
            self._last_reason = reason
            self._last_error_code = error_code
            if cooldown_seconds is not None and cooldown_seconds > 0:
                self._cooldown_until_mono = self._clock() + cooldown_seconds
                self._cooldown_until_epoch_ms = int((time.time() + cooldown_seconds) * 1000)
            else:
                self._cooldown_until_mono = None
                self._cooldown_until_epoch_ms = None

    def _scrub(self, text: str) -> str:
        secrets = (self._settings.groq_api_key,) if self._settings.groq_api_key else ()
        return redact_text(text, max_length=240, extra_secrets=secrets)

    def _resolve_model(self, request: NormalizedProviderRequest) -> str:
        model_id = (request.model_id or self._settings.groq_default_model).strip()
        if not model_id:
            raise ProviderAdapterError(
                code="INVALID_MODEL",
                safe_message="No Groq model ID was specified.",
                http_status=400,
                retryable=False,
                category="invalid_request",
            )
        allowed = self._settings.groq_allowed_models
        if allowed and model_id not in allowed:
            raise ProviderAdapterError(
                code="INVALID_MODEL",
                safe_message=f"Model '{model_id}' is not in Groq's allowed model list.",
                http_status=400,
                retryable=False,
                category="invalid_request",
            )
        return model_id

    def _prepare_prompt(self, request: NormalizedProviderRequest) -> AssembledPrompt:
        if isinstance(request.assembled_prompt, AssembledPrompt):
            return request.assembled_prompt
        return self._prompt_builder.build(
            message=request.message,
            history=request.history,
            limits=request.limits,
        )

    def _build_payload(
        self,
        request: NormalizedProviderRequest,
        model_id: str,
        assembled: AssembledPrompt,
        *,
        stream: bool,
    ) -> dict[str, Any]:
        max_output_tokens = min(
            assembled.max_output_tokens,
            self._settings.groq_default_max_output_tokens,
            32_768,
        )
        payload: dict[str, Any] = {
            "model": model_id,
            "messages": assembled.to_openai_messages(),
            "temperature": self._settings.groq_default_temperature,
            "max_tokens": max(32, max_output_tokens),
            "stream": stream,
        }
        if stream:
            payload["stream_options"] = {"include_usage": True}
        return payload

    def _build_headers(self, request: NormalizedProviderRequest, *, stream: bool) -> dict[str, str]:
        return {
            "Authorization": f"Bearer {self._settings.groq_api_key}",
            "Content-Type": "application/json",
            "Accept": "text/event-stream" if stream else "application/json",
            "X-Client-Request-Id": request.request_id,
        }

    def _check_cancelled(self, request: NormalizedProviderRequest) -> None:
        if request.cancel_event is not None and request.cancel_event.is_set():
            raise ProviderAdapterError(
                code="REQUEST_CANCELLED",
                safe_message="AI generation request was cancelled.",
                http_status=499,
                retryable=False,
                category="cancelled",
            )

    def _wait_for_retry(self, request: NormalizedProviderRequest, delay_seconds: float) -> None:
        self._check_cancelled(request)
        if delay_seconds <= 0:
            return
        if self._sleep_fn is not None:
            self._sleep_fn(delay_seconds)
        elif request.cancel_event is not None:
            if request.cancel_event.wait(timeout=delay_seconds):
                raise ProviderAdapterError(
                    code="REQUEST_CANCELLED",
                    safe_message="AI generation request was cancelled.",
                    http_status=499,
                    retryable=False,
                    category="cancelled",
                )
        else:
            time.sleep(delay_seconds)
        self._check_cancelled(request)

    def _compute_backoff(self, attempt: int) -> float:
        base = self._settings.groq_retry_backoff_base_seconds * (2 ** max(0, attempt - 1))
        capped = min(base, self._settings.groq_retry_max_wait_seconds)
        jitter = self._jitter_fn(0.85, 1.15)
        return max(0.0, min(capped * jitter, self._settings.groq_retry_max_wait_seconds))

    def _map_http_error(self, status_code: int, raw_body: bytes, headers: httpx.Headers) -> ProviderAdapterError:
        upstream_msg = ""
        try:
            parsed = json.loads(raw_body.decode("utf-8", errors="replace"))
            if isinstance(parsed, dict) and isinstance(parsed.get("error"), dict):
                raw_msg = parsed["error"].get("message")
                if isinstance(raw_msg, str):
                    upstream_msg = self._scrub(raw_msg)
        except (ValueError, UnicodeDecodeError):
            upstream_msg = ""

        retry_after = _parse_retry_after_seconds(headers.get("retry-after"))

        if status_code in {401, 403}:
            self._mark_failure(
                state=ProviderRuntimeState.AUTHENTICATION_FAILED,
                reason=f"upstream_auth_http_{status_code}",
                error_code="PROVIDER_AUTHENTICATION_FAILED",
            )
            return ProviderAdapterError(
                code="PROVIDER_AUTHENTICATION_FAILED",
                safe_message="Upstream AI provider authentication failed.",
                http_status=502,
                retryable=False,
                category="provider_auth_error",
            )

        if status_code in {429, 498}:
            hdrs = {"Retry-After": str(retry_after)} if retry_after is not None else {}
            self._mark_failure(
                state=ProviderRuntimeState.RATE_LIMITED,
                reason=f"upstream_rate_limited_http_{status_code}",
                error_code="PROVIDER_RATE_LIMITED",
                cooldown_seconds=float(retry_after or 5),
            )
            return ProviderAdapterError(
                code="PROVIDER_RATE_LIMITED",
                safe_message="AI provider rate limit exceeded. Please retry shortly.",
                http_status=429,
                retryable=True,
                category="upstream_rate_limited",
                headers=hdrs,
            )

        if status_code == 413:
            return ProviderAdapterError(
                code="CONTEXT_LIMIT_EXCEEDED",
                safe_message="Conversation context exceeds Groq provider input size limits.",
                http_status=413,
                retryable=False,
                category="context_too_large",
            )

        if status_code in {400, 404, 422}:
            detail = upstream_msg or f"Groq rejected request with status {status_code}."
            return ProviderAdapterError(
                code="PROVIDER_BAD_REQUEST",
                safe_message=detail,
                http_status=400,
                retryable=False,
                category="upstream_4xx",
            )

        if status_code >= 500:
            self._mark_failure(
                state=ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
                reason=f"upstream_http_{status_code}",
                error_code="PROVIDER_UNAVAILABLE",
                cooldown_seconds=15.0,
            )
            return ProviderAdapterError(
                code="PROVIDER_UNAVAILABLE",
                safe_message=f"Groq service is temporarily unavailable (HTTP {status_code}).",
                http_status=503,
                retryable=True,
                category="upstream_5xx",
            )

        return ProviderAdapterError(
            code="PROVIDER_UNAVAILABLE",
            safe_message=f"Unexpected response status {status_code} from Groq.",
            http_status=502,
            retryable=False,
            category="provider_error",
        )

    def _map_transport_error(self, exc: Exception) -> ProviderAdapterError:
        if isinstance(exc, httpx.TimeoutException):
            self._mark_failure(
                state=ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
                reason="upstream_timeout",
                error_code="PROVIDER_TIMEOUT",
                cooldown_seconds=10.0,
            )
            return ProviderAdapterError(
                code="PROVIDER_TIMEOUT",
                safe_message="Groq request timed out.",
                http_status=504,
                retryable=True,
                category="upstream_timeout",
            )
        self._mark_failure(
            state=ProviderRuntimeState.TEMPORARILY_UNAVAILABLE,
            reason=f"network_{type(exc).__name__}",
            error_code="PROVIDER_CONNECTION_ERROR",
            cooldown_seconds=10.0,
        )
        return ProviderAdapterError(
            code="PROVIDER_CONNECTION_ERROR",
            safe_message=f"Could not connect to Groq API ({type(exc).__name__}).",
            http_status=503,
            retryable=True,
            category="upstream_network",
        )

    def _assert_configured_or_raise(self) -> None:
        configured, reason = self.is_configured()
        if not configured:
            raise ProviderAdapterError(
                code="PROVIDER_NOT_CONFIGURED",
                safe_message=f"Provider 'groq' is not configured: {reason}",
                http_status=503,
                retryable=False,
                category="not_configured",
            )

    def _retry_delay_if_allowed(
        self,
        err: ProviderAdapterError,
        attempt: int,
        max_attempts: int,
        deadline_mono: float,
    ) -> float | None:
        if not err.retryable or attempt >= max_attempts:
            return None
        remaining = deadline_mono - self._clock()
        if remaining <= 0.05:
            return None

        retry_after_raw = err.headers.get("Retry-After")
        if retry_after_raw is not None:
            try:
                requested_wait = float(retry_after_raw)
            except ValueError:
                requested_wait = 0.0
            if requested_wait > self._settings.groq_retry_max_wait_seconds or requested_wait >= remaining:
                # Fail fast rather than blocking thread for overly long Retry-After windows
                return None
            return max(0.0, requested_wait)

        delay = self._compute_backoff(attempt)
        if delay >= remaining:
            return None
        return delay

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        self._assert_configured_or_raise()
        self._check_cancelled(request)
        model_id = self._resolve_model(request)
        assembled = self._prepare_prompt(request)
        payload = self._build_payload(request, model_id, assembled, stream=False)
        headers = self._build_headers(request, stream=False)

        client = self._get_client()
        max_attempts = 1 + max(0, min(self._settings.groq_max_retries, 2))
        started_mono = self._clock()
        deadline_mono = started_mono + self._settings.groq_timeout_seconds

        last_err: ProviderAdapterError | None = None
        for attempt in range(1, max_attempts + 1):
            self._check_cancelled(request)
            try:
                resp = client.post(
                    "/chat/completions",
                    headers=headers,
                    json=payload,
                    timeout=self._attempt_timeout(deadline_mono),
                )
            except httpx.HTTPError as exc:
                last_err = self._map_transport_error(exc)
                delay = self._retry_delay_if_allowed(last_err, attempt, max_attempts, deadline_mono)
                if delay is None:
                    raise last_err from exc
                self._wait_for_retry(request, delay)
                continue

            if resp.status_code >= 400:
                last_err = self._map_http_error(resp.status_code, resp.content, resp.headers)
                delay = self._retry_delay_if_allowed(last_err, attempt, max_attempts, deadline_mono)
                if delay is None:
                    raise last_err
                self._wait_for_retry(request, delay)
                continue

            parsed = self._parse_non_streaming_response(
                resp.content,
                default_model=model_id,
                latency_ms=max(1, int((self._clock() - started_mono) * 1000)),
            )
            self._mark_available(parsed.model_id)
            return parsed

        raise last_err or ProviderAdapterError(
            code="PROVIDER_UNAVAILABLE",
            safe_message="Groq generation failed after retries.",
            http_status=503,
            retryable=True,
            category="provider_error",
        )

    def _parse_non_streaming_response(
        self,
        raw_content: bytes,
        *,
        default_model: str,
        latency_ms: int,
    ) -> NormalizedProviderResponse:
        try:
            data = json.loads(raw_content.decode("utf-8"))
        except (ValueError, UnicodeDecodeError) as exc:
            raise ProviderAdapterError(
                code="MALFORMED_PROVIDER_RESPONSE",
                safe_message="Groq returned malformed JSON response.",
                http_status=502,
                retryable=False,
                category="malformed_response",
            ) from exc

        if not isinstance(data, dict):
            raise ProviderAdapterError(
                code="MALFORMED_PROVIDER_RESPONSE",
                safe_message="Groq response payload must be a JSON object.",
                http_status=502,
                retryable=False,
                category="malformed_response",
            )

        choices = data.get("choices")
        if not isinstance(choices, list) or not choices or not isinstance(choices[0], dict):
            raise ProviderAdapterError(
                code="MALFORMED_PROVIDER_RESPONSE",
                safe_message="Groq response is missing completion choices.",
                http_status=502,
                retryable=False,
                category="malformed_response",
            )

        choice0 = choices[0]
        message_obj = choice0.get("message")
        if not isinstance(message_obj, dict):
            raise ProviderAdapterError(
                code="MALFORMED_PROVIDER_RESPONSE",
                safe_message="Groq response choice is missing assistant message object.",
                http_status=502,
                retryable=False,
                category="malformed_response",
            )

        content = message_obj.get("content")
        if not isinstance(content, str) or not content.strip():
            raise ProviderAdapterError(
                code="EMPTY_PROVIDER_RESPONSE",
                safe_message="Groq returned an empty response.",
                http_status=502,
                retryable=False,
                category="empty_response",
            )

        finish_reason = str(choice0.get("finish_reason") or "stop").strip() or "stop"
        model_used = str(data.get("model") or default_model).strip() or default_model
        x_groq = data.get("x_groq") if isinstance(data.get("x_groq"), dict) else {}
        usage_raw = data.get("usage") if data.get("usage") is not None else x_groq.get("usage")
        usage = _parse_usage_dict(usage_raw)
        provider_req_id = x_groq.get("id") if isinstance(x_groq.get("id"), str) else None

        return NormalizedProviderResponse(
            content=content,
            provider_id="groq",
            model_id=model_used,
            finish_reason=finish_reason,
            usage=usage,
            latency_ms=latency_ms,
            provider_request_id=provider_req_id,
        )

    def stream(self, request: NormalizedProviderRequest) -> Iterator[NormalizedStreamChunk]:
        self._assert_configured_or_raise()
        self._check_cancelled(request)
        model_id = self._resolve_model(request)
        assembled = self._prepare_prompt(request)
        payload = self._build_payload(request, model_id, assembled, stream=True)
        headers = self._build_headers(request, stream=True)

        client = self._get_client()
        max_attempts = 1 + max(0, min(self._settings.groq_max_retries, 2))
        deadline_mono = self._clock() + self._settings.groq_timeout_seconds

        # Connect and handle pre-stream errors (with bounded retry BEFORE yielding deltas)
        stream_ctx = None
        response: httpx.Response | None = None
        last_err: ProviderAdapterError | None = None

        for attempt in range(1, max_attempts + 1):
            self._check_cancelled(request)
            ctx = client.stream(
                "POST",
                "/chat/completions",
                headers=headers,
                json=payload,
                timeout=self._attempt_timeout(deadline_mono),
            )
            try:
                resp = ctx.__enter__()
            except httpx.HTTPError as exc:
                last_err = self._map_transport_error(exc)
                delay = self._retry_delay_if_allowed(last_err, attempt, max_attempts, deadline_mono)
                if delay is None:
                    raise last_err from exc
                self._wait_for_retry(request, delay)
                continue

            if resp.status_code >= 400:
                try:
                    raw_err = resp.read()
                    err_headers = resp.headers
                finally:
                    ctx.__exit__(None, None, None)
                last_err = self._map_http_error(resp.status_code, raw_err, err_headers)
                delay = self._retry_delay_if_allowed(last_err, attempt, max_attempts, deadline_mono)
                if delay is None:
                    raise last_err
                self._wait_for_retry(request, delay)
                continue

            stream_ctx = ctx
            response = resp
            break

        if stream_ctx is None or response is None:
            raise last_err or ProviderAdapterError(
                code="PROVIDER_UNAVAILABLE",
                safe_message="Groq streaming request failed.",
                http_status=503,
                retryable=True,
                category="provider_error",
            )

        def _iterate_sse() -> Iterator[NormalizedStreamChunk]:
            saw_done = False
            saw_finish_reason: str | None = None
            has_text = False
            active_model = model_id
            latest_usage: NormalizedProviderUsage | None = None
            try:
                for raw_line in response.iter_lines():
                    self._check_cancelled(request)
                    line = raw_line.strip()
                    if not line or line.startswith(":"):
                        continue
                    if not line.startswith("data:"):
                        continue
                    data_str = line[5:].strip()
                    if data_str == "[DONE]":
                        saw_done = True
                        break
                    try:
                        event_obj = json.loads(data_str)
                    except ValueError as exc:
                        raise ProviderAdapterError(
                            code="MALFORMED_PROVIDER_RESPONSE",
                            safe_message="Groq returned malformed JSON inside SSE stream.",
                            http_status=502,
                            retryable=False,
                            category="malformed_response",
                        ) from exc
                    if not isinstance(event_obj, dict):
                        raise ProviderAdapterError(
                            code="MALFORMED_PROVIDER_RESPONSE",
                            safe_message="Groq SSE event payload must be a JSON object.",
                            http_status=502,
                            retryable=False,
                            category="malformed_response",
                        )

                    if isinstance(event_obj.get("error"), dict):
                        msg = self._scrub(str(event_obj["error"].get("message") or "Upstream SSE error"))
                        raise ProviderAdapterError(
                            code="PROVIDER_STREAM_ERROR",
                            safe_message=msg,
                            http_status=502,
                            retryable=False,
                            category="provider_error",
                        )

                    chunk_model = event_obj.get("model")
                    if isinstance(chunk_model, str) and chunk_model.strip():
                        active_model = chunk_model.strip()

                    x_groq = event_obj.get("x_groq") if isinstance(event_obj.get("x_groq"), dict) else {}
                    raw_usage = event_obj.get("usage") if event_obj.get("usage") is not None else x_groq.get("usage")
                    if raw_usage is not None:
                        latest_usage = _parse_usage_dict(raw_usage)

                    choices = event_obj.get("choices")
                    delta_text = ""
                    if isinstance(choices, list) and choices and isinstance(choices[0], dict):
                        choice0 = choices[0]
                        fr = choice0.get("finish_reason")
                        if isinstance(fr, str) and fr.strip():
                            saw_finish_reason = fr.strip()
                        delta_obj = choice0.get("delta")
                        if isinstance(delta_obj, dict) and isinstance(delta_obj.get("content"), str):
                            delta_text = delta_obj["content"]

                    if delta_text:
                        has_text = True
                        yield NormalizedStreamChunk(
                            delta_text=delta_text,
                            model_id=active_model,
                            is_final=False,
                        )
            except httpx.HTTPError as exc:
                mapped = self._map_transport_error(exc)
                raise mapped from exc
            finally:
                stream_ctx.__exit__(None, None, None)

            self._check_cancelled(request)

            if not saw_done and saw_finish_reason is None:
                raise ProviderAdapterError(
                    code="INCOMPLETE_PROVIDER_STREAM",
                    safe_message="Groq SSE stream disconnected before completion.",
                    http_status=502,
                    retryable=False,
                    category="incomplete_stream",
                )

            if not has_text:
                raise ProviderAdapterError(
                    code="EMPTY_PROVIDER_RESPONSE",
                    safe_message="Groq SSE stream completed with empty output.",
                    http_status=502,
                    retryable=False,
                    category="empty_response",
                )

            self._mark_available(active_model)
            yield NormalizedStreamChunk(
                delta_text="",
                model_id=active_model,
                is_final=True,
                finish_reason=saw_finish_reason or "stop",
                usage=latest_usage or NormalizedProviderUsage(tokens_reported_by_provider=False),
            )

        return _iterate_sse()
