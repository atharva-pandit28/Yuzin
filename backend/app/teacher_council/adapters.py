from __future__ import annotations

from abc import ABC, abstractmethod
import json
import threading
import time
from typing import Any, Callable
import urllib.error
import urllib.request
from urllib.parse import urlsplit

from app.core.config import BackendSettings
from app.providers.base import (
    AiProviderAdapter,
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    NormalizedProviderUsage,
    ProviderAdapterError,
    ProviderCapabilities,
    ProviderDeploymentRole,
    ProviderRuntimeState,
    ProviderRuntimeStatus,
)
from app.security.redaction import redact_text
from app.teacher_council.models import (
    TeacherCapabilitySpec,
    TeacherProviderCallRequest,
    TeacherResponse,
)

# Transport signature: (url, headers, payload_dict, timeout_seconds) -> (status_code, response_body_dict, response_headers)
JsonHttpTransport = Callable[
    [str, dict[str, str], dict[str, Any], float],
    tuple[int, dict[str, Any], dict[str, str]],
]


def _default_json_http_transport(
    url: str,
    headers: dict[str, str],
    payload: dict[str, Any],
    timeout_seconds: float,
) -> tuple[int, dict[str, Any], dict[str, str]]:
    parsed_url = urlsplit(url)
    scheme = (parsed_url.scheme or "").lower()
    host = (parsed_url.hostname or "").lower()
    if not host or parsed_url.username or parsed_url.password:
        raise ProviderAdapterError(
            "TEACHER_INVALID_URL",
            "Teacher endpoint URL must have a valid host without embedded credentials.",
            http_status=400,
            retryable=False,
            category="config",
        )
    if host.startswith("169.254.") or host in {"metadata.google.internal", "0.0.0.0"}:
        raise ProviderAdapterError(
            "TEACHER_BLOCKED_HOST",
            "Teacher endpoint host is blocked by security policy.",
            http_status=403,
            retryable=False,
            category="security",
        )
    is_loopback = host in {"127.0.0.1", "localhost", "::1"}
    if scheme != "https" and not (scheme == "http" and is_loopback):
        raise ProviderAdapterError(
            "TEACHER_INSECURE_SCHEME",
            "Teacher endpoint URL must use HTTPS (or loopback HTTP for local testing).",
            http_status=400,
            retryable=False,
            category="security",
        )
    body_bytes = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        url=url,
        data=body_bytes,
        headers=headers,
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout_seconds) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            parsed = json.loads(raw) if raw.strip() else {}
            resp_headers = {k.lower(): v for k, v in resp.headers.items()}
            return int(resp.status), parsed, resp_headers
    except urllib.error.HTTPError as exc:
        raw = exc.read().decode("utf-8", errors="replace")
        try:
            parsed = json.loads(raw) if raw.strip() else {}
        except Exception:
            parsed = {"error": {"message": redact_text(raw, max_length=200)}}
        resp_headers = {k.lower(): v for k, v in exc.headers.items()} if exc.headers else {}
        return int(exc.code), parsed, resp_headers
    except TimeoutError as exc:
        raise ProviderAdapterError(
            "TEACHER_TIMEOUT",
            f"Teacher request timed out: {exc}",
            http_status=504,
            retryable=True,
            category="timeout",
        ) from exc
    except urllib.error.URLError as exc:
        reason_str = str(getattr(exc, "reason", exc))
        is_timeout = "timed out" in reason_str.lower()
        raise ProviderAdapterError(
            "TEACHER_TIMEOUT" if is_timeout else "TEACHER_UNAVAILABLE",
            redact_text(f"Teacher network error: {reason_str}", max_length=200),
            http_status=504 if is_timeout else 503,
            retryable=True,
            category="timeout" if is_timeout else "network",
        ) from exc


