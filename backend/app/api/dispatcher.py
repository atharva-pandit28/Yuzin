from __future__ import annotations

import base64
from dataclasses import dataclass, field
import json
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

    def shutdown(self, wait: bool = False) -> None:
        self.orchestrator.shutdown(wait=wait)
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
        return {
            "usage_records_deleted": usage_deleted,
            "ownership_records_deleted": ownership_deleted,
            "eval_runs_deleted": eval_runs_deleted,
            "eval_approvals_deleted": eval_approvals_deleted,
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
        request_id = raw_req_id[:64] if raw_req_id else f"req_{uuid.uuid4().hex[:16]}"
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


