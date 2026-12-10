from __future__ import annotations

import json
import unittest

from app.api.dispatcher import HttpRequest
from app.main import build_dispatcher
from app.services.usage_control import ModelPricingRate
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FailingProviderAdapter,
    FakeAppCheckVerifier,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


class ProvidersAndUsageTests(unittest.TestCase):
    def test_13_default_registry_reports_groq_and_gemini_not_configured_without_probes(self) -> None:
        disp = build_dispatcher(
            settings=test_settings(),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[],
        )
        try:
            ready = disp.handle(HttpRequest(method="GET", path="/ready"))
            self.assertEqual(ready.status_code, 200)
            ready_json = json.loads(ready.body)
            self.assertFalse(ready_json["checks"]["providers"]["any_configured"])
            self.assertEqual(ready_json["checks"]["providers"]["declared_count"], 2)

            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-prov")
            providers_res = disp.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                )
            )
            self.assertEqual(providers_res.status_code, 200)
            plist = {p["provider_id"]: p for p in json.loads(providers_res.body)["providers"]}
            self.assertEqual(plist["groq"]["status"], "NOT_CONFIGURED")
            self.assertEqual(plist["gemini"]["status"], "NOT_CONFIGURED")

            # Attempting generation without active provider fails honestly with 503 NO_ACTIVE_PROVIDER
            gen_res = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                    body=valid_generate_payload(),
                )
            )
            self.assertEqual(gen_res.status_code, 503)
            self.assertEqual(json.loads(gen_res.body)["error"]["code"], "NO_ACTIVE_PROVIDER")
        finally:
            disp.orchestrator.shutdown(wait=False)

    def test_14_provider_failure_normalization_and_quota_tracking_without_fabricated_costs(self) -> None:
        # Provider returning leaked secret string -> normalized + redacted in ErrorEnvelope
        leaking = FailingProviderAdapter(failures_before_success=5, retryable=False, leaked_secret="1234567890secret")
        disp_fail = build_dispatcher(
            settings=test_settings(max_provider_retries=0),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[leaking],
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-fail")
            err = disp_fail.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                    body=valid_generate_payload(conversation_id="c-fail", request_id="r-fail"),
                )
            )
            self.assertEqual(err.status_code, 502)
            body_text = err.body.decode("utf-8")
            self.assertNotIn("1234567890secret", body_text)
        finally:
            disp_fail.orchestrator.shutdown(wait=False)

        # Provider that does not report tokens must return null tokens & null cost (no fabrication)
        unreported = StubProviderAdapter(report_tokens=False)
        disp_usage = build_dispatcher(
            settings=test_settings(daily_user_request_limit=2, monthly_user_request_limit=5),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[unreported],
            pricing_rates={("stub_ai", "stub-model-v1"): ModelPricingRate(0.50, 1.50)},
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-quota")
            headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}
            r1 = disp_usage.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="c-q", request_id="rq-1", message="one"),
                )
            )
            self.assertEqual(r1.status_code, 200)
            u1 = json.loads(r1.body)["usage"]
            self.assertIsNone(u1["prompt_tokens"])
            self.assertIsNone(u1["estimated_cost_usd"])
            self.assertFalse(u1["tokens_reported_by_provider"])

            r2 = disp_usage.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="c-q", request_id="rq-2", message="two"),
                )
            )
            self.assertEqual(r2.status_code, 200)

            r3 = disp_usage.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="c-q", request_id="rq-3", message="three"),
                )
            )
            self.assertEqual(r3.status_code, 429)
            self.assertEqual(json.loads(r3.body)["error"]["code"], "USER_QUOTA_EXCEEDED")
        finally:
            disp_usage.orchestrator.shutdown(wait=False)

        # Daily token quota limit with reported tokens
        reported = StubProviderAdapter(report_tokens=True)
        disp_tokens = build_dispatcher(
            settings=test_settings(daily_user_request_limit=50, daily_user_token_limit=10),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[reported],
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-tok-quota")
            headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}
            first = disp_tokens.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="c-tk", request_id="rtk-1", message="one two three"),
                )
            )
            self.assertEqual(first.status_code, 200)
            second = disp_tokens.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="c-tk", request_id="rtk-2", message="four"),
                )
            )
            self.assertEqual(second.status_code, 429)
            self.assertEqual(json.loads(second.body)["error"]["code"], "USER_QUOTA_EXCEEDED")
        finally:
            disp_tokens.orchestrator.shutdown(wait=False)

    def test_16_health_and_readiness_endpoints(self) -> None:
        disp = build_dispatcher(
            settings=test_settings(),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[StubProviderAdapter()],
        )
        try:
            health = disp.handle(HttpRequest(method="GET", path="/health"))
            self.assertEqual(health.status_code, 200)
            self.assertEqual(json.loads(health.body)["status"], "ok")

            ready = disp.handle(HttpRequest(method="GET", path="/ready"))
            self.assertEqual(ready.status_code, 200)
            rj = json.loads(ready.body)
            self.assertTrue(rj["ready"])
            self.assertEqual(rj["checks"]["firebase_auth_verifier"]["ready"], True)
            self.assertEqual(rj["checks"]["app_check"]["mode"], "required")
            self.assertEqual(len(rj["reserved_extension_hooks"]), 6)
        finally:
            disp.orchestrator.shutdown(wait=False)