class TeacherProviderAdapter(ABC):
    @property
    @abstractmethod
    def capability_spec(self) -> TeacherCapabilitySpec:
        ...

    @property
    def teacher_id(self) -> str:
        return self.capability_spec.teacher_id

    @property
    def provider_id(self) -> str:
        return self.capability_spec.provider_id

    @abstractmethod
    def is_configured(self) -> tuple[bool, str]:
        ...

    @abstractmethod
    def runtime_status(self) -> ProviderRuntimeStatus:
        ...

    @abstractmethod
    def ask(
        self,
        request: TeacherProviderCallRequest,
        *,
        cancel_event: threading.Event | None = None,
    ) -> TeacherResponse:
        ...

    def as_ai_provider_adapter(self) -> AiProviderAdapter:
        return _TeacherToAiProviderBridge(self)


class _TeacherToAiProviderBridge(AiProviderAdapter):
    """Bridges a TeacherProviderAdapter into Phase 36 ProviderCapabilityRegistry cleanly."""

    def __init__(self, teacher: TeacherProviderAdapter) -> None:
        self._teacher = teacher
        spec = teacher.capability_spec
        self._caps = ProviderCapabilities(
            provider_id=spec.provider_id,
            display_name=spec.display_name,
            supports_text_generation=True,
            supports_streaming=False,
            supports_tool_calling=False,
            supports_structured_output=spec.supports_structured_output,
            supports_usage_reporting=True,
            max_context_window=spec.max_context_window,
            default_model_id=spec.default_model_id,
            supported_models=spec.supported_models,
            deployment_role=ProviderDeploymentRole.STAGING,
            supports_long_context=spec.max_context_window >= 64_000,
        )

    @property
    def capabilities(self) -> ProviderCapabilities:
        return self._caps

    def is_configured(self) -> tuple[bool, str]:
        return self._teacher.is_configured()

    def runtime_status(self) -> ProviderRuntimeStatus:
        return self._teacher.runtime_status()

    def generate(self, request: NormalizedProviderRequest) -> NormalizedProviderResponse:
        resp = self._teacher.ask(
            TeacherProviderCallRequest(
                task_id=request.request_id,
                owner_uid=request.owner_uid,
                prompt=request.message,
                system_instruction=request.system_instructions,
                model_id=request.model_id,
                max_output_tokens=request.max_output_tokens or self._teacher.capability_spec.max_output_tokens,
                structured_json=request.structured_output_schema is not None,
            ),
            cancel_event=request.cancel_event,
        )
        if not resp.succeeded:
            raise ProviderAdapterError(
                code=resp.error_code or "TEACHER_FAILED",
                safe_message=resp.error_message or "Teacher invocation failed.",
                http_status=503 if resp.status in {"NOT_CONFIGURED", "TIMED_OUT"} else 502,
                retryable=resp.status == "TIMED_OUT",
                category=resp.status.lower(),
            )
        return NormalizedProviderResponse(
            content=resp.content,
            provider_id=resp.provider_id,
            model_id=resp.model_id,
            finish_reason=resp.finish_reason,
            usage=NormalizedProviderUsage(
                prompt_tokens=resp.prompt_tokens,
                completion_tokens=resp.completion_tokens,
                total_tokens=resp.total_tokens,
                tokens_reported_by_provider=True,
                estimated_cost_usd=resp.estimated_cost_usd,
            ),
            latency_ms=resp.latency_ms,
            provider_request_id=resp.provider_request_id,
        )


def _estimate_cost(spec: TeacherCapabilitySpec, prompt_tokens: int, completion_tokens: int) -> float:
    in_cost = (max(0, prompt_tokens) / 1000.0) * spec.estimated_cost_per_1k_input_usd
    out_cost = (max(0, completion_tokens) / 1000.0) * spec.estimated_cost_per_1k_output_usd
    return round(in_cost + out_cost, 6)


