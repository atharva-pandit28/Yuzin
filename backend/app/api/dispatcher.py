from __future__ import annotations

import base64
from dataclasses import dataclass, field
import json
import re
import threading
import time
import uuid
from typing import Any, Iterator
from urllib.parse import parse_qs, urlsplit

from app.core.config import BackendSettings
from app.core.errors import (
    BadRequestError,
    ForbiddenError,
    NotFoundError,
    ServiceUnavailableError,
    YuzinBackendError,
)
from app.middleware.cors import CorsPolicy
from app.middleware.limits import parse_and_validate_json_body, validate_transport_security
from app.middleware.rate_limit import SlidingWindowRateLimiter
from app.observability.logger import StructuredLogger, pseudonymous_uid_hash
from app.providers.registry import ProviderCapabilityRegistry
from app.schemas.contracts import ErrorEnvelope, parse_generate_request
from app.security.app_check import AppCheckVerifier
from app.security.firebase_auth import IdTokenVerifier
from app.security.ownership import assert_no_client_uid_spoofing
from app.security.redaction import redact_text
from app.services.extensions import ReservedExtensionHooks
from app.services.orchestrator import ConversationOrchestrator
from app.services.usage_control import UsageAndQuotaController
from app.storage.interfaces import SecurityStorageBundle


@dataclass(frozen=True)
class HttpRequest:
    method: str
    path: str
    headers: dict[str, str] = field(default_factory=dict)
    body: bytes = b""
    client_ip: str = "127.0.0.1"
    scheme: str = "http"

    def header(self, name: str) -> str | None:
        target = name.lower()
        for k, v in self.headers.items():
            if k.lower() == target:
                return v
        return None


@dataclass(frozen=True)
class HttpResponse:
    status_code: int
    body: bytes
    headers: dict[str, str] = field(default_factory=dict)
    content_type: str = "application/json; charset=utf-8"


