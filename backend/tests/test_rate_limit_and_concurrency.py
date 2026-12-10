from __future__ import annotations

import json
import unittest

from app.api.dispatcher import HttpRequest
from app.main import build_dispatcher
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FailingProviderAdapter,
    FakeAppCheckVerifier,
    SlowProviderAdapter,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


class RateLimitAndConcurrencyTests(unittest.TestCase):
    def test_11_user_and_ip_rate_limiting_and_no_transient_error_lockout(self) -> None:
        stub = StubProviderAdapter()
        disp = build_dispatcher(
            settings=test_settings(
                user_rate_limit_requests=2,
                user_rate_limit_window_seconds=60,
                ip_rate_limit_requests=10,
                ip_rate_limit_window_seconds=60,
            ),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[stub],
        )
        try:
            tok_alice = SHARED_RSA_SIGNER.sign_jwt(uid="uid-rate-alice")
            for idx in range(2):
                ok = disp.handle(
                    HttpRequest(
                        method="GET",
                        path="/v1/providers",
                        headers={"Authorization": f"Bearer {tok_alice}", "X-Firebase-AppCheck": "valid-ac"},
                        client_ip="10.0.0.1",
                    )
                )
                self.assertEqual(ok.status_code, 200, f"request {idx} failed")

            blocked = disp.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={"Authorization": f"Bearer {tok_alice}", "X-Firebase-AppCheck": "valid-ac"},
                    client_ip="10.0.0.2",
                )
            )
            self.assertEqual(blocked.status_code, 429)
            self.assertEqual(json.loads(blocked.body)["error"]["code"], "RATE_LIMIT_EXCEEDED")
            self.assertIn("Retry-After", blocked.headers)

            # Distinct users from same IP hit ip_rate_limit_requests
            ip_limited_disp = build_dispatcher(
                settings=test_settings(user_rate_limit_requests=10, ip_rate_limit_requests=2, ip_rate_limit_window_seconds=60),
                token_verifier=make_test_verifier(),
                app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
                adapters=[stub],
            )
            try:
                for idx in range(2):
                    utok = SHARED_RSA_SIGNER.sign_jwt(uid=f"uid-ip-{idx}")
                    ok = ip_limited_disp.handle(
                        HttpRequest(
                            method="GET",
                            path="/v1/providers",
                            headers={"Authorization": f"Bearer {utok}", "X-Firebase-AppCheck": "valid-ac"},
                            client_ip="198.51.100.42",
                        )
                    )
                    self.assertEqual(ok.status_code, 200)
                ip_blk = ip_limited_disp.handle(
                    HttpRequest(
                        method="GET",
                        path="/v1/providers",
                        headers={
                            "Authorization": f"Bearer {SHARED_RSA_SIGNER.sign_jwt(uid='uid-ip-other')}",
                            "X-Firebase-AppCheck": "valid-ac",
                        },
                        client_ip="198.51.100.42",
                    )
                )
                self.assertEqual(ip_blk.status_code, 429)
                self.assertEqual(json.loads(ip_blk.body)["error"]["code"], "RATE_LIMIT_EXCEEDED")
                self.assertIn("Retry-After", ip_blk.headers)
            finally:
                ip_limited_disp.orchestrator.shutdown(wait=False)
        finally:
            disp.orchestrator.shutdown(wait=False)

        # Transient upstream errors must NOT lock out the user on subsequent calls
        flaky = FailingProviderAdapter(failures_before_success=2, retryable=False)
        disp2 = build_dispatcher(
            settings=test_settings(max_provider_retries=0),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[flaky],
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-no-lockout")
            headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}
            for idx in range(2):
                err = disp2.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/conversations/generate",
                        headers=headers,
                        body=valid_generate_payload(conversation_id="conv-nl", request_id=f"r-{idx}"),
                    )
                )
                self.assertEqual(err.status_code, 502)
            # 3rd call succeeds without account lockout
            ok = disp2.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(conversation_id="conv-nl", request_id="r-3"),
                )
            )
            self.assertEqual(ok.status_code, 200)
        finally:
            disp2.orchestrator.shutdown(wait=False)

    def test_12_timeout_handling_and_bounded_retry_limit(self) -> None:
        slow = SlowProviderAdapter(sleep_seconds=0.35)
        disp_slow = build_dispatcher(
            settings=test_settings(request_timeout_seconds=0.06, max_provider_retries=2),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[slow],
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-timeout")
            res = disp_slow.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                    body=valid_generate_payload(conversation_id="conv-slow", request_id="req-slow"),
                )
            )
            self.assertEqual(res.status_code, 504)
            self.assertEqual(json.loads(res.body)["error"]["code"], "PROVIDER_TIMEOUT")
            self.assertEqual(slow.attempts, 1)  # Never retries past exhausted timeout
        finally:
            disp_slow.orchestrator.shutdown(wait=False)

        # Bounded retry succeeds within max_provider_retries=1 (2 total attempts)
        flaky = FailingProviderAdapter(failures_before_success=1, retryable=True)
        disp_retry = build_dispatcher(
            settings=test_settings(max_provider_retries=1),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[flaky],
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-retry")
            res = disp_retry.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                    body=valid_generate_payload(conversation_id="conv-retry", request_id="req-retry"),
                )
            )
            self.assertEqual(res.status_code, 200)
            self.assertEqual(flaky.attempts, 2)
        finally:
            disp_retry.orchestrator.shutdown(wait=False)