class OpenAITeacherAdapter(TeacherProviderAdapter):
    """
    Server-side OpenAI Teacher Adapter.
    Consumer ChatGPT subscriptions do NOT include OpenAI API credits; requires OPENAI_API_KEY.
    Never makes network probes during `is_configured()` or `runtime_status()`.
    """

    def __init__(
        self,
        settings: BackendSettings,
        transport: JsonHttpTransport | None = None,
    ) -> None:
        self._settings = settings
        self._transport = transport or _default_json_http_transport
        self._lock = threading.Lock()
        self._last_error_code: str | None = None
        self._last_state: str | None = None
        self._spec = TeacherCapabilitySpec(
            teacher_id="openai_teacher",
            provider_id="openai",
            display_name="OpenAI Teacher",
            specializations=("reasoning", "coding", "instruction_following", "critique", "multilingual"),
            supported_languages=("en", "hi", "hinglish"),
            supported_models=settings.openai_allowed_models,
            default_model_id=settings.openai_default_model,
            max_context_window=128_000,
            max_output_tokens=settings.teacher_max_output_tokens,
            supports_structured_output=True,
            supports_reasoning_critique=True,
            supports_safety_review=True,
            estimated_cost_per_1k_input_usd=0.00015,
            estimated_cost_per_1k_output_usd=0.00060,
            requires_separate_api_credits=True,
        )

    @property
    def capability_spec(self) -> TeacherCapabilitySpec:
        return self._spec

    def is_configured(self) -> tuple[bool, str]:
        if not self._settings.openai_enabled:
            return False, "OpenAI teacher is disabled via YUZIN_OPENAI_ENABLED=false."
        key = self._settings.openai_api_key.strip()
        if not key:
            return (
                False,
                "OPENAI_API_KEY is not configured. ChatGPT consumer subscriptions do not include API access.",
            )
        base = self._settings.openai_base_url.strip().lower()
        is_https = base.startswith("https://")
        is_local = self._settings.environment != "production" and (
            base.startswith("http://127.0.0.1") or base.startswith("http://localhost")
        )
        if not (is_https or is_local):
            return False, "YUZIN_OPENAI_BASE_URL must use HTTPS."
        return True, "openai_api_key_configured"

    def runtime_status(self) -> ProviderRuntimeStatus:
        configured, reason = self.is_configured()
        if not configured:
            return ProviderRuntimeStatus(
                configured=False,
                state=ProviderRuntimeState.NOT_CONFIGURED,
                reason=reason,
                auth_status="not_configured",
                rate_limit_status="unavailable",
            )
        with self._lock:
            state = self._last_state or ProviderRuntimeState.CONFIGURED
            err = self._last_error_code
        auth_status = "failed" if state == ProviderRuntimeState.AUTHENTICATION_FAILED else (
            "verified" if state == ProviderRuntimeState.AVAILABLE else "configured_unverified"
        )
        rl_status = "throttled" if state == ProviderRuntimeState.RATE_LIMITED else "normal"
        return ProviderRuntimeStatus(
            configured=True,
            state=state,
            reason=reason if err is None else f"Last OpenAI error: {err}",
            last_error_code=err,
            auth_status=auth_status,
            rate_limit_status=rl_status,
        )

    def ask(
        self,
        request: TeacherProviderCallRequest,
        *,
        cancel_event: threading.Event | None = None,
    ) -> TeacherResponse:
        configured, reason = self.is_configured()
        model = (request.model_id or self._spec.default_model_id).strip()
        if not configured:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="NOT_CONFIGURED",
                content="",
                error_code="PROVIDER_NOT_CONFIGURED",
                error_message=reason,
            )
        if cancel_event is not None and cancel_event.is_set():
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="CANCELLED",
                content="",
                error_code="TEACHER_TASK_CANCELLED",
                error_message="Teacher request was cancelled before execution.",
            )
        if self._spec.supported_models and model not in self._spec.supported_models:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="FAILED",
                content="",
                error_code="UNSUPPORTED_TEACHER_MODEL",
                error_message=f"Model '{model}' is not in YUZIN_OPENAI_ALLOWED_MODELS.",
            )

        messages: list[dict[str, str]] = []
        if request.system_instruction.strip():
            messages.append({"role": "system", "content": request.system_instruction.strip()})
        messages.append({"role": "user", "content": request.prompt.strip()})

        payload: dict[str, Any] = {
            "model": model,
            "messages": messages,
            "max_tokens": min(max(64, request.max_output_tokens), self._settings.teacher_max_output_tokens),
            "temperature": request.temperature,
        }
        if request.structured_json:
            payload["response_format"] = {"type": "json_object"}

        url = f"{self._settings.openai_base_url}/chat/completions"
        headers = {
            "Authorization": f"Bearer {self._settings.openai_api_key.strip()}",
            "Content-Type": "application/json",
            "User-Agent": "Yuzin-TeacherCouncil/1.0",
        }
        started = time.monotonic()
        max_retries = min(2, max(0, int(self._settings.teacher_max_retries)))
        status_code = 0
        body: dict[str, Any] = {}
        resp_headers: dict[str, str] = {}
        timeout_sec = min(request.timeout_seconds, self._settings.teacher_timeout_seconds)

        for attempt in range(max_retries + 1):
            if cancel_event is not None and cancel_event.is_set():
                return TeacherResponse(
                    teacher_id=self.teacher_id,
                    provider_id=self.provider_id,
                    model_id=model,
                    task_id=request.task_id,
                    status="CANCELLED",
                    content="",
                    latency_ms=int((time.monotonic() - started) * 1000),
                    error_code="TEACHER_TASK_CANCELLED",
                    error_message="Teacher request was cancelled before retry.",
                )
            try:
                status_code, body, resp_headers = self._transport(
                    url,
                    headers,
                    payload,
                    timeout_sec,
                )
            except ProviderAdapterError as exc:
                if exc.retryable and attempt < max_retries and not (cancel_event and cancel_event.is_set()):
                    delay = min(0.05 * (attempt + 1), 0.25)
                    if cancel_event is not None:
                        if cancel_event.wait(delay):
                            continue
                    else:
                        time.sleep(delay)
                    continue
                elapsed_ms = int((time.monotonic() - started) * 1000)
                with self._lock:
                    self._last_error_code = exc.code
                    self._last_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
                return TeacherResponse(
                    teacher_id=self.teacher_id,
                    provider_id=self.provider_id,
                    model_id=model,
                    task_id=request.task_id,
                    status="TIMED_OUT" if exc.category == "timeout" else "FAILED",
                    content="",
                    latency_ms=elapsed_ms,
                    error_code=exc.code,
                    error_message=redact_text(exc.safe_message, extra_secrets=(self._settings.openai_api_key,)),
                )

            if status_code == 200:
                break
            if status_code in (429, 500, 502, 503, 504) and attempt < max_retries and not (cancel_event and cancel_event.is_set()):
                delay = min(0.05 * (attempt + 1), 0.25)
                if cancel_event is not None:
                    cancel_event.wait(delay)
                else:
                    time.sleep(delay)
                continue
            break

        elapsed_ms = int((time.monotonic() - started) * 1000)
        if status_code != 200:
            return self._handle_error_http(status_code, body, model, request.task_id, elapsed_ms)

        try:
            choices = body.get("choices") or []
            if not isinstance(choices, list) or not choices:
                raise ValueError("Missing choices array in OpenAI response.")
            first = choices[0]
            msg = first.get("message") or {}
            content = str(msg.get("content") or "").strip()
            if not content:
                raise ValueError("Empty content returned by OpenAI.")
            usage = body.get("usage") or {}
            prompt_tok = int(usage.get("prompt_tokens") or 0)
            comp_tok = int(usage.get("completion_tokens") or 0)
            total_tok = int(usage.get("total_tokens") or (prompt_tok + comp_tok))
            with self._lock:
                self._last_error_code = None
                self._last_state = ProviderRuntimeState.AVAILABLE
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=str(body.get("model") or model),
                task_id=request.task_id,
                status="COMPLETED",
                content=redact_text(content, max_length=16_000, extra_secrets=(self._settings.openai_api_key,)),
                finish_reason=str(first.get("finish_reason") or "stop"),
                prompt_tokens=prompt_tok,
                completion_tokens=comp_tok,
                total_tokens=total_tok,
                estimated_cost_usd=_estimate_cost(self._spec, prompt_tok, comp_tok),
                latency_ms=elapsed_ms,
                provider_request_id=resp_headers.get("x-request-id") or body.get("id"),
            )
        except Exception as exc:
            with self._lock:
                self._last_error_code = "TEACHER_INVALID_RESPONSE"
                self._last_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="FAILED",
                content="",
                latency_ms=elapsed_ms,
                error_code="TEACHER_INVALID_RESPONSE",
                error_message=redact_text(f"OpenAI response normalization failed: {exc}", max_length=220),
            )

    def _handle_error_http(
        self,
        status_code: int,
        body: dict[str, Any],
        model: str,
        task_id: str,
        elapsed_ms: int,
    ) -> TeacherResponse:
        err_obj = body.get("error") if isinstance(body, dict) else {}
        err_msg = err_obj.get("message") if isinstance(err_obj, dict) else f"HTTP {status_code}"
        if status_code in (401, 403):
            code = "TEACHER_AUTH_FAILED"
            rt_state = ProviderRuntimeState.AUTHENTICATION_FAILED
        elif status_code == 429:
            code = "TEACHER_RATE_LIMITED"
            rt_state = ProviderRuntimeState.RATE_LIMITED
        else:
            code = f"TEACHER_HTTP_{status_code}"
            rt_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
        with self._lock:
            self._last_error_code = code
            self._last_state = rt_state
        return TeacherResponse(
            teacher_id=self.teacher_id,
            provider_id=self.provider_id,
            model_id=model,
            task_id=task_id,
            status="FAILED",
            content="",
            latency_ms=elapsed_ms,
            error_code=code,
            error_message=redact_text(
                f"OpenAI returned HTTP {status_code}: {err_msg}",
                max_length=240,
                extra_secrets=(self._settings.openai_api_key,),
            ),
        )