class RequestDispatcher:
    """
    Framework-independent request router enforcing:
    - Request ID generation/propagation
    - Strict CORS allowlist
    - Optional HTTPS requirement enforcement
    - Fail-closed production policy & storage readiness validation
    - IP & User UID rate limiting
    - Fail-closed Firebase ID Token + App Check verification
    - Request body size, schema & context limit enforcement
    - Centralized redacted error responses (never leaks stack traces or tokens)
    """

    def __init__(
        self,
        settings: BackendSettings,
        token_verifier: IdTokenVerifier,
        app_check_verifier: AppCheckVerifier,
        registry: ProviderCapabilityRegistry,
        orchestrator: ConversationOrchestrator,
        usage_controller: UsageAndQuotaController,
        rate_limiter: SlidingWindowRateLimiter,
        cors_policy: CorsPolicy,
        logger: StructuredLogger,
        hooks: ReservedExtensionHooks | None = None,
        storage: SecurityStorageBundle | None = None,
        evaluation_engine: Any = None,
        knowledge_engine: Any = None,
        memory_engine: Any = None,
        conversation_intel_engine: Any = None,
        agent_engine: Any = None,
        research_engine: Any = None,
        teacher_council_engine: Any = None,
        model_adaptation_engine: Any = None,
    ) -> None:
        self.settings = settings
        self.token_verifier = token_verifier
        self.app_check_verifier = app_check_verifier
        self.registry = registry
        self.orchestrator = orchestrator
        self.usage_controller = usage_controller
        self.rate_limiter = rate_limiter
        self.cors_policy = cors_policy
        self.logger = logger
        self.hooks = hooks or ReservedExtensionHooks()
        self.storage = storage
        self.evaluation_engine = evaluation_engine
        self.knowledge_engine = knowledge_engine
        self.memory_engine = memory_engine
        self.conversation_intel_engine = conversation_intel_engine
        self.agent_engine = agent_engine
        self.research_engine = research_engine
        self.teacher_council_engine = teacher_council_engine
        self.model_adaptation_engine = model_adaptation_engine

    def shutdown(self, wait: bool = False) -> None:
        self.orchestrator.shutdown(wait=wait)
        if self.agent_engine is not None:
            self.agent_engine.shutdown(wait=wait)
        if self.research_engine is not None:
            self.research_engine.shutdown(wait=wait)
        if self.teacher_council_engine is not None:
            self.teacher_council_engine.shutdown(wait=wait)
        if self.model_adaptation_engine is not None:
            self.model_adaptation_engine.shutdown(wait=wait)
        self.registry.close()
        if self.storage is not None:
            self.storage.close()

    def delete_account_security_records(self, uid: str) -> dict[str, int]:
        usage_deleted = self.usage_controller.delete_user_usage(uid)
        ownership_deleted = self.orchestrator._ownership.delete_owner_records(uid)
        eval_runs_deleted = 0
        eval_approvals_deleted = 0
        knowledge_deleted = {
            "knowledge_collections_deleted": 0,
            "knowledge_documents_deleted": 0,
            "knowledge_chunks_deleted": 0,
        }
        if self.storage is not None:
            if self.storage.eval_history_store is not None:
                eval_runs_deleted = self.storage.eval_history_store.delete_user_runs(uid)
            if self.storage.eval_policy_store is not None:
                eval_approvals_deleted = self.storage.eval_policy_store.delete_approvals(uid)
        if self.knowledge_engine is not None:
            knowledge_deleted = self.knowledge_engine.delete_user_knowledge(uid)
        elif self.storage is not None and self.storage.knowledge_store is not None:
            knowledge_deleted = self.storage.knowledge_store.delete_user_knowledge(uid)
        memory_deleted = {
            "memories_deleted": 0,
            "candidates_deleted": 0,
            "conflicts_deleted": 0,
        }
        if self.memory_engine is not None:
            memory_deleted = self.memory_engine.delete_user_memories(uid)
        elif self.storage is not None and self.storage.memory_store is not None:
            memory_deleted = self.storage.memory_store.delete_user_memories(uid)
        conv_intel_cleared = 0
        if self.conversation_intel_engine is not None:
            conv_intel_cleared = self.conversation_intel_engine.clear_owner_state(uid)
        agent_cleared = 0
        if self.agent_engine is not None:
            agent_cleared = self.agent_engine.clear_owner_state(uid)
        research_cleared = 0
        if self.research_engine is not None:
            research_cleared = self.research_engine.clear_owner_state(uid)
        teacher_council_cleared = 0
        if self.teacher_council_engine is not None:
            teacher_council_cleared = self.teacher_council_engine.clear_owner_state(uid)
        model_adaptation_cleared = 0
        if self.model_adaptation_engine is not None:
            model_adaptation_cleared = self.model_adaptation_engine.clear_owner_state(uid)
        return {
            "usage_records_deleted": usage_deleted,
            "ownership_records_deleted": ownership_deleted,
            "eval_runs_deleted": eval_runs_deleted,
            "eval_approvals_deleted": eval_approvals_deleted,
            "conversation_intel_states_deleted": conv_intel_cleared,
            "agent_records_deleted": agent_cleared,
            "research_records_deleted": research_cleared,
            "teacher_council_records_deleted": teacher_council_cleared,
            "model_adaptation_records_deleted": model_adaptation_cleared,
            **knowledge_deleted,
            **memory_deleted,
        }

    def _evaluate_readiness(self) -> tuple[bool, dict[str, Any]]:
        auth_ready, auth_reason = self.token_verifier.is_ready()
        app_check_ready, app_check_reason = self.app_check_verifier.is_ready()
        providers_ready, configured_count, declared_count = self.registry.summary_readiness()

        if self.storage is not None:
            storage_ready, storage_dict = self.storage.is_ready()
        else:
            rl_ok, rl_msg = self.rate_limiter.is_ready()
            q_ok, q_msg = self.usage_controller.is_ready()
            own_ok, own_msg = self.orchestrator._ownership.is_ready()
            storage_ready = rl_ok and q_ok and own_ok
            storage_dict = {
                "mode": self.settings.storage_backend,
                "ready": storage_ready,
                "persistent_across_restarts": self.settings.storage_backend in {"sqlite", "firestore"},
                "distributed_across_instances": self.settings.storage_backend == "firestore",
                "production_approved": self.settings.storage_backend == "firestore",
                "detail": "all_stores_ready" if storage_ready else "; ".join(
                    msg for ok, msg in ((rl_ok, rl_msg), (q_ok, q_msg), (own_ok, own_msg)) if not ok
                ),
            }

        policy_issues = list(self.settings.production_policy_issues())
        if self.settings.environment == "production" and not bool(storage_dict.get("production_approved", False)):
            msg = "Production requires a distributed persistent storage backend approved for production."
            if msg not in policy_issues:
                policy_issues.append(msg)

        overall_ready = auth_ready and app_check_ready and storage_ready
        if self.settings.environment == "production":
            overall_ready = overall_ready and (len(policy_issues) == 0)

        checks = {
            "firebase_auth_verifier": {"ready": auth_ready, "detail": auth_reason},
            "app_check": {
                "ready": app_check_ready,
                "mode": self.app_check_verifier.mode(),
                "detail": app_check_reason,
            },
            "storage": storage_dict,
            "production_policy": {
                "ready": len(policy_issues) == 0,
                "issues": policy_issues,
            },
            "providers": {
                "any_configured": providers_ready,
                "configured_count": configured_count,
                "declared_count": declared_count,
            },
        }
        return overall_ready, checks

    def _assert_production_ready(self) -> None:
        if self.settings.environment != "production":
            return
        overall_ready, checks = self._evaluate_readiness()
        if overall_ready:
            return
        issues = checks["production_policy"]["issues"]
        if issues:
            raise ServiceUnavailableError(
                "PRODUCTION_SECURITY_NOT_READY",
                f"Production security requirements failed: {issues[0]}",
                retryable=False,
            )
        if not checks["storage"]["ready"]:
            raise ServiceUnavailableError(
                "STORAGE_UNAVAILABLE",
                "Persistent production security storage is unavailable.",
                retryable=True,
            )
        if not checks["firebase_auth_verifier"]["ready"]:
            raise ServiceUnavailableError(
                "AUTH_VERIFIER_UNAVAILABLE",
                "Authentication service is not configured in this environment.",
                retryable=False,
            )
        if not checks["app_check"]["ready"]:
            raise ServiceUnavailableError(
                "APP_CHECK_VERIFIER_UNAVAILABLE",
                "App Check verification is required but unavailable in this environment.",
                retryable=False,
            )
        raise ServiceUnavailableError(
            "PRODUCTION_SECURITY_NOT_READY",
            "Production security requirements are not satisfied.",
            retryable=False,
        )

    def _prepare_request(self, req: HttpRequest) -> tuple[str, dict[str, str], str, str]:
        raw_req_id = (req.header("X-Request-Id") or "").strip()
        if raw_req_id and re.fullmatch(r"[A-Za-z0-9_.\-]{1,64}", raw_req_id):
            request_id = raw_req_id
        else:
            request_id = f"req_{uuid.uuid4().hex[:16]}"
        base_headers: dict[str, str] = {
            "X-Request-Id": request_id,
            "X-Content-Type-Options": "nosniff",
            "Cache-Control": "no-store",
        }
        cors = self.cors_policy.evaluate(req.header("Origin"), enforce_origin=True)
        base_headers.update(cors.headers)
        method = req.method.upper()
        path = req.path.split("?", 1)[0]
        return request_id, base_headers, method, path

    def _authenticate_v1(self, req: HttpRequest, request_id: str, path: str):
        self._assert_production_ready()
        self.rate_limiter.check_ip(req.client_ip)

        principal = self.token_verifier.verify_bearer_header(req.header("Authorization"))
        assert_no_client_uid_spoofing(principal.uid, req.header("X-Client-Owner-Hint"))
        app_check_outcome = self.app_check_verifier.verify_header(req.header("X-Firebase-AppCheck"))
        self.rate_limiter.check_user(principal.uid)

        self.logger.log(
            "INFO",
            "auth.verified",
            request_id,
            uid_hash=pseudonymous_uid_hash(principal.uid),
            provider=principal.auth_provider,
            app_check_verified=app_check_outcome.verified,
            app_check_mode=app_check_outcome.mode,
            route=path,
        )
        return principal

    def _format_backend_error_response(
        self,
        exc: YuzinBackendError,
        request_id: str,
        base_headers: dict[str, str],
        started: float,
    ) -> HttpResponse:
        elapsed_ms = int((time.monotonic() - started) * 1000)
        merged_headers = dict(base_headers)
        merged_headers.update(exc.headers)
        safe_msg = redact_text(exc.message, max_length=280)
        self.logger.log(
            "WARNING",
            "request.rejected",
            request_id,
            status_code=exc.status_code,
            error_code=exc.code,
            latency_ms=elapsed_ms,
            detail=safe_msg,
        )
        envelope = ErrorEnvelope(
            code=exc.code,
            message=safe_msg,
            request_id=request_id,
            retryable=exc.retryable,
            details=exc.details,
        )
        return self._json_response(exc.status_code, envelope.to_dict(), merged_headers)

    def _format_unhandled_error_response(
        self,
        exc: Exception,
        request_id: str,
        base_headers: dict[str, str],
        started: float,
    ) -> HttpResponse:
        elapsed_ms = int((time.monotonic() - started) * 1000)
        self.logger.log(
            "ERROR",
            "request.unhandled_error",
            request_id,
            exception_type=type(exc).__name__,
            latency_ms=elapsed_ms,
        )
        envelope = ErrorEnvelope(
            code="INTERNAL_SERVER_ERROR",
            message="An unexpected internal server error occurred.",
            request_id=request_id,
            retryable=False,
        )
        return self._json_response(500, envelope.to_dict(), base_headers)

    def handle(self, req: HttpRequest) -> HttpResponse:
        result = self.open_sse_stream(req) if req.method.upper() == "POST" and req.path.split("?", 1)[0] == "/v1/conversations/stream" else None
        if result is not None:
            if isinstance(result, HttpResponse):
                return result
            status_code, headers, byte_iter, _cancel = result
            body = b"".join(byte_iter)
            return HttpResponse(
                status_code=status_code,
                body=body,
                headers=headers,
                content_type="text/event-stream; charset=utf-8",
            )

        started = time.monotonic()
        request_id = f"req_{uuid.uuid4().hex[:16]}"
        base_headers: dict[str, str] = {
            "X-Request-Id": request_id,
            "X-Content-Type-Options": "nosniff",
            "Cache-Control": "no-store",
        }

        try:
            request_id, base_headers, method, path = self._prepare_request(req)

            if method == "OPTIONS":
                return HttpResponse(status_code=204, body=b"", headers=base_headers)

            if not validate_transport_security(
                scheme=req.scheme,
                forwarded_proto=req.header("X-Forwarded-Proto"),
                require_https=self.settings.require_https,
                trust_proxy_headers=self.settings.trust_proxy_headers,
            ):
                raise ForbiddenError("HTTPS_REQUIRED", "HTTPS transport is required.")

            if method == "GET" and path == "/health":
                payload = {
                    "status": "ok",
                    "service": self.settings.service_name,
                    "api_version": self.settings.api_version,
                    "environment": self.settings.environment,
                }
                return self._json_response(200, payload, base_headers)

            if method == "GET" and path == "/ready":
                overall_ready, checks = self._evaluate_readiness()
                status_code = 200 if overall_ready else 503
                payload = {
                    "ready": overall_ready,
                    "status": "ready" if overall_ready else "not_ready",
                    "checks": checks,
                    "reserved_extension_hooks": self.hooks.declared_status(),
                }
                return self._json_response(status_code, payload, base_headers)

            if not path.startswith("/v1/"):
                raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

            principal = self._authenticate_v1(req, request_id, path)

            if method == "GET" and path == "/v1/providers":
                return self._json_response(
                    200,
                    {
                        "contract_version": "v1",
                        "providers": self.registry.list_provider_statuses(),
                        "planned_providers": self.registry.list_planned_provider_slots(),
                    },
                    base_headers,
                )

            if method == "GET" and path == "/v1/usage":
                summary = self.usage_controller.get_user_summary(principal.uid)
                return self._json_response(200, summary, base_headers)

            if method == "DELETE" and path == "/v1/account/security-data":
                deleted_counts = self.delete_account_security_records(principal.uid)
                return self._json_response(
                    200,
                    {
                        "contract_version": "v1",
                        "owner_uid": principal.uid,
                        "deleted": deleted_counts,
                    },
                    base_headers,
                )

            if method == "POST" and path == "/v1/conversations/generate":
                body_dict = parse_and_validate_json_body(
                    req.body,
                    max_body_bytes=self.settings.max_request_body_bytes,
                )
                parsed_req = parse_generate_request(body_dict, self.settings, principal.uid)
                resp = self.orchestrator.generate(parsed_req, principal.uid)
                return self._json_response(200, resp.to_dict(), base_headers)

            if path.startswith("/v1/evaluations"):
                eval_resp = self._handle_evaluation_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, eval_resp, base_headers)

            if path.startswith("/v1/knowledge"):
                knowledge_resp = self._handle_knowledge_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, knowledge_resp, base_headers)

            if path.startswith("/v1/memory"):
                memory_resp = self._handle_memory_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                    idempotency_key=req.header("Idempotency-Key"),
                )
                return self._json_response(200, memory_resp, base_headers)

            if path.startswith("/v1/conversation-intel"):
                intel_resp = self._handle_conversation_intel_routes(
                    method=method,
                    path=path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, intel_resp, base_headers)

            if path.startswith("/v1/agent"):
                agent_resp = self._handle_agent_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                    idempotency_key=req.header("Idempotency-Key"),
                )
                return self._json_response(200, agent_resp, base_headers)

            if path.startswith("/v1/orchestration"):
                orch_resp = self._handle_orchestration_routes(
                    method=method,
                    path=path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, orch_resp, base_headers)

            if path.startswith("/v1/research"):
                research_resp = self._handle_research_routes(
                    method=method,
                    path=path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, research_resp, base_headers)

            if path.startswith("/v1/teacher-council"):
                tc_resp = self._handle_teacher_council_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, tc_resp, base_headers)

            if path.startswith("/v1/model-adaptation"):
                ma_resp = self._handle_model_adaptation_routes(
                    method=method,
                    path=path,
                    raw_path=req.path,
                    body=req.body,
                    owner_uid=principal.uid,
                )
                return self._json_response(200, ma_resp, base_headers)

            raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

        except YuzinBackendError as exc:
            return self._format_backend_error_response(exc, request_id, base_headers, started)
        except Exception as exc:
            return self._format_unhandled_error_response(exc, request_id, base_headers, started)

    def open_sse_stream(
        self,
        req: HttpRequest,
    ) -> HttpResponse | tuple[int, dict[str, str], Iterator[bytes], threading.Event]:
        """
        Authenticates, validates, and opens a live incremental SSE stream for
        `POST /v1/conversations/stream`. Returns an `HttpResponse` on any pre-stream
        validation/auth/provider handshake failure, or `(200, headers, byte_iter, cancel_event)`
        once streaming commences.
        """
        started = time.monotonic()
        request_id = f"req_{uuid.uuid4().hex[:16]}"
        base_headers: dict[str, str] = {
            "X-Request-Id": request_id,
            "X-Content-Type-Options": "nosniff",
            "Cache-Control": "no-store",
        }
        cancel_event = threading.Event()
        chunk_iter = None
        try:
            request_id, base_headers, method, path = self._prepare_request(req)
            if method != "POST" or path != "/v1/conversations/stream":
                return self.handle(req)

            if not validate_transport_security(
                scheme=req.scheme,
                forwarded_proto=req.header("X-Forwarded-Proto"),
                require_https=self.settings.require_https,
                trust_proxy_headers=self.settings.trust_proxy_headers,
            ):
                raise ForbiddenError("HTTPS_REQUIRED", "HTTPS transport is required.")

            principal = self._authenticate_v1(req, request_id, path)
            body_dict = parse_and_validate_json_body(
                req.body,
                max_body_bytes=self.settings.max_request_body_bytes,
            )
            parsed_req = parse_generate_request(body_dict, self.settings, principal.uid)

            chunk_iter = self.orchestrator.stream(
                parsed_req,
                principal.uid,
                cancel_event=cancel_event,
            )
            # Pull first chunk before sending 200 text/event-stream headers so upstream
            # connect/auth/429/timeout failures still surface as proper HTTP JSON status codes.
            first_chunk = next(chunk_iter, None)
        except YuzinBackendError as exc:
            if chunk_iter is not None:
                close_fn = getattr(chunk_iter, "close", None)
                if callable(close_fn):
                    try:
                        close_fn()
                    except ValueError:
                        pass
            return self._format_backend_error_response(exc, request_id, base_headers, started)
        except Exception as exc:
            if chunk_iter is not None:
                close_fn = getattr(chunk_iter, "close", None)
                if callable(close_fn):
                    try:
                        close_fn()
                    except ValueError:
                        pass
            return self._format_unhandled_error_response(exc, request_id, base_headers, started)

        def _encode_chunk(chunk: Any) -> bytes:
            event_type = "done" if chunk.is_final else "delta"
            frame: dict[str, Any] = {
                "contract_version": "v1",
                "request_id": request_id,
                "conversation_id": parsed_req.conversation_id,
                "delta": chunk.delta_text,
                "model_id": chunk.model_id,
                "is_final": chunk.is_final,
                "finish_reason": chunk.finish_reason,
            }
            if chunk.usage is not None:
                frame["usage"] = {
                    "prompt_tokens": chunk.usage.prompt_tokens,
                    "completion_tokens": chunk.usage.completion_tokens,
                    "total_tokens": chunk.usage.total_tokens,
                    "tokens_reported_by_provider": chunk.usage.tokens_reported_by_provider,
                }
            return f"event: {event_type}\ndata: {json.dumps(frame)}\n\n".encode("utf-8")

        def _stream_bytes() -> Iterator[bytes]:
            try:
                if first_chunk is not None:
                    yield _encode_chunk(first_chunk)
                for chunk in chunk_iter:
                    yield _encode_chunk(chunk)
            except YuzinBackendError as exc:
                safe_msg = redact_text(exc.message, max_length=280)
                envelope = ErrorEnvelope(
                    code=exc.code,
                    message=safe_msg,
                    request_id=request_id,
                    retryable=exc.retryable,
                    details=exc.details,
                )
                yield f"event: error\ndata: {json.dumps(envelope.to_dict())}\n\n".encode("utf-8")
            except Exception:
                envelope = ErrorEnvelope(
                    code="PROVIDER_UNAVAILABLE",
                    message="Streaming AI generation terminated unexpectedly.",
                    request_id=request_id,
                    retryable=False,
                )
                yield f"event: error\ndata: {json.dumps(envelope.to_dict())}\n\n".encode("utf-8")
            finally:
                cancel_event.set()
                close_fn = getattr(chunk_iter, "close", None)
                if callable(close_fn):
                    try:
                        close_fn()
                    except ValueError:
                        pass

        return 200, base_headers, _stream_bytes(), cancel_event

    @staticmethod
    def _build_sse_payload(
        chunks: Iterator[Any],
        request_id: str,
        conversation_id: str,
    ) -> bytes:
        lines: list[str] = []
        for chunk in chunks:
            event_type = "done" if chunk.is_final else "delta"
            frame = {
                "contract_version": "v1",
                "request_id": request_id,
                "conversation_id": conversation_id,
                "delta": chunk.delta_text,
                "model_id": chunk.model_id,
                "is_final": chunk.is_final,
                "finish_reason": chunk.finish_reason,
            }
            lines.append(f"event: {event_type}\ndata: {json.dumps(frame)}\n\n")
        return "".join(lines).encode("utf-8")

    @staticmethod
    def _json_response(
        status_code: int,
        payload: dict[str, Any],
        headers: dict[str, str],
    ) -> HttpResponse:
        return HttpResponse(
            status_code=status_code,
            body=json.dumps(payload, separators=(",", ":")).encode("utf-8"),
            headers=headers,
            content_type="application/json; charset=utf-8",
        )

    def _handle_evaluation_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.evaluation_engine is None:
            raise ServiceUnavailableError(
                "EVALUATION_ENGINE_UNAVAILABLE",
                "Intelligence evaluation engine is not enabled in this instance.",
                retryable=False,
            )

        query = parse_qs(urlsplit(raw_path).query)
        engine = self.evaluation_engine

        if method == "GET" and path == "/v1/evaluations/datasets":
            return {
                "contract_version": "v1",
                "datasets": [d.to_dict() for d in engine.list_datasets()],
            }

        if method == "POST" and path == "/v1/evaluations/run":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            ) if body.strip() else {}
            if not isinstance(body_dict, dict):
                raise BadRequestError("INVALID_JSON", "Request body must be a JSON object.")
            raw_case_ids = body_dict.get("case_ids")
            if raw_case_ids is not None and not isinstance(raw_case_ids, list):
                raise BadRequestError("INVALID_CASE_IDS", "case_ids must be an array of case ID strings.")
            case_ids = [str(c) for c in raw_case_ids] if raw_case_ids is not None else None
            includes_private = bool(body_dict.get("includes_private_conversation", False))
            if includes_private:
                engine.policy_manager.validate_eval_request(
                    execution_mode=str(body_dict.get("execution_mode") or "mock_fixture"),
                    explicit_live_opt_in=bool(body_dict.get("explicit_live_opt_in", False)),
                    case_count=1,
                    includes_private_conversation=True,
                )
            run = engine.run_evaluation(
                owner_uid=owner_uid,
                dataset_version=str(body_dict.get("dataset_version") or "dev-v1"),
                split=body_dict.get("split"),
                category=body_dict.get("category"),
                case_ids=case_ids,
                provider_id=str(body_dict.get("provider_id") or "groq"),
                model_id=body_dict.get("model_id"),
                prompt_version=str(body_dict.get("prompt_version") or "default-v1"),
                execution_mode=str(body_dict.get("execution_mode") or "mock_fixture"),
                explicit_live_opt_in=bool(body_dict.get("explicit_live_opt_in", False)),
                baseline_run_id=body_dict.get("baseline_run_id"),
            )
            return run.to_dict()

        if method == "GET" and path == "/v1/evaluations/runs":
            runs = engine.history_repo.list_for_owner(owner_uid, limit=25)
            return {
                "contract_version": "v1",
                "owner_uid": owner_uid,
                "runs": [r.to_dict() for r in runs],
            }

        if method == "GET" and path.startswith("/v1/evaluations/runs/"):
            run_id = path[len("/v1/evaluations/runs/"):].strip("/")
            if not run_id:
                raise BadRequestError("INVALID_RUN_ID", "Evaluation run_id must not be empty.")
            return engine.history_repo.get_for_owner(owner_uid, run_id).to_dict()

        if method == "DELETE" and path == "/v1/evaluations/runs":
            deleted_runs = engine.history_repo.delete_all_for_owner(owner_uid)
            return {
                "contract_version": "v1",
                "owner_uid": owner_uid,
                "deleted_runs": deleted_runs,
            }

        if method == "POST" and path == "/v1/evaluations/reliability":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            ) if body.strip() else {}
            if not isinstance(body_dict, dict):
                raise BadRequestError("INVALID_JSON", "Request body must be a JSON object.")
            report = engine.run_reliability_suite(
                provider_id=str(body_dict.get("provider_id") or "groq"),
                model_id=body_dict.get("model_id"),
            )
            return report.to_dict()

        if method == "GET" and path == "/v1/evaluations/compare":
            dataset_ver = (query.get("dataset_version", ["dev-v1"])[0] or "dev-v1").strip()
            split_val = (query.get("split", ["dev"])[0] or "dev").strip()
            cmp_report = engine.compare_providers(
                owner_uid=owner_uid,
                dataset_version=dataset_ver,
                split=split_val,
            )
            return cmp_report.to_dict()

        if method == "GET" and path == "/v1/evaluations/policy":
            return engine.policy_summary(owner_uid)

        if method == "POST" and path == "/v1/evaluations/policy/approve":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            if not isinstance(body_dict, dict):
                raise BadRequestError("INVALID_JSON", "Request body must be a JSON object.")
            record = engine.submit_human_approval(
                owner_uid=owner_uid,
                approver_uid=str(body_dict.get("approver_uid") or owner_uid),
                human_approved=bool(body_dict.get("human_approved", False)),
                target_provider=str(body_dict.get("target_provider") or ""),
                target_model=str(body_dict.get("target_model") or ""),
                prompt_version=str(body_dict.get("prompt_version") or "default-v1"),
                run_id=str(body_dict.get("run_id") or ""),
                justification=str(body_dict.get("justification") or ""),
                auto_apply=bool(body_dict.get("auto_apply", False)),
            )
            return {
                "contract_version": "v1",
                "approval": record.to_dict(),
            }

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_knowledge_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.knowledge_engine is None:
            raise ServiceUnavailableError(
                "KNOWLEDGE_ENGINE_UNAVAILABLE",
                "Knowledge engine is not enabled in this instance.",
                retryable=False,
            )

        query = parse_qs(urlsplit(raw_path).query)
        engine = self.knowledge_engine

        if method == "GET" and path == "/v1/knowledge/status":
            return engine.get_status(owner_uid)

        if method == "GET" and path == "/v1/knowledge/audit":
            return engine.audit_index_consistency(owner_uid)

        if method == "GET" and path == "/v1/knowledge/collections":
            return {
                "contract_version": "v1",
                "collections": engine.list_collections(owner_uid),
            }

        if method == "POST" and path == "/v1/knowledge/collections":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            col = engine.create_collection(
                owner_uid=owner_uid,
                name=str(body_dict.get("name") or ""),
                description=str(body_dict.get("description") or ""),
                collection_id=body_dict.get("collection_id"),
            )
            return {"contract_version": "v1", "collection": col.to_dict()}

        if path.startswith("/v1/knowledge/collections/"):
            col_id = path[len("/v1/knowledge/collections/") :].strip("/")
            if not col_id:
                raise BadRequestError("INVALID_COLLECTION_ID", "collection_id must not be empty.")
            if method == "PATCH":
                body_dict = parse_and_validate_json_body(
                    body, max_body_bytes=self.settings.max_request_body_bytes
                )
                col = engine.rename_collection(
                    owner_uid=owner_uid,
                    collection_id=col_id,
                    new_name=str(body_dict.get("name") or ""),
                    description=body_dict.get("description"),
                )
                return {"contract_version": "v1", "collection": col.to_dict()}
            if method == "DELETE":
                cascade_docs = (query.get("delete_documents", ["false"])[0] or "false").strip().lower() == "true"
                return engine.delete_collection(
                    owner_uid=owner_uid,
                    collection_id=col_id,
                    delete_documents=cascade_docs,
                )

        if method == "GET" and path == "/v1/knowledge/documents":
            col_filter = (query.get("collection_id", [""])[0] or "").strip() or None
            docs = engine.store.list_documents(owner_uid, collection_id=col_filter, include_inactive=False)
            return {
                "contract_version": "v1",
                "documents": [d.to_dict() for d in docs],
            }

        if method == "POST" and path == "/v1/knowledge/documents/ingest":
            max_ingest_bytes = max(self.settings.max_request_body_bytes, 2 * 1024 * 1024)
            body_dict = parse_and_validate_json_body(body, max_body_bytes=max_ingest_bytes)
            filename = str(body_dict.get("filename") or "").strip()
            if not filename:
                raise BadRequestError("INVALID_FILENAME", "filename is required.")
            raw_b64 = body_dict.get("content_base64")
            raw_text = body_dict.get("content_text")
            if isinstance(raw_b64, str) and raw_b64.strip():
                try:
                    raw_bytes = base64.b64decode(raw_b64, validate=True)
                except Exception as exc:
                    raise BadRequestError("INVALID_BASE64", "content_base64 is not valid base64.") from exc
            elif isinstance(raw_text, str):
                raw_bytes = raw_text.encode("utf-8")
            else:
                raise BadRequestError("MISSING_DOCUMENT_CONTENT", "Provide content_base64 or content_text.")

            result = engine.ingest_document(
                owner_uid=owner_uid,
                filename=filename,
                raw_bytes=raw_bytes,
                mime_type=body_dict.get("mime_type"),
                explicit_format=body_dict.get("explicit_format"),
                collection_id=body_dict.get("collection_id"),
                title_override=body_dict.get("title"),
                doc_id_to_update=body_dict.get("doc_id_to_update"),
            )
            return result.to_dict()

        if path.startswith("/v1/knowledge/documents/"):
            sub = path[len("/v1/knowledge/documents/") :].strip("/")
            if method == "POST" and sub.endswith("/reindex"):
                doc_id = sub[: -len("/reindex")].strip("/")
                if not doc_id:
                    raise BadRequestError("INVALID_DOC_ID", "doc_id must not be empty.")
                return engine.reindex_document(owner_uid=owner_uid, doc_id=doc_id).to_dict()
            doc_id = sub
            if not doc_id or "/" in doc_id:
                raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")
            if method == "GET":
                return engine.get_document_detail(owner_uid=owner_uid, doc_id=doc_id)
            if method == "DELETE":
                return engine.delete_document(owner_uid=owner_uid, doc_id=doc_id)

        if method == "POST" and path == "/v1/knowledge/search":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            q_text = str(body_dict.get("query") or "")
            col_id = (body_dict.get("collection_id") or "").strip() or None
            top_k = int(body_dict.get("top_k") or 5)
            return engine.search(
                owner_uid=owner_uid,
                query=q_text,
                collection_id=col_id,
                top_k=top_k,
            ).to_dict()

        if method == "POST" and path == "/v1/knowledge/query":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            q_text = str(body_dict.get("query") or "")
            col_id = (body_dict.get("collection_id") or "").strip() or None
            top_k = int(body_dict.get("top_k") or 5)
            return engine.grounded_query(
                owner_uid=owner_uid,
                query=q_text,
                collection_id=col_id,
                top_k=top_k,
            ).to_dict()

        if method == "GET" and path == "/v1/knowledge/evaluate/datasets":
            from app.knowledge.evaluation import KnowledgeEvaluationAdapter

            return {
                "contract_version": "v1",
                "datasets": KnowledgeEvaluationAdapter().list_datasets(),
            }

        if method == "POST" and path == "/v1/knowledge/evaluate":
            from app.knowledge.evaluation import KnowledgeEvaluationAdapter
            from app.storage.knowledge_stores import InMemoryKnowledgeStore

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "knowledge-dev-v1").strip()
            try:
                return KnowledgeEvaluationAdapter().evaluate(
                    dataset_version=ds_ver,
                    store_factory=InMemoryKnowledgeStore,
                )
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_memory_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
        idempotency_key: str | None = None,
    ) -> dict[str, Any]:
        if self.memory_engine is None:
            raise ServiceUnavailableError(
                "MEMORY_ENGINE_UNAVAILABLE",
                "Memory intelligence engine is not enabled in this instance.",
                retryable=False,
            )

        query = parse_qs(urlsplit(raw_path).query)
        engine = self.memory_engine

        if method == "GET" and path == "/v1/memory/status":
            return engine.get_status(owner_uid)

        if method == "GET" and path == "/v1/memory/settings":
            return {"contract_version": "v1", "settings": engine.get_settings(owner_uid).to_dict()}

        if method == "PATCH" and path == "/v1/memory/settings":
            body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
            updated = engine.update_settings(
                owner_uid,
                memory_enabled=body_dict.get("memory_enabled"),
                auto_suggest_enabled=body_dict.get("auto_suggest_enabled"),
                auto_save_explicit=body_dict.get("auto_save_explicit"),
                default_retention_policy=body_dict.get("default_retention_policy"),
                allow_procedural_memories=body_dict.get("allow_procedural_memories"),
                allow_sensitive_personal_with_consent=body_dict.get("allow_sensitive_personal_with_consent"),
            )
            return {"contract_version": "v1", "settings": updated.to_dict()}

        if method == "GET" and path == "/v1/memory/items":
            m_type = (query.get("memory_type", [""])[0] or "").strip() or None
            l_state = (query.get("lifecycle_state", [""])[0] or "").strip() or None
            inc_inactive = (query.get("include_inactive", ["false"])[0] or "false").strip().lower() == "true"
            items = engine.list_memories(
                owner_uid,
                memory_type=m_type,
                lifecycle_state=l_state,
                include_inactive=inc_inactive,
            )
            return {"contract_version": "v1", "memories": [m.to_dict() for m in items]}

        if method == "POST" and path == "/v1/memory/items":
            body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
            idem = (idempotency_key or body_dict.get("idempotency_key") or "").strip() or None
            outcome = engine.create_explicit_memory(
                owner_uid=owner_uid,
                content=str(body_dict.get("content") or ""),
                category=body_dict.get("category"),
                memory_type=body_dict.get("memory_type"),
                retention_policy=body_dict.get("retention_policy"),
                pinned=bool(body_dict.get("pinned", False)),
                source_conversation_id=str(body_dict.get("source_conversation_id") or ""),
                idempotency_key=idem,
            )
            return outcome.to_dict()

        if path.startswith("/v1/memory/items/"):
            mem_id = path[len("/v1/memory/items/") :].strip("/")
            if not mem_id or "/" in mem_id:
                raise BadRequestError("INVALID_MEMORY_ID", "memory_id is invalid.")
            if method == "GET":
                rec = engine.store.get_memory(owner_uid, mem_id)
                if rec is None:
                    raise NotFoundError("MEMORY_NOT_FOUND", "Memory item not found.")
                return {"contract_version": "v1", "memory": rec.to_dict()}
            if method == "PATCH":
                body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                rec = engine.update_memory(
                    owner_uid,
                    mem_id,
                    content=body_dict.get("content"),
                    category=body_dict.get("category"),
                    memory_type=body_dict.get("memory_type"),
                    retention_policy=body_dict.get("retention_policy"),
                    pinned=body_dict.get("pinned"),
                    lifecycle_state=body_dict.get("lifecycle_state"),
                )
                return {"contract_version": "v1", "memory": rec.to_dict()}
            if method == "DELETE":
                hard = (query.get("hard_delete", ["true"])[0] or "true").strip().lower() != "false"
                return {"contract_version": "v1", **engine.delete_memory(owner_uid, mem_id, hard_delete=hard)}

        if method == "POST" and path == "/v1/memory/extract":
            body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
            raw_hint = body_dict.get("inferred_hint")
            hint = None
            if isinstance(raw_hint, dict) and raw_hint.get("content"):
                hint = (str(raw_hint.get("category") or "Style"), str(raw_hint.get("content")))
            idem = (idempotency_key or body_dict.get("idempotency_key") or "").strip() or None
            outcome = engine.extract_from_conversation(
                owner_uid=owner_uid,
                user_message=str(body_dict.get("user_message") or ""),
                conversation_id=str(body_dict.get("conversation_id") or ""),
                inferred_hint=hint,
                idempotency_key=idem,
            )
            return outcome.to_dict()

        if method == "POST" and path == "/v1/memory/retrieve":
            body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
            res, bundle = engine.retrieve_memories(
                owner_uid=owner_uid,
                query=str(body_dict.get("query") or ""),
                top_k=int(body_dict.get("top_k") or 6),
            )
            return {**res.to_dict(), "context_bundle": bundle.to_dict()}

        if method == "GET" and path == "/v1/memory/candidates":
            return {
                "contract_version": "v1",
                "candidates": [c.to_dict() for c in engine.list_candidates(owner_uid)],
            }

        if path.startswith("/v1/memory/candidates/"):
            sub = path[len("/v1/memory/candidates/") :].strip("/")
            if method == "POST" and sub.endswith("/approve"):
                cand_id = sub[: -len("/approve")].strip("/")
                body_dict = (
                    parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                    if body.strip()
                    else {}
                )
                return engine.approve_candidate(
                    owner_uid,
                    cand_id,
                    edited_content=body_dict.get("edited_content"),
                    retention_policy=body_dict.get("retention_policy"),
                    pinned=bool(body_dict.get("pinned", False)),
                ).to_dict()
            if method == "POST" and sub.endswith("/reject"):
                cand_id = sub[: -len("/reject")].strip("/")
                return {"contract_version": "v1", **engine.reject_candidate(owner_uid, cand_id)}

        if method == "GET" and path == "/v1/memory/conflicts":
            return {
                "contract_version": "v1",
                "conflicts": [c.to_dict() for c in engine.list_conflicts(owner_uid)],
            }

        if path.startswith("/v1/memory/conflicts/") and method == "POST" and path.endswith("/resolve"):
            conf_id = path[len("/v1/memory/conflicts/") : -len("/resolve")].strip("/")
            body_dict = parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
            return {
                "contract_version": "v1",
                **engine.resolve_conflict(
                    owner_uid, conf_id, resolution=str(body_dict.get("resolution") or "")
                ),
            }

        if method == "DELETE" and path == "/v1/memory/all":
            return {"contract_version": "v1", **engine.delete_user_memories(owner_uid)}

        if method == "GET" and path == "/v1/memory/evaluate/datasets":
            from app.memory.evaluation import MemoryEvaluationAdapter

            return {"contract_version": "v1", "datasets": MemoryEvaluationAdapter().list_datasets()}

        if method == "POST" and path == "/v1/memory/evaluate":
            from app.memory.evaluation import MemoryEvaluationAdapter
            from app.storage.memory_stores import InMemoryMemoryStore

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "memory-dev-v1").strip()
            try:
                return MemoryEvaluationAdapter().evaluate(
                    dataset_version=ds_ver,
                    store_factory=InMemoryMemoryStore,
                )
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_conversation_intel_routes(
        self,
        *,
        method: str,
        path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.conversation_intel_engine is None:
            raise ServiceUnavailableError(
                "CONVERSATION_INTEL_UNAVAILABLE",
                "Conversation intelligence engine is not enabled in this instance.",
                retryable=False,
            )

        engine = self.conversation_intel_engine

        if method == "GET" and path == "/v1/conversation-intel/status":
            return engine.get_diagnostics(owner_uid)

        if method == "GET" and path == "/v1/conversation-intel/diagnostics":
            return engine.get_diagnostics(owner_uid)

        if method == "GET" and path == "/v1/conversation-intel/personality-spec":
            return {
                "contract_version": "v1",
                "personality_spec": engine.personality_spec.to_dict(),
            }

        if method == "POST" and path == "/v1/conversation-intel/analyze":
            from app.schemas.contracts import ContextTurn

            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            user_msg = str(body_dict.get("message") or "").strip()
            if not user_msg:
                raise BadRequestError("MISSING_MESSAGE", "message is required.")
            conv_id = str(body_dict.get("conversation_id") or "conv_preview").strip()
            raw_hist = body_dict.get("history") or []
            if not isinstance(raw_hist, list):
                raise BadRequestError("INVALID_HISTORY", "history must be an array.")
            turns: list[ContextTurn] = []
            for h in raw_hist[-12:]:
                if isinstance(h, dict):
                    r = str(h.get("role") or "").strip().lower()
                    c = str(h.get("content") or "").strip()
                    if r in {"user", "assistant"} and c:
                        turns.append(ContextTurn(role=r, content=c))
            analysis = engine.analyze_only(
                owner_uid=owner_uid,
                conversation_id=conv_id,
                user_message=user_msg,
                history=tuple(turns),
                preferred_language=body_dict.get("preferred_language"),
                from_voice=bool(body_dict.get("from_voice", False)),
                spoken_output=bool(body_dict.get("spoken_output", False)),
                concise_requested=bool(body_dict.get("concise_requested", False)),
            )
            return {
                "contract_version": "v1",
                "conversation_id": conv_id,
                "analysis": analysis.to_dict(),
            }

        if method == "POST" and path == "/v1/conversation-intel/correct-emotion":
            from app.conversation_intel.models import EmotionCategory

            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            conv_id = str(body_dict.get("conversation_id") or "").strip()
            if not conv_id:
                raise BadRequestError("INVALID_CONVERSATION_ID", "conversation_id is required.")
            raw_emo = str(body_dict.get("corrected_emotion") or "").strip().lower()
            try:
                emotion_cat = EmotionCategory(raw_emo)
            except ValueError as exc:
                raise BadRequestError("INVALID_EMOTION_CATEGORY", f"Unknown emotion category '{raw_emo}'.") from exc
            note = str(body_dict.get("note") or "Explicit user emotion correction").strip()
            return {
                "contract_version": "v1",
                **engine.record_user_emotion_correction(
                    owner_uid=owner_uid,
                    conversation_id=conv_id,
                    corrected_emotion=emotion_cat,
                    note=note,
                ),
            }

        if method == "GET" and path == "/v1/conversation-intel/evaluate/datasets":
            from app.conversation_intel.evaluation import EmotionalAndConversationEvaluationSuite

            return {
                "contract_version": "v1",
                "datasets": EmotionalAndConversationEvaluationSuite().list_datasets(),
            }

        if method == "POST" and path == "/v1/conversation-intel/evaluate":
            from app.conversation_intel.evaluation import EmotionalAndConversationEvaluationSuite

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "phase34-dev-v1").strip()
            try:
                return EmotionalAndConversationEvaluationSuite().evaluate(dataset_version=ds_ver)
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_agent_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
        idempotency_key: str | None = None,
    ) -> dict[str, Any]:
        if self.agent_engine is None:
            raise ServiceUnavailableError(
                "AGENT_ENGINE_UNAVAILABLE",
                "Agent orchestration engine is not enabled in this instance.",
                retryable=False,
            )

        engine = self.agent_engine

        if method == "GET" and path == "/v1/agent/diagnostics":
            return engine.get_diagnostics(owner_uid)

        if method == "GET" and path == "/v1/agent/tools":
            return {"contract_version": "v1", "tools": engine.list_tools()}

        if method == "POST" and path == "/v1/agent/classify":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            msg = str(body_dict.get("message") or "").strip()
            res = engine.classify(
                user_message=msg,
                has_recent_context=bool(body_dict.get("has_recent_context", False)),
                last_assistant_asked_confirmation=bool(
                    body_dict.get("last_assistant_asked_confirmation", False)
                ),
            )
            return {"contract_version": "v1", "classification": res.to_dict()}

        if method == "POST" and path == "/v1/agent/plan":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            msg = str(body_dict.get("message") or "").strip()
            conv_id = str(body_dict.get("conversation_id") or "conv_agent").strip()
            assert_no_client_uid_spoofing(
                owner_uid,
                body_dict.get("owner_uid") or body_dict.get("uid"),
            )
            proposed = body_dict.get("proposed_steps")
            out = engine.plan_only(
                owner_uid=owner_uid,
                conversation_id=conv_id,
                user_message=msg,
                proposed_steps=proposed,
            )
            return {"contract_version": "v1", **out}

        if method == "GET" and path == "/v1/agent/tasks":
            return {"contract_version": "v1", "tasks": engine.list_tasks(owner_uid)}

        if method == "POST" and path == "/v1/agent/tasks":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            assert_no_client_uid_spoofing(
                owner_uid,
                body_dict.get("owner_uid") or body_dict.get("uid"),
            )
            msg = str(body_dict.get("message") or "").strip()
            conv_id = str(body_dict.get("conversation_id") or "conv_agent").strip()
            proposed = body_dict.get("proposed_steps")
            auto_exec = bool(body_dict.get("auto_execute", True))
            out = engine.submit_task(
                owner_uid=owner_uid,
                conversation_id=conv_id,
                user_message=msg,
                proposed_steps=proposed,
                idempotency_key=idempotency_key or body_dict.get("idempotency_key"),
                auto_execute=auto_exec,
            )
            return {"contract_version": "v1", **out}

        if path.startswith("/v1/agent/tasks/"):
            sub = path[len("/v1/agent/tasks/") :].strip("/")
            if method == "GET" and "/" not in sub and sub:
                return {"contract_version": "v1", "task": engine.get_task(owner_uid, sub)}
            if method == "POST" and sub.endswith("/confirm"):
                task_id = sub[: -len("/confirm")].strip("/")
                body_dict = parse_and_validate_json_body(
                    body, max_body_bytes=self.settings.max_request_body_bytes
                )
                assert_no_client_uid_spoofing(
                    owner_uid,
                    body_dict.get("owner_uid") or body_dict.get("uid"),
                )
                task_dict = engine.confirm_task(
                    owner_uid=owner_uid,
                    task_id=task_id,
                    confirmation_id=str(body_dict.get("confirmation_id") or "").strip(),
                    approved=bool(body_dict.get("approved", False)),
                    approver_role=str(body_dict.get("approver_role") or "user"),
                    proposed_by_model=bool(body_dict.get("proposed_by_model", False)),
                )
                return {"contract_version": "v1", "task": task_dict}
            if method == "POST" and sub.endswith("/cancel"):
                task_id = sub[: -len("/cancel")].strip("/")
                return {"contract_version": "v1", "task": engine.cancel_task(owner_uid=owner_uid, task_id=task_id)}
            if method == "POST" and sub.endswith("/retry"):
                task_id = sub[: -len("/retry")].strip("/")
                return {"contract_version": "v1", "task": engine.retry_task(owner_uid=owner_uid, task_id=task_id)}

        if method == "GET" and path == "/v1/agent/evaluate/datasets":
            from app.agent.evaluation import AgentEvaluationAdapter

            return {"contract_version": "v1", "datasets": AgentEvaluationAdapter().list_datasets()}

        if method == "POST" and path == "/v1/agent/evaluate":
            from app.agent.evaluation import AgentEvaluationAdapter

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "phase35-agent-dev-v1").strip()
            try:
                return AgentEvaluationAdapter().evaluate(dataset_version=ds_ver)
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_orchestration_routes(
        self,
        *,
        method: str,
        path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if method == "GET" and path == "/v1/orchestration/inventory":
            return {
                **self.registry.build_unified_inventory(),
                "usage_summary": self.usage_controller.get_user_summary(owner_uid),
            }

        if method == "GET" and path == "/v1/orchestration/models":
            return {
                "contract_version": "v1",
                "models": [m.to_dict() for m in self.registry.model_registry.list_models()],
            }

        if method == "POST" and path == "/v1/orchestration/recommend":
            from app.providers.routing import RoutingPolicyInput, TaskRoutingPolicyEngine

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            if not isinstance(body_dict, dict):
                raise BadRequestError("INVALID_JSON", "Request body must be a JSON object.")
            raw_caps = body_dict.get("required_capabilities") or ()
            if not isinstance(raw_caps, list | tuple):
                raise BadRequestError("INVALID_CAPABILITIES", "required_capabilities must be an array.")
            policy_input = RoutingPolicyInput(
                task_type=str(body_dict.get("task_type") or "general_conversation"),
                required_capabilities=tuple(str(c) for c in raw_caps),
                estimated_input_tokens=int(body_dict.get("estimated_input_tokens") or 512),
                prefer_low_latency=bool(body_dict.get("prefer_low_latency", False)),
                allow_paid_tiers=bool(body_dict.get("allow_paid_tiers", False)),
                budget_remaining_ratio=float(body_dict.get("budget_remaining_ratio", 1.0)),
                preferred_provider=body_dict.get("preferred_provider"),
                preferred_model=body_dict.get("preferred_model"),
                active_production_provider="gemini",
                # Phase 36 safety lock: never enable silent auto-switching via HTTP request alone
                allow_automatic_switching=False,
                model_suggested_provider=body_dict.get("model_suggested_provider"),
            )
            decision = TaskRoutingPolicyEngine(
                self.registry,
                self.registry.model_registry,
            ).evaluate(policy_input)
            return decision.to_dict()

        if method == "GET" and path == "/v1/orchestration/evaluate/datasets":
            from app.evaluation.orchestration_eval import OrchestrationEvaluationAdapter

            return {
                "contract_version": "v1",
                "datasets": OrchestrationEvaluationAdapter().list_datasets(),
            }

        if method == "POST" and path == "/v1/orchestration/evaluate":
            from app.evaluation.orchestration_eval import OrchestrationEvaluationAdapter

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "orchestration-dev-v1").strip()
            try:
                return OrchestrationEvaluationAdapter().evaluate(
                    dataset_version=ds_ver,
                    registry=self.registry,
                )
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_research_routes(
        self,
        *,
        method: str,
        path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.research_engine is None:
            raise ServiceUnavailableError(
                "RESEARCH_ENGINE_UNAVAILABLE",
                "Research intelligence engine is not enabled in this instance.",
                retryable=False,
            )

        engine = self.research_engine

        if method == "GET" and path in {"/v1/research/status", "/v1/research/diagnostics"}:
            return engine.get_diagnostics(owner_uid)

        if method == "POST" and path == "/v1/research/investigate":
            from app.schemas.contracts import ContextTurn

            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            assert_no_client_uid_spoofing(
                owner_uid,
                body_dict.get("owner_uid") or body_dict.get("uid"),
            )
            query_text = str(body_dict.get("query") or "").strip()
            if not query_text:
                raise BadRequestError("MISSING_QUERY", "query is required.")
            raw_hist = body_dict.get("history") or []
            turns: list[ContextTurn] = []
            if isinstance(raw_hist, list):
                for h in raw_hist[-8:]:
                    if isinstance(h, dict):
                        r = str(h.get("role") or "").strip().lower()
                        c = str(h.get("content") or "").strip()
                        if r in {"user", "assistant"} and c:
                            turns.append(ContextTurn(role=r, content=c))
            raw_supplied = body_dict.get("user_supplied_sources") or ()
            supplied = tuple(s for s in raw_supplied if isinstance(s, dict)) if isinstance(raw_supplied, list) else ()
            result = engine.investigate(
                owner_uid=owner_uid,
                query=query_text,
                task_id=body_dict.get("task_id"),
                history=tuple(turns),
                active_topic_hint=body_dict.get("active_topic_hint"),
                user_supplied_sources=supplied,
                force_research=bool(body_dict.get("force_research", False)),
                pre_cancelled=bool(body_dict.get("pre_cancelled", False)),
            )
            return result.to_dict()

        if method == "POST" and path == "/v1/research/cancel":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            tid = str(body_dict.get("task_id") or "").strip()
            if not tid:
                raise BadRequestError("MISSING_TASK_ID", "task_id is required.")
            try:
                return {"contract_version": "v1", **engine.cancel_task(owner_uid, tid)}
            except PermissionError as exc:
                raise ForbiddenError("RESEARCH_FORBIDDEN", str(exc)) from exc

        if method == "GET" and path == "/v1/research/proposals":
            return {
                "contract_version": "v1",
                "proposals": [p.to_dict() for p in engine.list_proposals(owner_uid)],
            }

        if method == "POST" and path == "/v1/research/proposals/propose":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            tid = str(body_dict.get("task_id") or "").strip()
            if not tid:
                raise BadRequestError("MISSING_TASK_ID", "task_id is required.")
            try:
                prop = engine.propose_knowledge_ingestion(owner_uid, tid)
                return {"contract_version": "v1", "proposal": prop.to_dict()}
            except KeyError as exc:
                raise NotFoundError("RESEARCH_TASK_NOT_FOUND", str(exc)) from exc
            except PermissionError as exc:
                raise ForbiddenError("RESEARCH_FORBIDDEN", str(exc)) from exc
            except ValueError as exc:
                raise BadRequestError("PROPOSAL_REJECTED", str(exc)) from exc

        if method == "POST" and path == "/v1/research/proposals/approve":
            body_dict = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            pid = str(body_dict.get("proposal_id") or "").strip()
            if not pid:
                raise BadRequestError("MISSING_PROPOSAL_ID", "proposal_id is required.")
            try:
                prop = engine.approve_knowledge_ingestion(
                    owner_uid=owner_uid,
                    proposal_id=pid,
                    approved=bool(body_dict.get("approved", False)),
                    collection_id=body_dict.get("collection_id"),
                )
                return {"contract_version": "v1", "proposal": prop.to_dict()}
            except KeyError as exc:
                raise NotFoundError("PROPOSAL_NOT_FOUND", str(exc)) from exc
            except PermissionError as exc:
                raise ForbiddenError("PROPOSAL_FORBIDDEN", str(exc)) from exc

        if method == "GET" and path == "/v1/research/evaluate/datasets":
            from app.research.evaluation import ResearchEvaluationEngine

            return {
                "contract_version": "v1",
                "datasets": ResearchEvaluationEngine().list_datasets(),
            }

        if method == "POST" and path == "/v1/research/evaluate":
            from app.research.evaluation import ResearchEvaluationEngine

            body_dict = (
                parse_and_validate_json_body(body, max_body_bytes=self.settings.max_request_body_bytes)
                if body.strip()
                else {}
            )
            ds_ver = str(body_dict.get("dataset_version") or "research-dev-v1").strip()
            try:
                return ResearchEvaluationEngine().evaluate(dataset_version=ds_ver)
            except ValueError as exc:
                raise BadRequestError("INVALID_EVAL_DATASET", str(exc)) from exc

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_teacher_council_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.teacher_council_engine is None:
            raise ServiceUnavailableError(
                "TEACHER_COUNCIL_UNAVAILABLE",
                "Teacher Council engine is not enabled in this instance.",
                retryable=False,
            )

        from app.teacher_council.models import (
            ExperimentStatus,
            QualityStatus,
            TeacherTaskKind,
        )

        engine = self.teacher_council_engine
        query = parse_qs(urlsplit(raw_path).query)

        def _json_obj() -> dict[str, Any]:
            if not body.strip():
                return {}
            parsed = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            assert_no_client_uid_spoofing(
                owner_uid,
                parsed.get("owner_uid") or parsed.get("uid"),
            )
            return parsed

        def _parse_float(raw: Any, default: float, field_name: str) -> float:
            if raw is None:
                return default
            if isinstance(raw, bool):
                raise BadRequestError("INVALID_NUMERIC_FIELD", f"Field '{field_name}' must be a valid number.")
            try:
                return float(raw)
            except (TypeError, ValueError) as exc:
                raise BadRequestError("INVALID_NUMERIC_FIELD", f"Field '{field_name}' must be a valid number.") from exc

        if method == "GET" and path == "/v1/teacher-council/status":
            return engine.get_status(owner_uid)

        if method == "GET" and path == "/v1/teacher-council/providers":
            return {
                "contract_version": "v1",
                **engine.teacher_registry.summary(),
            }

        if method == "GET" and path == "/v1/teacher-council/budget":
            return {
                "contract_version": "v1",
                "budget": engine.cost_controller.get_summary(owner_uid),
            }

        if method == "PATCH" and path == "/v1/teacher-council/budget":
            data = _json_obj()
            engine.cost_controller.update_config(
                owner_uid,
                daily_budget_usd=(
                    _parse_float(data.get("daily_budget_usd"), 0.0, "daily_budget_usd")
                    if data.get("daily_budget_usd") is not None
                    else None
                ),
                monthly_budget_usd=(
                    _parse_float(data.get("monthly_budget_usd"), 0.0, "monthly_budget_usd")
                    if data.get("monthly_budget_usd") is not None
                    else None
                ),
                max_daily_requests=data.get("max_daily_requests"),
                max_tokens_per_request=data.get("max_tokens_per_request"),
                allow_private_conversation_learning=data.get("allow_private_conversation_learning"),
            )
            return {
                "contract_version": "v1",
                "budget": engine.cost_controller.get_summary(owner_uid),
            }

        if method == "POST" and path == "/v1/teacher-council/tasks/run":
            data = _json_obj()
            raw_kind = str(data.get("task_kind") or TeacherTaskKind.MULTI_TEACHER_COMPARISON.value).strip().upper()
            try:
                task_kind = TeacherTaskKind(raw_kind)
            except ValueError as exc:
                raise BadRequestError("INVALID_TASK_KIND", f"Unknown teacher task_kind '{raw_kind}'.") from exc
            raw_teachers = data.get("teacher_ids")
            teachers = (
                tuple(str(t) for t in raw_teachers)
                if isinstance(raw_teachers, list) and raw_teachers
                else ("openai_teacher", "claude_teacher")
            )
            return engine.run_learning_task(
                owner_uid=owner_uid,
                prompt=str(data.get("prompt") or ""),
                category=str(data.get("category") or "general_conversation"),
                task_kind=task_kind,
                teacher_ids=teachers,
                language=str(data.get("language") or "en"),
                requires_factual_verification=bool(data.get("requires_factual_verification", False)),
                includes_private_conversation=bool(data.get("includes_private_conversation", False)),
                explicit_user_opt_in=bool(data.get("explicit_user_opt_in", False)),
                source_origin=str(data.get("source_origin") or "synthetic_learning_prompt"),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                auto_curate_top_candidate=bool(data.get("auto_curate_top_candidate", True)),
                task_id=data.get("task_id"),
                pre_cancelled=bool(data.get("pre_cancelled", False)),
            )

        if method == "POST" and path == "/v1/teacher-council/tasks/cancel":
            data = _json_obj()
            tid = str(data.get("task_id") or "").strip()
            if not tid:
                raise BadRequestError("MISSING_TASK_ID", "task_id is required.")
            try:
                return {"contract_version": "v1", **engine.coordinator.cancel_task(owner_uid, tid)}
            except PermissionError as exc:
                raise ForbiddenError("TEACHER_TASK_FORBIDDEN", str(exc)) from exc

        if method == "GET" and path == "/v1/teacher-council/candidates":
            items = engine.curation_engine.list_candidates(
                owner_uid,
                status=(query.get("status", [""])[0] or "").strip() or None,
                category=(query.get("category", [""])[0] or "").strip() or None,
                dataset_version=(query.get("dataset_version", [""])[0] or "").strip() or None,
            )
            return {"contract_version": "v1", "candidates": [c.to_dict() for c in items]}

        if method == "POST" and path == "/v1/teacher-council/candidates/review":
            data = _json_obj()
            cid = str(data.get("candidate_id") or "").strip()
            raw_dec = str(data.get("decision") or "").strip().upper()
            try:
                decision = QualityStatus(raw_dec)
            except ValueError as exc:
                raise BadRequestError("INVALID_QUALITY_DECISION", f"Unknown decision '{raw_dec}'.") from exc
            assert_no_client_uid_spoofing(owner_uid, data.get("reviewer_uid"))
            reviewer = str(data.get("reviewer_uid") or owner_uid)
            updated = engine.curation_engine.review_candidate(
                owner_uid=owner_uid,
                candidate_id=cid,
                reviewer_uid=reviewer,
                decision=decision,
                corrected_response=data.get("corrected_response"),
                rejection_reason=data.get("rejection_reason"),
            )
            return {"contract_version": "v1", "candidate": updated.to_dict()}

        if method == "GET" and path == "/v1/teacher-council/datasets":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            return {"contract_version": "v1", **engine.curation_engine.get_dataset_summary(owner_uid, ds_ver)}

        if method == "GET" and path == "/v1/teacher-council/datasets/export":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            return {"contract_version": "v1", **engine.curation_engine.export_approved_jsonl(owner_uid, ds_ver)}

        if method == "GET" and path == "/v1/teacher-council/experiments":
            exps = engine.experiment_manager.list_experiments(owner_uid)
            return {"contract_version": "v1", "experiments": [e.to_dict() for e in exps]}

        if method == "POST" and path == "/v1/teacher-council/experiments":
            data = _json_obj()
            exp = engine.experiment_manager.create_experiment(
                owner_uid=owner_uid,
                name=str(data.get("name") or ""),
                base_model_id=str(data.get("base_model_id") or "yuzin-candidate-7b"),
                base_model_version=str(data.get("base_model_version") or "v1.0"),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                training_method=str(data.get("training_method") or "LORA"),
                max_budget_usd=_parse_float(data.get("max_budget_usd"), 15.0, "max_budget_usd"),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/experiments/dry-run":
            data = _json_obj()
            exp = engine.experiment_manager.run_dry_run_and_compare(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                baseline_score=_parse_float(data.get("baseline_score"), 0.78, "baseline_score"),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/experiments/status":
            data = _json_obj()
            raw_st = str(data.get("status") or "").strip().upper()
            try:
                target = ExperimentStatus(raw_st)
            except ValueError as exc:
                raise BadRequestError("INVALID_EXPERIMENT_STATUS", f"Unknown status '{raw_st}'.") from exc
            exp = engine.experiment_manager.update_status(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                target_status=target,
                reason=str(data.get("reason") or ""),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "GET" and path == "/v1/teacher-council/models":
            models = engine.model_registry.list_models(owner_uid)
            return {"contract_version": "v1", "models": [m.to_dict() for m in models]}

        if method == "POST" and path == "/v1/teacher-council/models":
            data = _json_obj()
            entry = engine.model_registry.register_candidate(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                model_version=str(data.get("model_version") or ""),
                base_model_id=str(data.get("base_model_id") or "yuzin-candidate-7b"),
                experiment_id=str(data.get("experiment_id") or ""),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                deployment_target=str(data.get("deployment_target") or "staging_candidate"),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/evaluate":
            data = _json_obj()
            aid = str(data.get("model_artifact_id") or "")
            engine.model_registry.start_evaluation(owner_uid=owner_uid, model_artifact_id=aid)
            entry = engine.model_registry.record_evaluation(
                owner_uid=owner_uid,
                model_artifact_id=aid,
                eval_report_id=str(data.get("eval_report_id") or ""),
                eval_overall_score=_parse_float(data.get("eval_overall_score"), 0.0, "eval_overall_score"),
                safety_passed=bool(data.get("safety_passed", False)),
                regression_passed=bool(data.get("regression_passed", False)),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/submit-approval":
            data = _json_obj()
            entry = engine.model_registry.submit_for_human_approval(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/approve":
            data = _json_obj()
            assert_no_client_uid_spoofing(owner_uid, data.get("approver_uid"))
            entry = engine.model_registry.approve_promotion(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                model_version=str(data.get("model_version") or ""),
                eval_report_id=str(data.get("eval_report_id") or ""),
                deployment_target=str(data.get("deployment_target") or ""),
                approver_uid=owner_uid,
                human_approved=bool(data.get("human_approved", False)),
                approval_note=str(data.get("approval_note") or ""),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/reject":
            data = _json_obj()
            assert_no_client_uid_spoofing(owner_uid, data.get("reviewer_uid"))
            entry = engine.model_registry.reject_model(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                reviewer_uid=owner_uid,
                reason=str(data.get("reason") or ""),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/deploy":
            data = _json_obj()
            entry = engine.model_registry.deploy_approved_model(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "POST" and path == "/v1/teacher-council/models/rollback":
            data = _json_obj()
            entry = engine.model_registry.rollback_model(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                reason=str(data.get("reason") or ""),
            )
            return {"contract_version": "v1", "model": entry.to_dict()}

        if method == "GET" and path == "/v1/teacher-council/scheduler":
            return {"contract_version": "v1", **engine.scheduler.get_status(owner_uid)}

        if method == "PATCH" and path == "/v1/teacher-council/scheduler":
            data = _json_obj()
            return {
                "contract_version": "v1",
                **engine.scheduler.configure(
                    owner_uid,
                    enabled=data.get("enabled"),
                    paused=data.get("paused"),
                    worker_configured=data.get("worker_configured"),
                    schedule_hour_utc=data.get("schedule_hour_utc"),
                    schedule_minute_utc=data.get("schedule_minute_utc"),
                    max_teacher_requests_per_run=data.get("max_teacher_requests_per_run"),
                    daily_spend_ceiling_usd=(
                        _parse_float(data.get("daily_spend_ceiling_usd"), 1.0, "daily_spend_ceiling_usd")
                        if data.get("daily_spend_ceiling_usd") is not None
                        else None
                    ),
                    max_run_duration_seconds=(
                        _parse_float(data.get("max_run_duration_seconds"), 120.0, "max_run_duration_seconds")
                        if data.get("max_run_duration_seconds") is not None
                        else None
                    ),
                    retry_limit=data.get("retry_limit"),
                ),
            }

        if method == "POST" and path == "/v1/teacher-council/scheduler/pause":
            return {"contract_version": "v1", **engine.scheduler.pause(owner_uid)}

        if method == "POST" and path == "/v1/teacher-council/scheduler/resume":
            return {"contract_version": "v1", **engine.scheduler.resume(owner_uid)}

        if method == "POST" and path == "/v1/teacher-council/scheduler/run":
            data = _json_obj()
            report = engine.scheduler.run_once(
                owner_uid=owner_uid,
                dataset_version=str(data.get("dataset_version") or "yuzin-daily-sft-v1"),
                run_date_utc=data.get("run_date_utc"),
                force_new_cycle=bool(data.get("force_new_cycle", False)),
            )
            return {"contract_version": "v1", "report": report.to_dict()}

        if method == "GET" and path == "/v1/teacher-council/report/daily":
            reports = engine.scheduler.list_reports(owner_uid)
            return {"contract_version": "v1", "reports": [r.to_dict() for r in reports]}

        if method == "GET" and path == "/v1/teacher-council/evaluate/datasets":
            return {"contract_version": "v1", "datasets": engine.eval_engine.list_datasets()}

        if method == "POST" and path == "/v1/teacher-council/evaluate":
            data = _json_obj()
            return engine.eval_engine.evaluate(
                dataset_version=str(data.get("dataset_version") or "teacher-council-dev-v1")
            )

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")

    def _handle_model_adaptation_routes(
        self,
        *,
        method: str,
        path: str,
        raw_path: str,
        body: bytes,
        owner_uid: str,
    ) -> dict[str, Any]:
        if self.model_adaptation_engine is None:
            raise ServiceUnavailableError(
                "MODEL_ADAPTATION_UNAVAILABLE",
                "Model Adaptation engine is not enabled in this instance.",
                retryable=False,
            )

        from app.model_adaptation.models import AdaptationStrategyType

        engine = self.model_adaptation_engine
        query = parse_qs(urlsplit(raw_path).query)

        def _json_obj() -> dict[str, Any]:
            if not body.strip():
                return {}
            parsed = parse_and_validate_json_body(
                body, max_body_bytes=self.settings.max_request_body_bytes
            )
            assert_no_client_uid_spoofing(
                owner_uid,
                parsed.get("owner_uid") or parsed.get("uid"),
            )
            return parsed

        def _parse_float(raw: Any, default: float, field_name: str) -> float:
            if raw is None:
                return default
            if isinstance(raw, bool):
                raise BadRequestError("INVALID_NUMERIC_FIELD", f"Field '{field_name}' must be a valid number.")
            try:
                return float(raw)
            except (TypeError, ValueError) as exc:
                raise BadRequestError("INVALID_NUMERIC_FIELD", f"Field '{field_name}' must be a valid number.") from exc

        def _parse_strategy(raw: Any, default: AdaptationStrategyType = AdaptationStrategyType.QLORA) -> AdaptationStrategyType:
            if raw is None:
                return default
            val = str(raw).strip().upper()
            try:
                return AdaptationStrategyType(val)
            except ValueError as exc:
                raise BadRequestError("INVALID_STRATEGY", f"Unsupported adaptation strategy '{val}'.") from exc

        if method == "GET" and path == "/v1/model-adaptation/status":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            return engine.get_status(owner_uid, dataset_version=ds_ver)

        if method == "GET" and path == "/v1/model-adaptation/datasets/prepare":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            ratio = _parse_float(query.get("validation_ratio", ["0.2"])[0], 0.2, "validation_ratio")
            bundle = engine.dataset_pipeline.prepare_dataset_bundle(
                owner_uid=owner_uid,
                dataset_version=ds_ver,
                validation_ratio=ratio,
            )
            return {"contract_version": "v1", "dataset": bundle.to_dict(include_rows=False)}

        if method == "GET" and path == "/v1/model-adaptation/datasets/export":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            prefix = (query.get("relative_prefix", [""])[0] or "").strip() or None
            return {
                "contract_version": "v1",
                **engine.dataset_pipeline.export_splits_jsonl(
                    owner_uid=owner_uid,
                    dataset_version=ds_ver,
                    relative_export_prefix=prefix,
                ),
            }

        if method == "POST" and path == "/v1/model-adaptation/datasets/import":
            data = _json_obj()
            ds_ver = str(data.get("dataset_version") or "yuzin-sft-v1").strip()
            rel_path = data.get("relative_path")
            if rel_path is not None:
                res = engine.dataset_pipeline.ingest_jsonl_from_sandbox_file(
                    owner_uid=owner_uid,
                    dataset_version=ds_ver,
                    relative_path=str(rel_path),
                    explicit_user_opt_in=bool(data.get("explicit_user_opt_in", False)),
                )
            else:
                res = engine.dataset_pipeline.ingest_jsonl_rows(
                    owner_uid=owner_uid,
                    dataset_version=ds_ver,
                    raw_jsonl=str(data.get("raw_jsonl") or ""),
                    default_source_origin=str(data.get("default_source_origin") or "curated_import"),
                    explicit_user_opt_in=bool(data.get("explicit_user_opt_in", False)),
                )
            return {"contract_version": "v1", **res}

        if method == "GET" and path == "/v1/model-adaptation/models/catalog":
            return {
                "contract_version": "v1",
                "models": [m.to_dict() for m in engine.model_catalog.list_models()],
            }

        if method == "POST" and path == "/v1/model-adaptation/models/compatibility":
            data = _json_obj()
            rep = engine.model_catalog.assess_compatibility(
                model_id=str(data.get("model_id") or "qwen2.5-7b-instruct"),
                task_domain=str(data.get("task_domain") or "general_conversation"),
                target_language=str(data.get("target_language") or "en"),
                commercial_required=bool(data.get("commercial_required", True)),
                available_vram_gb=_parse_float(data.get("available_vram_gb"), 0.0, "available_vram_gb"),
            )
            return {"contract_version": "v1", "compatibility": rep.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/strategy/recommend":
            data = _json_obj()
            return engine.recommend_strategy_for_model(
                owner_uid=owner_uid,
                model_id=str(data.get("model_id") or "qwen2.5-7b-instruct"),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                knowledge_update_only=bool(data.get("knowledge_update_only", False)),
                has_verified_preference_pairs=bool(data.get("has_verified_preference_pairs", False)),
                synthetic_rewards_verified=bool(data.get("synthetic_rewards_verified", False)),
            )

        if method == "POST" and path == "/v1/model-adaptation/hardware/assess":
            data = _json_obj()
            return engine.assess_hardware_and_cost(
                owner_uid=owner_uid,
                model_id=str(data.get("model_id") or "qwen2.5-7b-instruct"),
                strategy=_parse_strategy(data.get("strategy")),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                target_environment=str(data.get("target_environment") or "host_container"),
                epochs=int(data.get("epochs") or 2),
            )

        if method == "GET" and path == "/v1/model-adaptation/experiments":
            exps = engine.experiment_manager.list_experiments(owner_uid)
            return {"contract_version": "v1", "experiments": [e.to_dict() for e in exps]}

        if method == "POST" and path == "/v1/model-adaptation/experiments":
            data = _json_obj()
            exp = engine.experiment_manager.create_experiment(
                owner_uid=owner_uid,
                name=str(data.get("name") or ""),
                base_model_id=str(data.get("base_model_id") or "qwen2.5-7b-instruct"),
                dataset_version=str(data.get("dataset_version") or "yuzin-sft-v1"),
                strategy=_parse_strategy(data.get("strategy")),
                max_budget_usd=_parse_float(data.get("max_budget_usd"), 15.0, "max_budget_usd"),
                max_steps=int(data.get("max_steps") or 200),
                learning_rate=_parse_float(data.get("learning_rate"), 2e-4, "learning_rate"),
                lora_rank=int(data.get("lora_rank") or 16),
                epochs=int(data.get("epochs") or 2),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/experiments/approve":
            data = _json_obj()
            assert_no_client_uid_spoofing(owner_uid, data.get("approver_uid"))
            exp = engine.experiment_manager.approve_execution(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                approver_uid=owner_uid,
                human_approved=bool(data.get("human_approved", False)),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/experiments/run":
            data = _json_obj()
            exp = engine.experiment_manager.run_controlled_execution(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                allow_dry_run_only=bool(data.get("allow_dry_run_only", True)),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/experiments/cancel":
            data = _json_obj()
            exp = engine.experiment_manager.cancel_experiment(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                reason=str(data.get("reason") or ""),
            )
            return {"contract_version": "v1", "experiment": exp.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/evaluate":
            data = _json_obj()
            report = engine.evaluation_engine.evaluate_baseline_vs_candidate(
                owner_uid=owner_uid,
                experiment_id=str(data.get("experiment_id") or ""),
                baseline_model_id=str(data.get("baseline_model_id") or "qwen2.5-7b-instruct"),
                candidate_model_id=str(data.get("candidate_model_id") or "yuzin-candidate-lora"),
                candidate_artifact_id=data.get("candidate_artifact_id"),
                independent_evaluator_id=str(data.get("independent_evaluator_id") or "phase31_deterministic_eval_judge"),
                split=str(data.get("split") or "held_out"),
            )
            return {"contract_version": "v1", "report": report.to_dict()}

        if method == "GET" and path == "/v1/model-adaptation/candidates":
            items = engine.candidate_registry.list_candidates(owner_uid)
            return {"contract_version": "v1", "candidates": [c.to_dict() for c in items]}

        if method == "POST" and path == "/v1/model-adaptation/candidates/register":
            data = _json_obj()
            exp = engine.experiment_manager.get_experiment(owner_uid, str(data.get("experiment_id") or ""))
            cand = engine.candidate_registry.register_candidate(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                model_version=str(data.get("model_version") or ""),
                experiment=exp,
                artifact_sha256=str(data.get("artifact_sha256") or ""),
                deployment_target=str(data.get("deployment_target") or "staging_candidate"),
            )
            return {"contract_version": "v1", "candidate": cand.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/candidates/verify-checksum":
            data = _json_obj()
            res = engine.candidate_registry.verify_artifact_checksum(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                observed_sha256=str(data.get("observed_sha256") or ""),
            )
            return {"contract_version": "v1", **res}

        if method == "POST" and path == "/v1/model-adaptation/candidates/approve":
            data = _json_obj()
            assert_no_client_uid_spoofing(owner_uid, data.get("approver_uid"))
            cand = engine.candidate_registry.approve_promotion(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                model_version=str(data.get("model_version") or ""),
                eval_report_id=str(data.get("eval_report_id") or ""),
                deployment_target=str(data.get("deployment_target") or "staging_candidate"),
                approver_uid=owner_uid,
                human_approved=bool(data.get("human_approved", False)),
                approval_note=str(data.get("approval_note") or ""),
            )
            return {"contract_version": "v1", "candidate": cand.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/candidates/deploy":
            data = _json_obj()
            cand = engine.candidate_registry.deploy_approved_candidate(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
            )
            return {"contract_version": "v1", "candidate": cand.to_dict()}

        if method == "POST" and path == "/v1/model-adaptation/candidates/rollback":
            data = _json_obj()
            cand = engine.candidate_registry.rollback_candidate(
                owner_uid=owner_uid,
                model_artifact_id=str(data.get("model_artifact_id") or ""),
                reason=str(data.get("reason") or ""),
            )
            return {"contract_version": "v1", "candidate": cand.to_dict()}

        if method == "GET" and path == "/v1/model-adaptation/specialization":
            ds_ver = (query.get("dataset_version", ["yuzin-sft-v1"])[0] or "yuzin-sft-v1").strip()
            cands = engine.candidate_registry.list_candidates(owner_uid)
            profiles = engine.specialization_planner.build_specialization_profiles(
                owner_uid=owner_uid,
                dataset_version=ds_ver,
                registered_candidate_count=len(cands),
            )
            return {
                "contract_version": "v1",
                "profiles": [p.to_dict() for p in profiles],
                "adapter_architecture": engine.specialization_planner.compare_adapter_architectures().to_dict(),
            }

        raise NotFoundError("ROUTE_NOT_FOUND", f"No route matches {method} {path}.")






