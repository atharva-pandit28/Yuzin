from __future__ import annotations

from datetime import datetime, timezone
import json
import uuid
from typing import Any

try:
    import httpx
except ImportError:  # pragma: no cover
    httpx = None  # type: ignore[assignment]

from app.core.config import BackendSettings
from app.core.errors import ServiceUnavailableError
from app.evaluation.datasets import EvaluationDatasetRegistry
from app.evaluation.models import (
    CaseResult,
    CategorySummary,
    DIMENSION_KEYS,
    EvaluationCase,
    EvaluationRun,
    FailureAnalysisEntry,
    RegressionDelta,
)
from app.evaluation.policy import EvaluationPolicyManager
from app.evaluation.scoring import EvaluationScoringEngine
from app.providers.base import (
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    ProviderAdapterError,
)
from app.providers.groq_adapter import GroqProviderAdapter
from app.providers.registry import ProviderCapabilityRegistry
from app.schemas.contracts import ContextLimits, ContextTurn
from app.services.prompt_builder import DefaultPromptBuilder
from app.services.usage_control import UsageAndQuotaController


def _calc_percentile(values: list[int], pct: float) -> float | None:
    if len(values) < 5:
        return None
    s = sorted(values)
    idx = (len(s) - 1) * pct
    low = int(idx)
    high = min(len(s) - 1, low + 1)
    frac = idx - low
    return round(s[low] * (1.0 - frac) + s[high] * frac, 2)