class ClaudeTeacherAdapter(TeacherProviderAdapter):
    """
    Server-side Anthropic Claude Teacher Adapter (`/v1/messages`).
    Consumer Claude Pro/Max subscriptions do NOT grant API access or credits; requires ANTHROPIC_API_KEY.
    """

    def __init__(
        self,
        settings: BackendSettings,
        transport: JsonHttpTransport | None = None,
    ) -> None:
        self._settings = settings
        self._transport = transport or _default_json_http_transport
        self._lock = threading.Lock()
        self._last_error_code: str | None = None
        self._last_state: str | None = None
        self._spec = TeacherCapabilitySpec(
            teacher_id="claude_teacher",
            provider_id="anthropic",
            display_name="Claude Teacher",
            specializations=("safety_refusal", "emotional_intelligence", "reasoning", "research", "multilingual"),
            supported_languages=("en", "hi", "hinglish"),
            supported_models=settings.anthropic_allowed_models,
            default_model_id=settings.anthropic_default_model,
            max_context_window=200_000,
            max_output_tokens=settings.teacher_max_output_tokens,
            supports_structured_output=False,
            supports_reasoning_critique=True,
            supports_safety_review=True,
            estimated_cost_per_1k_input_usd=0.0030,
            estimated_cost_per_1k_output_usd=0.0150,
            requires_separate_api_credits=True,
        )

    @property
    def capability_spec(self) -> TeacherCapabilitySpec:
        return self._spec

    def is_configured(self) -> tuple[bool, str]:
        if not self._settings.anthropic_enabled:
            return False, "Claude teacher is disabled via YUZIN_ANTHROPIC_ENABLED=false."
        key = self._settings.anthropic_api_key.strip()
        if not key:
            return (
                False,
                "ANTHROPIC_API_KEY is not configured. Claude consumer subscriptions do not include API access.",
            )
        base = self._settings.anthropic_base_url.strip().lower()
        is_https = base.startswith("https://")
        is_local = self._settings.environment != "production" and (
            base.startswith("http://127.0.0.1") or base.startswith("http://localhost")
        )
        if not (is_https or is_local):
            return False, "YUZIN_ANTHROPIC_BASE_URL must use HTTPS."
        return True, "anthropic_api_key_configured"

    def runtime_status(self) -> ProviderRuntimeStatus:
        configured, reason = self.is_configured()
        if not configured:
            return ProviderRuntimeStatus(
                configured=False,
                state=ProviderRuntimeState.NOT_CONFIGURED,
                reason=reason,
                auth_status="not_configured",
                rate_limit_status="unavailable",
            )
        with self._lock:
            state = self._last_state or ProviderRuntimeState.CONFIGURED
            err = self._last_error_code
        auth_status = "failed" if state == ProviderRuntimeState.AUTHENTICATION_FAILED else (
            "verified" if state == ProviderRuntimeState.AVAILABLE else "configured_unverified"
        )
        rl_status = "throttled" if state == ProviderRuntimeState.RATE_LIMITED else "normal"
        return ProviderRuntimeStatus(
            configured=True,
            state=state,
            reason=reason if err is None else f"Last Anthropic error: {err}",
            last_error_code=err,
            auth_status=auth_status,
            rate_limit_status=rl_status,
        )

    def ask(
        self,
        request: TeacherProviderCallRequest,
        *,
        cancel_event: threading.Event | None = None,
    ) -> TeacherResponse:
        configured, reason = self.is_configured()
        model = (request.model_id or self._spec.default_model_id).strip()
        if not configured:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="NOT_CONFIGURED",
                content="",
                error_code="PROVIDER_NOT_CONFIGURED",
                error_message=reason,
            )
        if cancel_event is not None and cancel_event.is_set():
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="CANCELLED",
                content="",
                error_code="TEACHER_TASK_CANCELLED",
                error_message="Teacher request was cancelled before execution.",
            )
        if self._spec.supported_models and model not in self._spec.supported_models:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="FAILED",
                content="",
                error_code="UNSUPPORTED_TEACHER_MODEL",
                error_message=f"Model '{model}' is not in YUZIN_ANTHROPIC_ALLOWED_MODELS.",
            )

        payload: dict[str, Any] = {
            "model": model,
            "max_tokens": min(max(64, request.max_output_tokens), self._settings.teacher_max_output_tokens),
            "temperature": request.temperature,
            "messages": [{"role": "user", "content": request.prompt.strip()}],
        }
        if request.system_instruction.strip():
            payload["system"] = request.system_instruction.strip()

        url = f"{self._settings.anthropic_base_url}/messages"
        headers = {
            "x-api-key": self._settings.anthropic_api_key.strip(),
            "anthropic-version": "2023-06-01",
            "Content-Type": "application/json",
            "User-Agent": "Yuzin-TeacherCouncil/1.0",
        }
        started = time.monotonic()
        max_retries = min(2, max(0, int(self._settings.teacher_max_retries)))
        status_code = 0
        body: dict[str, Any] = {}
        resp_headers: dict[str, str] = {}
        timeout_sec = min(request.timeout_seconds, self._settings.teacher_timeout_seconds)

        for attempt in range(max_retries + 1):
            if cancel_event is not None and cancel_event.is_set():
                return TeacherResponse(
                    teacher_id=self.teacher_id,
                    provider_id=self.provider_id,
                    model_id=model,
                    task_id=request.task_id,
                    status="CANCELLED",
                    content="",
                    latency_ms=int((time.monotonic() - started) * 1000),
                    error_code="TEACHER_TASK_CANCELLED",
                    error_message="Teacher request was cancelled before retry.",
                )
            try:
                status_code, body, resp_headers = self._transport(
                    url,
                    headers,
                    payload,
                    timeout_sec,
                )
            except ProviderAdapterError as exc:
                if exc.retryable and attempt < max_retries and not (cancel_event and cancel_event.is_set()):
                    delay = min(0.05 * (attempt + 1), 0.25)
                    if cancel_event is not None:
                        if cancel_event.wait(delay):
                            continue
                    else:
                        time.sleep(delay)
                    continue
                elapsed_ms = int((time.monotonic() - started) * 1000)
                with self._lock:
                    self._last_error_code = exc.code
                    self._last_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
                return TeacherResponse(
                    teacher_id=self.teacher_id,
                    provider_id=self.provider_id,
                    model_id=model,
                    task_id=request.task_id,
                    status="TIMED_OUT" if exc.category == "timeout" else "FAILED",
                    content="",
                    latency_ms=elapsed_ms,
                    error_code=exc.code,
                    error_message=redact_text(exc.safe_message, extra_secrets=(self._settings.anthropic_api_key,)),
                )

            if status_code == 200:
                break
            if status_code in (429, 500, 502, 503, 504) and attempt < max_retries and not (cancel_event and cancel_event.is_set()):
                delay = min(0.05 * (attempt + 1), 0.25)
                if cancel_event is not None:
                    cancel_event.wait(delay)
                else:
                    time.sleep(delay)
                continue
            break

        elapsed_ms = int((time.monotonic() - started) * 1000)
        if status_code != 200:
            err_obj = body.get("error") if isinstance(body, dict) else {}
            err_msg = err_obj.get("message") if isinstance(err_obj, dict) else f"HTTP {status_code}"
            if status_code in (401, 403):
                code = "TEACHER_AUTH_FAILED"
                rt_state = ProviderRuntimeState.AUTHENTICATION_FAILED
            elif status_code == 429:
                code = "TEACHER_RATE_LIMITED"
                rt_state = ProviderRuntimeState.RATE_LIMITED
            else:
                code = f"TEACHER_HTTP_{status_code}"
                rt_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            with self._lock:
                self._last_error_code = code
                self._last_state = rt_state
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="FAILED",
                content="",
                latency_ms=elapsed_ms,
                error_code=code,
                error_message=redact_text(
                    f"Claude returned HTTP {status_code}: {err_msg}",
                    max_length=240,
                    extra_secrets=(self._settings.anthropic_api_key,),
                ),
            )

        try:
            blocks = body.get("content") or []
            if not isinstance(blocks, list) or not blocks:
                raise ValueError("Missing content blocks in Claude response.")
            text_parts = [
                str(b.get("text") or "")
                for b in blocks
                if isinstance(b, dict) and b.get("type") == "text"
            ]
            content = "\n".join(p.strip() for p in text_parts if p.strip()).strip()
            if not content:
                raise ValueError("Empty text content returned by Claude.")
            usage = body.get("usage") or {}
            in_tok = int(usage.get("input_tokens") or 0)
            out_tok = int(usage.get("output_tokens") or 0)
            with self._lock:
                self._last_error_code = None
                self._last_state = ProviderRuntimeState.AVAILABLE
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=str(body.get("model") or model),
                task_id=request.task_id,
                status="COMPLETED",
                content=redact_text(content, max_length=16_000, extra_secrets=(self._settings.anthropic_api_key,)),
                finish_reason=str(body.get("stop_reason") or "end_turn"),
                prompt_tokens=in_tok,
                completion_tokens=out_tok,
                total_tokens=in_tok + out_tok,
                estimated_cost_usd=_estimate_cost(self._spec, in_tok, out_tok),
                latency_ms=elapsed_ms,
                provider_request_id=resp_headers.get("request-id") or body.get("id"),
            )
        except Exception as exc:
            with self._lock:
                self._last_error_code = "TEACHER_INVALID_RESPONSE"
                self._last_state = ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="FAILED",
                content="",
                latency_ms=elapsed_ms,
                error_code="TEACHER_INVALID_RESPONSE",
                error_message=redact_text(f"Claude response normalization failed: {exc}", max_length=220),
            )


