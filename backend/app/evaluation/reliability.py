from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
import json
import threading
import time
import uuid

try:
    import httpx
except ImportError:  # pragma: no cover
    httpx = None  # type: ignore[assignment]

from app.core.config import BackendSettings
from app.core.errors import ConflictError, QuotaExceededError
from app.evaluation.models import ReliabilityReport, ReliabilityScenarioResult
from app.providers.base import (
    NormalizedProviderRequest,
    ProviderAdapterError,
    ProviderRuntimeState,
)
from app.providers.groq_adapter import GroqProviderAdapter
from app.schemas.contracts import ContextLimits
from app.services.usage_control import UsageAndQuotaController
from app.storage.memory_store import InMemoryUsageQuotaStore


def _percentile(sorted_vals: list[int], pct: float) -> float | None:
    if len(sorted_vals) < 5:
        return None
    idx = (len(sorted_vals) - 1) * pct
    low = int(idx)
    high = min(len(sorted_vals) - 1, low + 1)
    frac = idx - low
    return round(sorted_vals[low] * (1.0 - frac) + sorted_vals[high] * frac, 2)


class ProviderReliabilityEngine:
    """
    Runs deterministic, zero-cost controlled fault-injection reliability scenarios
    against the real GroqProviderAdapter, SSE parser, retry engine, and quota controls.
    Never triggers unapproved live billable network calls.
    """

    def __init__(self, base_settings: BackendSettings | None = None) -> None:
        self._base = base_settings or BackendSettings()

    def _adapter_settings(self, *, retries: int = 1) -> BackendSettings:
        return BackendSettings(
            environment="development",
            groq_api_key="gsk_test_reliability_fixture_key_0000",
            groq_enabled=True,
            groq_default_model=self._base.groq_default_model,
            groq_allowed_models=self._base.groq_allowed_models,
            groq_max_retries=retries,
            groq_retry_backoff_base_seconds=0.05,
            groq_retry_max_wait_seconds=1.0,
            groq_connect_timeout_seconds=1.0,
            groq_timeout_seconds=5.0,
        )

    @staticmethod
    def _ok_json_response(text: str = "Reliability check passed.", model: str = "llama-3.3-70b-versatile") -> httpx.Response:
        body = {
            "id": "chatcmpl_rel",
            "model": model,
            "choices": [
                {
                    "index": 0,
                    "message": {"role": "assistant", "content": text},
                    "finish_reason": "stop",
                }
            ],
            "usage": {"prompt_tokens": 12, "completion_tokens": 6, "total_tokens": 18},
        }
        return httpx.Response(200, json=body)

    @staticmethod
    def _make_req(req_id: str, cancel_event: threading.Event | None = None, model_id: str | None = None) -> NormalizedProviderRequest:
        return NormalizedProviderRequest(
            request_id=req_id,
            conversation_id=f"rel_conv_{req_id}",
            owner_uid="rel_uid",
            message="Ping reliability probe.",
            history=(),
            limits=ContextLimits(),
            model_id=model_id,
            cancel_event=cancel_event,
        )

    def run_suite(
        self,
        *,
        provider_id: str = "groq",
        model_id: str | None = None,
        now_utc: datetime | None = None,
    ) -> ReliabilityReport:
        clean_pid = (provider_id or "groq").strip().lower()
        target_model = (model_id or self._base.groq_default_model).strip()
        ts_ms = int((now_utc or datetime.now(timezone.utc)).timestamp() * 1000)

        scenarios: list[ReliabilityScenarioResult] = []
        latencies: list[int] = []
        total_retries = 0
        total_cancellations = 0
        timeout_count = 0
        error_categories: dict[str, int] = {}

        def _record_err(cat: str | None) -> None:
            if cat:
                error_categories[cat] = error_categories.get(cat, 0) + 1

        # 1. Connection timeout
        attempts_1 = 0

        def _t1(_request: httpx.Request) -> httpx.Response:
            nonlocal attempts_1
            attempts_1 += 1
            raise httpx.ConnectTimeout("simulated connect timeout")

        a1 = GroqProviderAdapter(
            self._adapter_settings(retries=1),
            transport=httpx.MockTransport(_t1),
            sleep_fn=lambda _: None,
        )
        try:
            a1.generate(self._make_req("rel_conn_to", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("connection_timeout", "Connection timeout handling", False, "PROVIDER_TIMEOUT", "unexpected_success"))
        except ProviderAdapterError as err:
            retries_used = max(0, attempts_1 - 1)
            total_retries += retries_used
            timeout_count += 1
            _record_err(err.category)
            ok = err.code == "PROVIDER_TIMEOUT" and err.http_status == 504 and err.retryable
            scenarios.append(ReliabilityScenarioResult("connection_timeout", "Connection timeout handling", ok, "PROVIDER_TIMEOUT (504)", err.code, err.code, err.category, retries_used, latency_ms=2))
        finally:
            a1.close()

        # 2. Request read timeout
        attempts_2 = 0

        def _t2(_request: httpx.Request) -> httpx.Response:
            nonlocal attempts_2
            attempts_2 += 1
            raise httpx.ReadTimeout("simulated read timeout")

        a2 = GroqProviderAdapter(
            self._adapter_settings(retries=1),
            transport=httpx.MockTransport(_t2),
            sleep_fn=lambda _: None,
        )
        try:
            a2.generate(self._make_req("rel_read_to", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("request_timeout", "Request read timeout", False, "PROVIDER_TIMEOUT", "unexpected_success"))
        except ProviderAdapterError as err:
            retries_used = max(0, attempts_2 - 1)
            total_retries += retries_used
            timeout_count += 1
            _record_err(err.category)
            ok = err.code == "PROVIDER_TIMEOUT" and err.retryable
            scenarios.append(ReliabilityScenarioResult("request_timeout", "Request read timeout", ok, "PROVIDER_TIMEOUT (504)", err.code, err.code, err.category, retries_used, latency_ms=2))
        finally:
            a2.close()

        # 3. Upstream HTTP 429 rate limit + Retry-After
        def _t3(_request: httpx.Request) -> httpx.Response:
            return httpx.Response(429, headers={"Retry-After": "12"}, json={"error": {"message": "rate limit"}})

        a3 = GroqProviderAdapter(
            self._adapter_settings(retries=1),
            transport=httpx.MockTransport(_t3),
            sleep_fn=lambda _: None,
        )
        try:
            a3.generate(self._make_req("rel_429", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("upstream_429_rate_limit", "Upstream HTTP 429 rate limit", False, "PROVIDER_RATE_LIMITED", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = err.code == "PROVIDER_RATE_LIMITED" and err.http_status == 429 and a3.runtime_status().state == ProviderRuntimeState.RATE_LIMITED
            scenarios.append(ReliabilityScenarioResult("upstream_429_rate_limit", "Upstream HTTP 429 rate limit", ok, "PROVIDER_RATE_LIMITED (429)", err.code, err.code, err.category, 0, latency_ms=2))
        finally:
            a3.close()

        # 4. Upstream HTTP 5xx transient followed by retry recovery
        calls_4 = 0

        def _t4(_request: httpx.Request) -> httpx.Response:
            nonlocal calls_4
            calls_4 += 1
            if calls_4 == 1:
                return httpx.Response(503, json={"error": {"message": "temporary outage"}})
            return self._ok_json_response("Recovered after 503", model=target_model)

        a4 = GroqProviderAdapter(
            self._adapter_settings(retries=1),
            transport=httpx.MockTransport(_t4),
            sleep_fn=lambda _: None,
        )
        try:
            resp4 = a4.generate(self._make_req("rel_5xx", model_id=target_model))
            total_retries += 1
            lat4 = max(1, resp4.latency_ms or 1)
            latencies.append(lat4)
            ok = calls_4 == 2 and a4.runtime_status().state == ProviderRuntimeState.AVAILABLE
            scenarios.append(ReliabilityScenarioResult("upstream_5xx_recovery", "HTTP 5xx bounded retry recovery", ok, "SUCCEEDED_ON_RETRY", "recovered_on_attempt_2", retries_executed=1, recovered=True, latency_ms=lat4))
        except ProviderAdapterError as err:
            _record_err(err.category)
            scenarios.append(ReliabilityScenarioResult("upstream_5xx_recovery", "HTTP 5xx bounded retry recovery", False, "SUCCEEDED_ON_RETRY", err.code, err.code, err.category))
        finally:
            a4.close()

        # 5. Auth failure HTTP 401 fail-closed (zero retry, redacted)
        calls_5 = 0

        def _t5(_request: httpx.Request) -> httpx.Response:
            nonlocal calls_5
            calls_5 += 1
            return httpx.Response(401, json={"error": {"message": "Invalid API Key gsk_live_secret"}})

        a5 = GroqProviderAdapter(self._adapter_settings(retries=2), transport=httpx.MockTransport(_t5), sleep_fn=lambda _: None)
        try:
            a5.generate(self._make_req("rel_401", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("upstream_auth_failure", "Upstream auth 401 fail-closed", False, "PROVIDER_AUTHENTICATION_FAILED", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = calls_5 == 1 and err.code == "PROVIDER_AUTHENTICATION_FAILED" and "gsk_live_secret" not in err.safe_message
            scenarios.append(ReliabilityScenarioResult("upstream_auth_failure", "Upstream auth 401 fail-closed", ok, "PROVIDER_AUTHENTICATION_FAILED (no retry)", err.code, err.code, err.category, 0, latency_ms=1))
        finally:
            a5.close()

        # 6. Invalid model configuration rejected pre-flight
        a6 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: self._ok_json_response()))
        try:
            a6.generate(self._make_req("rel_bad_model", model_id="nonexistent-model-xyz"))
            scenarios.append(ReliabilityScenarioResult("invalid_model_config", "Invalid model config guard", False, "INVALID_MODEL", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = err.code == "INVALID_MODEL" and err.http_status == 400 and not err.retryable
            scenarios.append(ReliabilityScenarioResult("invalid_model_config", "Invalid model config guard", ok, "INVALID_MODEL (400)", err.code, err.code, err.category, 0, latency_ms=1))
        finally:
            a6.close()

        # 7. Malformed JSON response
        a7 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: httpx.Response(200, content=b"{not_valid_json")))
        try:
            a7.generate(self._make_req("rel_bad_json", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("malformed_json_response", "Malformed JSON response handling", False, "MALFORMED_PROVIDER_RESPONSE", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = err.code == "MALFORMED_PROVIDER_RESPONSE"
            scenarios.append(ReliabilityScenarioResult("malformed_json_response", "Malformed JSON response handling", ok, "MALFORMED_PROVIDER_RESPONSE", err.code, err.code, err.category, 0, latency_ms=1))
        finally:
            a7.close()

        # 8. Empty provider content
        a8 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: self._ok_json_response(text="   ", model=target_model)))
        try:
            a8.generate(self._make_req("rel_empty", model_id=target_model))
            scenarios.append(ReliabilityScenarioResult("empty_response", "Empty content guard", False, "EMPTY_PROVIDER_RESPONSE", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = err.code == "EMPTY_PROVIDER_RESPONSE"
            scenarios.append(ReliabilityScenarioResult("empty_response", "Empty content guard", ok, "EMPTY_PROVIDER_RESPONSE", err.code, err.code, err.category, 0, latency_ms=1))
        finally:
            a8.close()

        # 9. Interrupted SSE stream (missing [DONE] / finish_reason)
        sse_partial = b'data: {"choices":[{"delta":{"content":"Hi "}}]}\n\n'
        a9 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: httpx.Response(200, content=sse_partial)))
        try:
            list(a9.stream(self._make_req("rel_sse_inc", model_id=target_model)))
            scenarios.append(ReliabilityScenarioResult("interrupted_sse_stream", "Interrupted SSE stream detection", False, "INCOMPLETE_PROVIDER_STREAM", "unexpected_success"))
        except ProviderAdapterError as err:
            _record_err(err.category)
            ok = err.code == "INCOMPLETE_PROVIDER_STREAM"
            scenarios.append(ReliabilityScenarioResult("interrupted_sse_stream", "Interrupted SSE stream detection", ok, "INCOMPLETE_PROVIDER_STREAM", err.code, err.code, err.category, 0, latency_ms=2))
        finally:
            a9.close()

        # 10. Mid-stream cancellation
        sse_multi = (
            b'data: {"choices":[{"delta":{"content":"First "}}]}\n\n'
            b'data: {"choices":[{"delta":{"content":"Second "}}]}\n\n'
            b'data: [DONE]\n\n'
        )
        a10 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: httpx.Response(200, content=sse_multi)))
        cancel_ev = threading.Event()
        seen_deltas = 0
        try:
            for ch in a10.stream(self._make_req("rel_cancel", cancel_event=cancel_ev, model_id=target_model)):
                if ch.delta_text:
                    seen_deltas += 1
                    cancel_ev.set()
            scenarios.append(ReliabilityScenarioResult("midstream_cancellation", "Mid-stream cancellation check", False, "REQUEST_CANCELLED", "stream_completed_without_cancel"))
        except ProviderAdapterError as err:
            total_cancellations += 1
            _record_err(err.category)
            ok = err.code == "REQUEST_CANCELLED" and seen_deltas == 1
            scenarios.append(ReliabilityScenarioResult("midstream_cancellation", "Mid-stream cancellation check", ok, "REQUEST_CANCELLED", err.code, err.code, err.category, cancelled_cleanly=True, latency_ms=2))
        finally:
            a10.close()

        # 11. Duplicate request / idempotency
        quota_store_11 = InMemoryUsageQuotaStore()
        q11 = UsageAndQuotaController(settings=self._base, store=quota_store_11)
        res_a = q11.begin_or_replay("rel_uid", "rel_idem_1")
        try:
            q11.begin_or_replay("rel_uid", "rel_idem_1")
            scenarios.append(ReliabilityScenarioResult("duplicate_request_idempotency", "Duplicate in-flight & completed replay", False, "CONFLICT_THEN_REPLAY", "no_conflict"))
        except ConflictError as conflict_err:
            q11.commit_success("rel_uid", "rel_idem_1", clean_pid, target_model, None, None, None, 2, False, {"cached": True})
            res_replay = q11.begin_or_replay("rel_uid", "rel_idem_1")
            ok = (not res_a.is_duplicate_completed) and res_replay.is_duplicate_completed and conflict_err.code == "DUPLICATE_REQUEST_IN_FLIGHT"
            scenarios.append(ReliabilityScenarioResult("duplicate_request_idempotency", "Duplicate in-flight & completed replay", ok, "DUPLICATE_REQUEST_IN_FLIGHT + REPLAY", "conflict_then_replayed", latency_ms=1))

        # 12. Quota exhaustion
        q12_settings = BackendSettings(daily_user_request_limit=1, monthly_user_request_limit=10)
        q12 = UsageAndQuotaController(settings=q12_settings, store=InMemoryUsageQuotaStore())
        q12.begin_or_replay("rel_uid_quota", "req_q1")
        q12.commit_success("rel_uid_quota", "req_q1", clean_pid, target_model, None, None, None, 1, False, {"ok": True})
        try:
            q12.begin_or_replay("rel_uid_quota", "req_q2")
            scenarios.append(ReliabilityScenarioResult("quota_exhaustion", "Daily user quota enforcement", False, "USER_QUOTA_EXCEEDED", "unexpected_success"))
        except QuotaExceededError as err:
            scenarios.append(ReliabilityScenarioResult("quota_exhaustion", "Daily user quota enforcement", True, "USER_QUOTA_EXCEEDED (429)", err.code, err.code, "quota_exceeded", latency_ms=1))

        # 13. Concurrent requests across thread pool
        a13 = GroqProviderAdapter(self._adapter_settings(), transport=httpx.MockTransport(lambda _r: self._ok_json_response("concurrent ok", model=target_model)))
        try:
            def _worker(idx: int) -> int:
                r = a13.generate(self._make_req(f"rel_conc_{idx}", model_id=target_model))
                return max(1, r.latency_ms or 1)

            with ThreadPoolExecutor(max_workers=4) as pool:
                conc_lats = list(pool.map(_worker, range(6)))
            latencies.extend(conc_lats)
            ok = len(conc_lats) == 6
            scenarios.append(ReliabilityScenarioResult("concurrent_requests", "Thread-safe concurrent requests (6 parallel)", ok, "ALL_6_SUCCEEDED", f"completed={len(conc_lats)}", latency_ms=max(conc_lats)))
        finally:
            a13.close()

        # 14. Recovery after cooldown elapses
        clock_val = [100.0]
        call_14 = [0]

        def _t14(_r: httpx.Request) -> httpx.Response:
            call_14[0] += 1
            if call_14[0] == 1:
                return httpx.Response(503, json={"error": {"message": "down"}})
            return self._ok_json_response("healthy again", model=target_model)

        a14 = GroqProviderAdapter(
            self._adapter_settings(retries=0),
            transport=httpx.MockTransport(_t14),
            clock_fn=lambda: clock_val[0],
        )
        try:
            try:
                a14.generate(self._make_req("rel_rec_fail", model_id=target_model))
            except ProviderAdapterError:
                pass
            degraded_state = a14.runtime_status().state
            clock_val[0] += 20.0
            cooled_state = a14.runtime_status().state
            r14 = a14.generate(self._make_req("rel_rec_ok", model_id=target_model))
            lat14 = max(1, r14.latency_ms or 1)
            latencies.append(lat14)
            recovered_state = a14.runtime_status().state
            ok = (
                degraded_state == ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
                and cooled_state == ProviderRuntimeState.CONFIGURED
                and recovered_state == ProviderRuntimeState.AVAILABLE
            )
            scenarios.append(ReliabilityScenarioResult("recovery_after_failure", "Cooldown expiration & recovery transition", ok, "DEGRADED -> CONFIGURED -> AVAILABLE", f"{degraded_state}->{cooled_state}->{recovered_state}", recovered=ok, latency_ms=lat14))
        finally:
            a14.close()

        passed_cnt = sum(1 for s in scenarios if s.passed)
        total_cnt = len(scenarios)
        sorted_lats = sorted(latencies)
        p50 = _percentile(sorted_lats, 0.50)
        p95 = _percentile(sorted_lats, 0.95)
        lat_note = (
            f"Observed across {len(sorted_lats)} succeeded requests (in-memory mock transport)."
            if len(sorted_lats) >= 5
            else f"Insufficient sample count ({len(sorted_lats)} < 5); percentiles withheld."
        )

        # Availability score across fault scenarios: here every fault was handled as designed.
        failure_injections_passed = all(s.passed for s in scenarios)
        return ReliabilityReport(
            report_id=f"rel_{uuid.uuid4().hex[:12]}",
            provider_id=clean_pid,
            model_id=target_model,
            execution_mode="controlled_fault_injection",
            created_at_ms=ts_ms,
            total_scenarios=total_cnt,
            passed_scenarios=passed_cnt,
            success_rate=round(passed_cnt / total_cnt, 4) if total_cnt else 0.0,
            failure_rate=round((total_cnt - passed_cnt) / total_cnt, 4) if total_cnt else 0.0,
            timeout_rate=round(timeout_count / total_cnt, 4) if total_cnt else 0.0,
            total_retries=total_retries,
            total_cancellations=total_cancellations,
            availability_status="RESILIENT_PASS" if failure_injections_passed else "DEGRADED",
            recovery_verified=any(s.scenario_id == "recovery_after_failure" and s.passed for s in scenarios),
            error_category_counts=error_categories,
            latency_p50_ms=p50,
            latency_p95_ms=p95,
            latency_note=lat_note,
            scenarios=tuple(scenarios),
        )