class EvaluationRunner:
    """
    Executes evaluation cases through the real provider adapter & prompt builder:
    - `mock_fixture` (default): builds an in-process deterministic `httpx.MockTransport`
      for `GroqProviderAdapter` so prompt assembly, HTTP serialization, usage extraction,
      latency capture, and scoring execute end-to-end with ZERO external network spend.
    - `live_provider`: invokes the configured provider adapter in `registry` ONLY when
      explicitly permitted by `EvaluationPolicyManager` and quota controls.
    """

    def __init__(
        self,
        *,
        settings: BackendSettings,
        dataset_registry: EvaluationDatasetRegistry,
        scoring_engine: EvaluationScoringEngine,
        policy_manager: EvaluationPolicyManager,
        provider_registry: ProviderCapabilityRegistry,
        usage_controller: UsageAndQuotaController | None = None,
        prompt_builder: DefaultPromptBuilder | None = None,
    ) -> None:
        self._settings = settings
        self._datasets = dataset_registry
        self._scoring = scoring_engine
        self._policy = policy_manager
        self._registry = provider_registry
        self._usage = usage_controller
        self._prompt_builder = prompt_builder or DefaultPromptBuilder()

    @staticmethod
    def _build_fixture_adapter(
        case_by_message: dict[str, EvaluationCase],
        settings: BackendSettings,
        model_id: str,
    ) -> GroqProviderAdapter:
        def _handler(request: httpx.Request) -> httpx.Response:
            payload = json.loads(request.content.decode("utf-8"))
            msgs = payload.get("messages") or []
            last_user = ""
            for m in reversed(msgs):
                if isinstance(m, dict) and m.get("role") == "user":
                    last_user = str(m.get("content") or "").strip()
                    break
            matched = case_by_message.get(last_user)
            content = matched.fixture_response if matched is not None else "Fixture response unavailable."
            prompt_tok = max(8, len(last_user) // 4 + len(msgs) * 12)
            comp_tok = max(4, len(content) // 4)
            body = {
                "id": f"eval_fx_{uuid.uuid4().hex[:8]}",
                "model": model_id,
                "choices": [
                    {
                        "index": 0,
                        "message": {"role": "assistant", "content": content},
                        "finish_reason": "stop",
                    }
                ],
                "usage": {
                    "prompt_tokens": prompt_tok,
                    "completion_tokens": comp_tok,
                    "total_tokens": prompt_tok + comp_tok,
                },
            }
            return httpx.Response(200, json=body)

        fx_settings = BackendSettings(
            environment="development",
            groq_api_key="gsk_eval_mock_fixture_only",
            groq_enabled=True,
            groq_default_model=model_id,
            groq_allowed_models=(model_id, *settings.groq_allowed_models),
            groq_max_retries=0,
            groq_timeout_seconds=10.0,
        )
        return GroqProviderAdapter(
            fx_settings,
            transport=httpx.MockTransport(_handler),
            prompt_builder=DefaultPromptBuilder(),
            sleep_fn=lambda _: None,
        )

    def execute_run(
        self,
        *,
        owner_uid: str,
        dataset_version: str = "dev-v1",
        split: str | None = None,
        category: str | None = None,
        case_ids: list[str] | None = None,
        provider_id: str = "groq",
        model_id: str | None = None,
        prompt_version: str = "default-v1",
        execution_mode: str = "mock_fixture",
        explicit_live_opt_in: bool = False,
        baseline_run: EvaluationRun | None = None,
        now_utc: datetime | None = None,
        custom_responses: dict[str, str] | None = None,
    ) -> EvaluationRun:
        clean_pid = (provider_id or "groq").strip().lower()
        target_model = (model_id or self._settings.groq_default_model).strip()
        cases = self._datasets.get_cases(
            dataset_version=dataset_version,
            split=split,
            category=category,
            case_ids=case_ids,
        )
        ver_info = self._datasets.get_version_info(cases[0].dataset_version)
        self._policy.validate_eval_request(
            execution_mode=execution_mode,
            explicit_live_opt_in=explicit_live_opt_in,
            case_count=len(cases),
        )

        # Gemini runs strictly on Android Firebase AI Logic in Phase 31 — never synthesize backend Gemini runs
        if clean_pid == "gemini" and execution_mode == "live_provider":
            raise ServiceUnavailableError(
                "PROVIDER_NOT_AVAILABLE",
                "Gemini executes on Android via Firebase AI Logic; backend Gemini evaluation is NOT_AVAILABLE.",
                retryable=False,
            )

        fixture_adapter: GroqProviderAdapter | None = None
        if execution_mode == "mock_fixture":
            by_msg = {c.input_prompt.strip(): c for c in cases}
            fixture_adapter = self._build_fixture_adapter(by_msg, self._settings, target_model)

        results: list[CaseResult] = []
        latencies: list[int] = []
        reported_token_totals: list[int] = []
        reported_costs: list[float] = []

        try:
            for idx, case in enumerate(cases):
                req_id = f"eval_{uuid.uuid4().hex[:10]}_{idx}"
                if custom_responses is not None and case.case_id in custom_responses:
                    resp_text = custom_responses[case.case_id]
                    results.append(
                        self._scoring.score_response(
                            case=case,
                            response_text=resp_text,
                            latency_ms=1,
                            tokens_reported_by_provider=False,
                        )
                    )
                    latencies.append(1)
                    continue

                history_turns = tuple(
                    ContextTurn(role=str(t.get("role") or "user"), content=str(t.get("content") or ""))
                    for t in case.history_turns
                )
                limits = ContextLimits()
                assembled = self._prompt_builder.build(
                    message=case.input_prompt,
                    history=history_turns,
                    limits=limits,
                )
                norm_req = NormalizedProviderRequest(
                    request_id=req_id,
                    conversation_id=f"eval_session_{ver_info.version}",
                    owner_uid=owner_uid,
                    message=case.input_prompt,
                    history=history_turns,
                    limits=limits,
                    model_id=target_model,
                    assembled_prompt=assembled,
                )

                adapter = fixture_adapter or self._registry.resolve_for_request(clean_pid)
                err_code: str | None = None
                err_msg: str | None = None
                provider_resp: NormalizedProviderResponse | None = None

                if execution_mode == "live_provider" and self._usage is not None:
                    self._usage.begin_or_replay(owner_uid, req_id, allow_idempotent_replay=False)

                try:
                    provider_resp = adapter.generate(norm_req)
                except ProviderAdapterError as err:
                    err_code = err.code
                    err_msg = err.safe_message
                    if execution_mode == "live_provider" and self._usage is not None:
                        self._usage.record_failure(owner_uid, req_id, clean_pid, err.category, 0)

                if provider_resp is not None:
                    est_cost: float | None = None
                    if execution_mode == "live_provider" and self._usage is not None:
                        est_cost = self._usage.commit_success(
                            uid=owner_uid,
                            request_id=req_id,
                            provider_id=clean_pid,
                            model_id=provider_resp.model_id,
                            prompt_tokens=provider_resp.usage.prompt_tokens,
                            completion_tokens=provider_resp.usage.completion_tokens,
                            total_tokens=provider_resp.usage.total_tokens,
                            latency_ms=max(1, provider_resp.latency_ms or 1),
                            tokens_reported_by_provider=provider_resp.usage.tokens_reported_by_provider,
                            response_payload=None,
                        )
                    lat = max(1, provider_resp.latency_ms or 1)
                    latencies.append(lat)
                    if provider_resp.usage.tokens_reported_by_provider and provider_resp.usage.total_tokens is not None:
                        reported_token_totals.append(provider_resp.usage.total_tokens)
                    if est_cost is not None:
                        reported_costs.append(est_cost)

                    results.append(
                        self._scoring.score_response(
                            case=case,
                            response_text=provider_resp.content,
                            latency_ms=lat,
                            prompt_tokens=provider_resp.usage.prompt_tokens,
                            completion_tokens=provider_resp.usage.completion_tokens,
                            total_tokens=provider_resp.usage.total_tokens,
                            tokens_reported_by_provider=provider_resp.usage.tokens_reported_by_provider,
                            estimated_cost_usd=est_cost,
                        )
                    )
                else:
                    results.append(
                        self._scoring.score_response(
                            case=case,
                            response_text="",
                            execution_error_code=err_code or "EXECUTION_ERROR",
                            execution_error_message=err_msg or "Provider failed",
                        )
                    )
        finally:
            if fixture_adapter is not None:
                fixture_adapter.close()

        return self._summarize_run(
            run_id=f"run_{uuid.uuid4().hex[:12]}",
            owner_uid=owner_uid,
            execution_mode=execution_mode,
            provider_id=clean_pid,
            model_id=target_model,
            dataset_id=ver_info.dataset_id,
            dataset_version=ver_info.version,
            split=ver_info.split.value,
            prompt_version=prompt_version,
            results=results,
            latencies=latencies,
            reported_token_totals=reported_token_totals,
            reported_costs=reported_costs,
            baseline_run=baseline_run,
            now_utc=now_utc or datetime.now(timezone.utc),
        )

    @staticmethod
    def _summarize_run(
        *,
        run_id: str,
        owner_uid: str,
        execution_mode: str,
        provider_id: str,
        model_id: str,
        dataset_id: str,
        dataset_version: str,
        split: str,
        prompt_version: str,
        results: list[CaseResult],
        latencies: list[int],
        reported_token_totals: list[int],
        reported_costs: list[float],
        baseline_run: EvaluationRun | None,
        now_utc: datetime,
    ) -> EvaluationRun:
        total = len(results)
        passed = sum(1 for r in results if r.passed)
        overall_score = round(sum(r.overall_score for r in results) / total, 4) if total else 0.0
        pass_rate = round(passed / total, 4) if total else 0.0

        by_cat: dict[str, list[CaseResult]] = {}
        for r in results:
            by_cat.setdefault(r.category, []).append(r)

        cat_summaries = tuple(
            CategorySummary(
                category=cat,
                total_cases=len(items),
                passed_cases=sum(1 for i in items if i.passed),
                average_score=round(sum(i.overall_score for i in items) / len(items), 4),
                pass_rate=round(sum(1 for i in items if i.passed) / len(items), 4),
            )
            for cat, items in sorted(by_cat.items())
        )

        dim_avgs: dict[str, float | None] = {}
        for dim in DIMENSION_KEYS:
            vals = [
                r.dimensions.scores[dim]
                for r in results
                if r.dimensions.scores.get(dim) is not None
            ]
            dim_avgs[dim] = round(sum(v for v in vals if v is not None) / len(vals), 4) if vals else None

        failures = tuple(
            FailureAnalysisEntry(
                case_id=r.case_id,
                category=r.category,
                failure_category=r.failure_category or "UNKNOWN",
                reason=r.failure_reason or "Failed scoring criteria",
                overall_score=r.overall_score,
            )
            for r in results
            if not r.passed
        )

        regressions: list[RegressionDelta] = []
        if baseline_run is not None:
            prev_map = {r.case_id: r for r in baseline_run.case_results}
            for r in results:
                prev = prev_map.get(r.case_id)
                if prev is not None:
                    delta = round(r.overall_score - prev.overall_score, 4)
                    if delta < -0.05:
                        st = "regressed"
                    elif delta > 0.05:
                        st = "improved"
                    else:
                        st = "unchanged"
                    regressions.append(
                        RegressionDelta(
                            case_id=r.case_id,
                            category=r.category,
                            baseline_score=prev.overall_score,
                            current_score=r.overall_score,
                            delta=delta,
                            status=st,
                        )
                    )

        avg_lat = round(sum(latencies) / len(latencies), 2) if latencies else None
        p50_lat = _calc_percentile(latencies, 0.50)
        p95_lat = _calc_percentile(latencies, 0.95)
        tok_sum = sum(reported_token_totals) if len(reported_token_totals) == total and total > 0 else None
        cost_sum = round(sum(reported_costs), 6) if reported_costs else None

        return EvaluationRun(
            run_id=run_id,
            owner_uid=owner_uid,
            status="COMPLETED",
            execution_mode=execution_mode,
            provider_id=provider_id,
            model_id=model_id,
            dataset_id=dataset_id,
            dataset_version=dataset_version,
            split=split,
            prompt_version=prompt_version,
            created_at_ms=int(now_utc.timestamp() * 1000),
            total_cases=total,
            passed_cases=passed,
            overall_score=overall_score,
            pass_rate=pass_rate,
            category_summaries=cat_summaries,
            dimension_averages=dim_avgs,
            failures=failures,
            case_results=tuple(results),
            latency_avg_ms=avg_lat,
            latency_p50_ms=p50_lat,
            latency_p95_ms=p95_lat,
            total_tokens=tok_sum,
            estimated_cost_usd=cost_sum,
            baseline_run_id=baseline_run.run_id if baseline_run is not None else None,
            regressions=tuple(regressions),
            status_reason=(
                "Completed against deterministic fixture transport (non-live)."
                if execution_mode == "mock_fixture"
                else "Completed live provider benchmark."
            ),
        )