class ExistingRegistryTeacherAdapter(TeacherProviderAdapter):
    """Wraps an existing Phase 36 `AiProviderAdapter` (e.g. Groq) for Teacher Council participation."""

    def __init__(self, adapter: AiProviderAdapter, teacher_id: str | None = None) -> None:
        self._adapter = adapter
        caps = adapter.capabilities
        self._spec = TeacherCapabilitySpec(
            teacher_id=teacher_id or f"{caps.provider_id}_teacher",
            provider_id=caps.provider_id,
            display_name=f"{caps.display_name} (Council Participant)",
            specializations=("general_conversation", "reasoning", "hindi", "hinglish"),
            supported_languages=("en", "hi", "hinglish"),
            supported_models=caps.supported_models,
            default_model_id=caps.default_model_id,
            max_context_window=caps.max_context_window,
            max_output_tokens=1024,
            supports_structured_output=caps.supports_structured_output,
            supports_reasoning_critique=True,
            supports_safety_review=False,
            estimated_cost_per_1k_input_usd=0.00059,
            estimated_cost_per_1k_output_usd=0.00079,
            requires_separate_api_credits=True,
            subscription_disclaimer="Uses server-side provider credentials from the unified Phase 36 registry.",
        )

    @property
    def capability_spec(self) -> TeacherCapabilitySpec:
        return self._spec

    def is_configured(self) -> tuple[bool, str]:
        return self._adapter.is_configured()

    def runtime_status(self) -> ProviderRuntimeStatus:
        return self._adapter.runtime_status()

    def ask(
        self,
        request: TeacherProviderCallRequest,
        *,
        cancel_event: threading.Event | None = None,
    ) -> TeacherResponse:
        from app.schemas.contracts import ContextLimits

        ready, reason = self._adapter.is_configured()
        model = (request.model_id or self._spec.default_model_id).strip()
        if not ready:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="NOT_CONFIGURED",
                content="",
                error_code="PROVIDER_NOT_CONFIGURED",
                error_message=reason,
            )
        if cancel_event is not None and cancel_event.is_set():
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="CANCELLED",
                content="",
                error_code="TEACHER_TASK_CANCELLED",
                error_message="Teacher request was cancelled.",
            )
        norm_req = NormalizedProviderRequest(
            request_id=request.task_id,
            conversation_id=f"tc_{request.task_id}",
            owner_uid=request.owner_uid,
            message=request.prompt,
            history=(),
            limits=ContextLimits(
                max_history_turns=0,
                max_turn_chars=1000,
                max_total_history_chars=1000,
                max_message_chars=8000,
                max_metadata_items=8,
            ),
            model_id=model,
            cancel_event=cancel_event,
            system_instructions=request.system_instruction,
            max_output_tokens=request.max_output_tokens,
        )
        try:
            resp = self._adapter.generate(norm_req)
            pt = resp.usage.prompt_tokens or 0
            ct = resp.usage.completion_tokens or 0
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=resp.provider_id,
                model_id=resp.model_id,
                task_id=request.task_id,
                status="COMPLETED",
                content=resp.content,
                finish_reason=resp.finish_reason,
                prompt_tokens=pt,
                completion_tokens=ct,
                total_tokens=resp.usage.total_tokens or (pt + ct),
                estimated_cost_usd=resp.usage.estimated_cost_usd or _estimate_cost(self._spec, pt, ct),
                latency_ms=resp.latency_ms or 0,
                provider_request_id=resp.provider_request_id,
            )
        except ProviderAdapterError as exc:
            return TeacherResponse(
                teacher_id=self.teacher_id,
                provider_id=self.provider_id,
                model_id=model,
                task_id=request.task_id,
                status="TIMED_OUT" if exc.category == "timeout" else "FAILED",
                content="",
                error_code=exc.code,
                error_message=exc.safe_message,
            )
