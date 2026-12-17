from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor, TimeoutError as FuturesTimeoutError
import threading
import time
from typing import Any, Iterator

from app.core.config import BackendSettings
from app.core.errors import (
    ProviderFailureError,
    TimeoutErrorResponse,
    YuzinBackendError,
)
from app.observability.logger import StructuredLogger, pseudonymous_uid_hash
from app.providers.base import (
    AiProviderAdapter,
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    NormalizedStreamChunk,
    ProviderAdapterError,
)
from app.providers.registry import ProviderCapabilityRegistry
from app.schemas.contracts import (
    GenerateConversationRequest,
    GenerateConversationResponse,
    ProviderMetadataSchema,
    UsageMetadataSchema,
)
from app.security.ownership import ConversationOwnershipStore
from app.security.redaction import redact_text
from app.services.extensions import ExtensionContext, ReservedExtensionHooks
from app.services.prompt_builder import DefaultPromptBuilder
from app.services.usage_control import UsageAndQuotaController


class ConversationOrchestrator:
    """
    Central Phase 29/30/34 conversation coordinator:
    - Enforces ownership boundaries
    - Enforces per-user daily/monthly quotas
    - Applies Phase 34 Emotional & Conversation Intelligence + priority context assembly
    - Executes provider adapter calls under strict bounded timeouts, cancellation & bounded retries
    - Normalizes provider outputs and failures without exposing upstream secrets or stack traces
    """

    def __init__(
        self,
        settings: BackendSettings,
        registry: ProviderCapabilityRegistry,
        ownership_store: ConversationOwnershipStore,
        usage_controller: UsageAndQuotaController,
        logger: StructuredLogger,
        hooks: ReservedExtensionHooks | None = None,
        prompt_builder: DefaultPromptBuilder | None = None,
        conversation_intel: Any = None,
    ) -> None:
        self._settings = settings
        self._registry = registry
        self._ownership = ownership_store
        self._usage = usage_controller
        self._logger = logger
        self._hooks = hooks or ReservedExtensionHooks()
        self._prompt_builder = prompt_builder or DefaultPromptBuilder()
        self._conversation_intel = conversation_intel
        self._executor = ThreadPoolExecutor(max_workers=16, thread_name_prefix="yuzin-provider")

    def shutdown(self, wait: bool = False) -> None:
        self._executor.shutdown(wait=wait, cancel_futures=True)

    def _build_provider_request(
        self,
        req: GenerateConversationRequest,
        owner_uid: str,
        cancel_event: threading.Event,
        *,
        memory_context: str = "",
        ext_ctx: ExtensionContext | None = None,
    ) -> NormalizedProviderRequest:
        if self._conversation_intel is not None:
            bundle = self._conversation_intel.prepare_turn(
                owner_uid=owner_uid,
                conversation_id=req.conversation_id,
                request_id=req.request_id,
                base_system_prompt=self._prompt_builder.build_with_personality_spec(),
                user_message=req.message,
                history=req.history,
                limits=req.context_limits,
                context_metadata=req.context_metadata,
                ext_ctx=ext_ctx,
            )
            assembled = bundle.assembled_prompt
            effective_message = bundle.analysis.normalized_input
            if bundle.context_report.degraded_subsystems:
                self._logger.log(
                    "WARNING",
                    "conversation_intel.degraded_subsystems",
                    req.request_id,
                    subsystems=",".join(bundle.context_report.degraded_subsystems),
                )
        else:
            assembled = self._prompt_builder.build(
                message=req.message,
                history=req.history,
                limits=req.context_limits,
                memory_context=memory_context,
            )
            effective_message = req.message

        return NormalizedProviderRequest(
            request_id=req.request_id,
            conversation_id=req.conversation_id,
            owner_uid=owner_uid,
            message=effective_message,
            history=req.history,
            limits=req.context_limits,
            model_id=req.preferred_model,
            context_metadata=req.context_metadata,
            assembled_prompt=assembled,
            cancel_event=cancel_event,
        )

    def generate(
        self,
        req: GenerateConversationRequest,
        owner_uid: str,
    ) -> GenerateConversationResponse:
        started = time.monotonic()
        self._ownership.assert_and_bind_owner(req.conversation_id, owner_uid)
        reservation = self._usage.begin_or_replay(
            uid=owner_uid,
            request_id=req.request_id,
            allow_idempotent_replay=True,
        )
        if reservation.is_duplicate_completed and reservation.cached_response is not None:
            self._logger.log(
                "INFO",
                "conversation.idempotent_replay",
                req.request_id,
                uid_hash=pseudonymous_uid_hash(owner_uid),
            )
            return GenerateConversationResponse.from_dict(reservation.cached_response)

        ext_ctx = ExtensionContext(
            owner_uid=owner_uid,
            conversation_id=req.conversation_id,
            request_id=req.request_id,
            user_message=req.message,
            metadata=req.context_metadata,
        )
        memory_context = ""
        try:
            if self._conversation_intel is None:
                if self._hooks.knowledge is not None:
                    self._hooks.knowledge.retrieve_context(ext_ctx)
                if self._hooks.memory is not None:
                    try:
                        mem_items = self._hooks.memory.retrieve_memories(ext_ctx)
                        if mem_items and isinstance(mem_items[0], dict):
                            memory_context = str(mem_items[0].get("context_text") or "")
                    except Exception as mem_exc:
                        self._logger.log(
                            "WARNING",
                            "memory.hook_fallback",
                            req.request_id,
                            exception_type=type(mem_exc).__name__,
                        )
                        memory_context = ""
            if self._hooks.research is not None:
                self._hooks.research.search_if_needed(ext_ctx)

            adapter = self._registry.resolve_for_request(req.preferred_provider)
        except YuzinBackendError as exc:
            elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
            self._usage.record_failure(
                uid=owner_uid,
                request_id=req.request_id,
                provider_id=req.preferred_provider or "none",
                failure_category=exc.code,
                latency_ms=elapsed_ms,
            )
            raise

        cancel_event = threading.Event()
        provider_req = self._build_provider_request(
            req,
            owner_uid,
            cancel_event,
            memory_context=memory_context,
            ext_ctx=ext_ctx,
        )

        response, elapsed_ms = self._invoke_with_timeout_and_bounded_retry(
            adapter,
            provider_req,
            started,
            cancel_event,
        )

        estimated_cost_usd = self._usage.estimate_cost(
            provider_id=response.provider_id,
            model_id=response.model_id,
            prompt_tokens=response.usage.prompt_tokens,
            completion_tokens=response.usage.completion_tokens,
        )

        out = GenerateConversationResponse(
            contract_version="v1",
            conversation_id=req.conversation_id,
            request_id=req.request_id,
            owner_uid=owner_uid,
            content=response.content,
            role="assistant",
            provider=ProviderMetadataSchema(
                provider_id=response.provider_id,
                model_id=response.model_id,
                finish_reason=response.finish_reason,
            ),
            usage=UsageMetadataSchema(
                prompt_tokens=response.usage.prompt_tokens,
                completion_tokens=response.usage.completion_tokens,
                total_tokens=response.usage.total_tokens,
                latency_ms=elapsed_ms,
                estimated_cost_usd=estimated_cost_usd,
                tokens_reported_by_provider=response.usage.tokens_reported_by_provider,
            ),
        )

        self._usage.commit_success(
            uid=owner_uid,
            request_id=req.request_id,
            provider_id=response.provider_id,
            model_id=response.model_id,
            prompt_tokens=response.usage.prompt_tokens,
            completion_tokens=response.usage.completion_tokens,
            total_tokens=response.usage.total_tokens,
            latency_ms=elapsed_ms,
            tokens_reported_by_provider=response.usage.tokens_reported_by_provider,
            response_payload=out.to_dict(),
        )
        self._registry.record_provider_outcome(
            provider_id=response.provider_id,
            success=True,
            latency_ms=elapsed_ms,
            total_tokens=response.usage.total_tokens,
        )

        self._logger.log(
            "INFO",
            "conversation.generated",
            req.request_id,
            uid_hash=pseudonymous_uid_hash(owner_uid),
            provider_id=response.provider_id,
            model_id=response.model_id,
            finish_reason=response.finish_reason,
            latency_ms=elapsed_ms,
            total_tokens=response.usage.total_tokens,
            tokens_reported=response.usage.tokens_reported_by_provider,
            truncated_history_turns=(
                provider_req.assembled_prompt.truncated_history_turns
                if provider_req.assembled_prompt is not None
                else 0
            ),
        )

        return out

    def stream(
        self,
        req: GenerateConversationRequest,
        owner_uid: str,
        *,
        cancel_event: threading.Event | None = None,
    ) -> Iterator[NormalizedStreamChunk]:
        started = time.monotonic()
        self._ownership.assert_and_bind_owner(req.conversation_id, owner_uid)
        self._usage.begin_or_replay(
            uid=owner_uid,
            request_id=req.request_id,
            allow_idempotent_replay=False,
        )
        ext_ctx = ExtensionContext(
            owner_uid=owner_uid,
            conversation_id=req.conversation_id,
            request_id=req.request_id,
            user_message=req.message,
            metadata=req.context_metadata,
        )
        stream_memory_context = ""
        try:
            if self._conversation_intel is None:
                if self._hooks.knowledge is not None:
                    self._hooks.knowledge.retrieve_context(ext_ctx)
                if self._hooks.memory is not None:
                    try:
                        mem_items = self._hooks.memory.retrieve_memories(ext_ctx)
                        if mem_items and isinstance(mem_items[0], dict):
                            stream_memory_context = str(mem_items[0].get("context_text") or "")
                    except Exception as mem_exc:
                        self._logger.log(
                            "WARNING",
                            "memory.hook_fallback",
                            req.request_id,
                            exception_type=type(mem_exc).__name__,
                        )
                        stream_memory_context = ""
            if self._hooks.research is not None:
                self._hooks.research.search_if_needed(ext_ctx)

            adapter = self._registry.resolve_for_request(req.preferred_provider)
        except YuzinBackendError as exc:
            elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
            self._usage.record_failure(
                uid=owner_uid,
                request_id=req.request_id,
                provider_id=req.preferred_provider or "none",
                failure_category=exc.code,
                latency_ms=elapsed_ms,
            )
            raise

        effective_cancel = cancel_event or threading.Event()
        provider_req = self._build_provider_request(
            req,
            owner_uid,
            effective_cancel,
            memory_context=stream_memory_context,
            ext_ctx=ext_ctx,
        )

        def _iterate() -> Iterator[NormalizedStreamChunk]:
            final_usage = None
            final_model = req.preferred_model or adapter.capabilities.default_model_id
            upstream_iter: Iterator[NormalizedStreamChunk] | None = None
            completed = False
            try:
                upstream_iter = adapter.stream(provider_req)
                for chunk in upstream_iter:
                    if effective_cancel.is_set():
                        raise ProviderFailureError(
                            code="REQUEST_CANCELLED",
                            message="Streaming AI request was cancelled.",
                            status_code=499,
                            retryable=False,
                        )
                    if (time.monotonic() - started) > self._settings.request_timeout_seconds:
                        effective_cancel.set()
                        raise TimeoutErrorResponse("Streaming AI generation exceeded request timeout.")
                    final_model = chunk.model_id or final_model
                    if chunk.usage is not None:
                        final_usage = chunk.usage
                    yield chunk
                completed = True
            except GeneratorExit:
                effective_cancel.set()
                if not completed:
                    elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
                    self._usage.record_failure(
                        uid=owner_uid,
                        request_id=req.request_id,
                        provider_id=adapter.capabilities.provider_id,
                        failure_category="client_disconnected",
                        latency_ms=elapsed_ms,
                    )
                raise
            except YuzinBackendError as exc:
                effective_cancel.set()
                elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
                self._usage.record_failure(
                    uid=owner_uid,
                    request_id=req.request_id,
                    provider_id=adapter.capabilities.provider_id,
                    failure_category=exc.code,
                    latency_ms=elapsed_ms,
                )
                raise
            except ProviderAdapterError as exc:
                effective_cancel.set()
                elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
                self._usage.record_failure(
                    uid=owner_uid,
                    request_id=req.request_id,
                    provider_id=adapter.capabilities.provider_id,
                    failure_category=exc.category,
                    latency_ms=elapsed_ms,
                )
                raise ProviderFailureError(
                    code=exc.code,
                    message=redact_text(exc.safe_message, max_length=240),
                    status_code=exc.http_status if exc.http_status >= 400 else 502,
                    retryable=exc.retryable,
                    headers=exc.headers,
                ) from exc
            except Exception as exc:
                effective_cancel.set()
                elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
                self._usage.record_failure(
                    uid=owner_uid,
                    request_id=req.request_id,
                    provider_id=adapter.capabilities.provider_id,
                    failure_category="unexpected_provider_error",
                    latency_ms=elapsed_ms,
                )
                raise ProviderFailureError(
                    code="PROVIDER_UNAVAILABLE",
                    message="Upstream provider stream failed unexpectedly.",
                    status_code=502,
                    retryable=True,
                ) from exc
            finally:
                close_fn = getattr(upstream_iter, "close", None)
                if callable(close_fn):
                    try:
                        close_fn()
                    except ValueError:
                        # Another worker thread may still be unwinding after cancel_event.set();
                        # that thread will run upstream_iter's own finally cleanup cleanly.
                        pass

            elapsed_ms = max(1, int((time.monotonic() - started) * 1000))
            self._usage.commit_success(
                uid=owner_uid,
                request_id=req.request_id,
                provider_id=adapter.capabilities.provider_id,
                model_id=final_model,
                prompt_tokens=final_usage.prompt_tokens if final_usage else None,
                completion_tokens=final_usage.completion_tokens if final_usage else None,
                total_tokens=final_usage.total_tokens if final_usage else None,
                latency_ms=elapsed_ms,
                tokens_reported_by_provider=final_usage.tokens_reported_by_provider if final_usage else False,
                response_payload=None,
            )
            self._registry.record_provider_outcome(
                provider_id=adapter.capabilities.provider_id,
                success=True,
                latency_ms=elapsed_ms,
                total_tokens=final_usage.total_tokens if final_usage else None,
            )

        return _iterate()

    def _invoke_with_timeout_and_bounded_retry(
        self,
        adapter: AiProviderAdapter,
        provider_req: NormalizedProviderRequest,
        started_mono: float,
        cancel_event: threading.Event,
    ) -> tuple[NormalizedProviderResponse, int]:
        if getattr(adapter, "handles_own_retries", False):
            max_attempts = 1
        else:
            max_attempts = 1 + max(0, min(self._settings.max_provider_retries, 2))
        provider_id = adapter.capabilities.provider_id

        last_error: YuzinBackendError | None = None
        for attempt in range(1, max_attempts + 1):
            remaining = self._settings.request_timeout_seconds - (time.monotonic() - started_mono)
            if remaining <= 0.01:
                cancel_event.set()
                last_error = TimeoutErrorResponse()
                break

            future = self._executor.submit(adapter.generate, provider_req)
            try:
                response = future.result(timeout=remaining)
                elapsed_ms = max(1, int((time.monotonic() - started_mono) * 1000))
                return response, elapsed_ms
            except FuturesTimeoutError:
                cancel_event.set()
                future.cancel()
                last_error = TimeoutErrorResponse()
                self._logger.log(
                    "WARNING",
                    "provider.timeout",
                    provider_req.request_id,
                    provider_id=provider_id,
                    attempt=attempt,
                    timeout_seconds=self._settings.request_timeout_seconds,
                )
                break  # Never retry after exhausting the overall request timeout budget
            except ProviderAdapterError as exc:
                safe_msg = redact_text(exc.safe_message, max_length=240)
                last_error = ProviderFailureError(
                    code=exc.code,
                    message=safe_msg or "Provider request failed.",
                    status_code=exc.http_status if exc.http_status >= 400 else 502,
                    retryable=exc.retryable,
                    headers=exc.headers,
                )
                self._logger.log(
                    "WARNING",
                    "provider.error",
                    provider_req.request_id,
                    provider_id=provider_id,
                    attempt=attempt,
                    error_code=exc.code,
                    error_category=exc.category,
                    retryable=exc.retryable,
                    detail=safe_msg,
                )
                if not exc.retryable or attempt >= max_attempts:
                    break
            except Exception as exc:
                safe_detail = redact_text(type(exc).__name__, max_length=120)
                last_error = ProviderFailureError(
                    code="PROVIDER_UNAVAILABLE",
                    message="The selected AI provider encountered an internal error.",
                    status_code=502,
                    retryable=False,
                )
                self._logger.log(
                    "ERROR",
                    "provider.unexpected_exception",
                    provider_req.request_id,
                    provider_id=provider_id,
                    exception_type=safe_detail,
                )
                break

        elapsed_ms = max(1, int((time.monotonic() - started_mono) * 1000))
        final_err = last_error or ProviderFailureError()
        self._usage.record_failure(
            uid=provider_req.owner_uid,
            request_id=provider_req.request_id,
            provider_id=provider_id,
            failure_category=final_err.code,
            latency_ms=elapsed_ms,
        )
        raise final_err
