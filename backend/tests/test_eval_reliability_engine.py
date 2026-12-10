from __future__ import annotations

import unittest

from app.api.dispatcher import HttpRequest
from app.evaluation.reliability import ProviderReliabilityEngine
from app.main import build_dispatcher
from app.storage.memory_store import build_in_memory_storage_bundle
from tests.fakes import FakeAppCheckVerifier, SHARED_RSA_SIGNER, make_test_verifier, test_settings


class TestEvalReliabilityEngine(unittest.TestCase):
    def test_reliability_engine_passes_all_14_fault_injection_scenarios(self) -> None:
        engine = ProviderReliabilityEngine(test_settings())
        report = engine.run_suite(provider_id="groq")

        self.assertEqual(report.total_scenarios, 14)
        self.assertEqual(report.passed_scenarios, 14)
        self.assertEqual(report.success_rate, 1.0)
        self.assertEqual(report.failure_rate, 0.0)
        self.assertGreaterEqual(report.total_retries, 3)
        self.assertEqual(report.total_cancellations, 1)
        self.assertTrue(report.recovery_verified)
        self.assertEqual(report.availability_status, "RESILIENT_PASS")
        self.assertIsNotNone(report.latency_p50_ms)
        self.assertIsNotNone(report.latency_p95_ms)

        scenario_ids = {s.scenario_id for s in report.scenarios}
        self.assertEqual(
            scenario_ids,
            {
                "connection_timeout",
                "request_timeout",
                "upstream_429_rate_limit",
                "upstream_5xx_recovery",
                "upstream_auth_failure",
                "invalid_model_config",
                "malformed_json_response",
                "empty_response",
                "interrupted_sse_stream",
                "midstream_cancellation",
                "duplicate_request_idempotency",
                "quota_exhaustion",
                "concurrent_requests",
                "recovery_after_failure",
            },
        )

    def test_http_reliability_endpoint_requires_auth_and_returns_verified_report(self) -> None:
        dispatcher = build_dispatcher(
            settings=test_settings(),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required"),
            storage=build_in_memory_storage_bundle(),
        )
        token = SHARED_RSA_SIGNER.sign_jwt(uid="uid-rel-1")

        unauth = dispatcher.handle(
            HttpRequest(method="POST", path="/v1/evaluations/reliability", body=b"{}")
        )
        self.assertEqual(unauth.status_code, 401)

        ok = dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/evaluations/reliability",
                headers={
                    "Authorization": f"Bearer {token}",
                    "X-Firebase-AppCheck": "valid-appcheck-token",
                },
                body=b'{"provider_id":"groq"}',
            )
        )
        self.assertEqual(ok.status_code, 200)
        import json

        payload = json.loads(ok.body.decode("utf-8"))
        self.assertEqual(payload["total_scenarios"], 14)
        self.assertEqual(payload["passed_scenarios"], 14)
        self.assertEqual(payload["availability_status"], "RESILIENT_PASS")


if __name__ == "__main__":
    unittest.main()
