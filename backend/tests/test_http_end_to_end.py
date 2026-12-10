from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import json
import unittest
import urllib.error
import urllib.request

from app.api.http_server import LocalBackendHttpServer
from app.main import build_dispatcher
from app.services.usage_control import ModelPricingRate
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FakeAppCheckVerifier,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


def _http_call(
    url: str,
    *,
    method: str = "GET",
    headers: dict[str, str] | None = None,
    body: bytes | None = None,
) -> tuple[int, dict[str, str], bytes]:
    req = urllib.request.Request(url=url, data=body, headers=headers or {}, method=method)
    try:
        with urllib.request.urlopen(req, timeout=5.0) as resp:
            return resp.status, {k.lower(): v for k, v in resp.headers.items()}, resp.read()
    except urllib.error.HTTPError as err:
        return err.code, {k.lower(): v for k, v in err.headers.items()}, err.read()


class HttpEndToEndTests(unittest.TestCase):
    def setUp(self) -> None:
        self.stub = StubProviderAdapter()
        self.dispatcher = build_dispatcher(
            settings=test_settings(
                cors_allowed_origins=("https://yuzin.app",),
                user_rate_limit_requests=100,
                ip_rate_limit_requests=200,
            ),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[self.stub],
            pricing_rates={("stub_ai", "stub-model-v1"): ModelPricingRate(0.20, 0.80)},
        )
        self.server = LocalBackendHttpServer(self.dispatcher, host="127.0.0.1", port=0).start_background()

    def tearDown(self) -> None:
        self.server.stop()

    def test_17_real_http_end_to_end_sse_concurrency_and_strict_cors(self) -> None:
        # 1) Health check over real socket
        status, headers, raw = _http_call(f"{self.server.base_url}/health")
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(raw)["status"], "ok")
        self.assertNotIn("access-control-allow-origin", headers)

        # 2) Strict CORS blocks disallowed Origin with 403 and never emits wildcard '*'
        bad_cors_status, bad_cors_hdrs, bad_cors_body = _http_call(
            f"{self.server.base_url}/health",
            headers={"Origin": "https://attacker.example"},
        )
        self.assertEqual(bad_cors_status, 403)
        self.assertNotEqual(bad_cors_hdrs.get("access-control-allow-origin"), "*")
        self.assertEqual(json.loads(bad_cors_body)["error"]["code"], "CORS_ORIGIN_DENIED")

        # 3) Allowed Origin receives exact origin header + preflight OPTIONS 204
        opt_status, opt_hdrs, _ = _http_call(
            f"{self.server.base_url}/v1/conversations/generate",
            method="OPTIONS",
            headers={"Origin": "https://yuzin.app"},
        )
        self.assertEqual(opt_status, 204)
        self.assertEqual(opt_hdrs.get("access-control-allow-origin"), "https://yuzin.app")

        # 4) End-to-end authenticated POST /v1/conversations/generate + /v1/usage
        tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-http-e2e")
        auth_headers = {
            "Authorization": f"Bearer {tok}",
            "X-Firebase-AppCheck": "valid-ac",
            "Content-Type": "application/json",
            "X-Request-Id": "e2e-req-1",
        }
        gen_status, gen_hdrs, gen_raw = _http_call(
            f"{self.server.base_url}/v1/conversations/generate",
            method="POST",
            headers=auth_headers,
            body=valid_generate_payload(conversation_id="conv-e2e", request_id="e2e-req-1", message="Hello HTTP"),
        )
        self.assertEqual(gen_status, 200)
        self.assertEqual(gen_hdrs.get("x-request-id"), "e2e-req-1")
        gen_json = json.loads(gen_raw)
        self.assertEqual(gen_json["content"], "Reply: Hello HTTP")
        self.assertEqual(gen_json["owner_uid"], "uid-http-e2e")
        self.assertIsNotNone(gen_json["usage"]["estimated_cost_usd"])

        # 5) Real HTTP SSE streaming endpoint
        sse_status, sse_hdrs, sse_raw = _http_call(
            f"{self.server.base_url}/v1/conversations/stream",
            method="POST",
            headers=auth_headers,
            body=valid_generate_payload(conversation_id="conv-e2e", request_id="e2e-sse-1", message="Stream me", stream=True),
        )
        self.assertEqual(sse_status, 200)
        self.assertTrue(sse_hdrs.get("content-type", "").startswith("text/event-stream"))
        sse_text = sse_raw.decode("utf-8")
        self.assertIn("event: delta", sse_text)
        self.assertIn("event: done", sse_text)

        # 6) Concurrent requests across multiple users maintain strict isolation
        def _worker(i: int) -> tuple[int, str, str]:
            uid = f"uid-conc-{i % 3}"
            wtok = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
            st, _, raw_b = _http_call(
                f"{self.server.base_url}/v1/conversations/generate",
                method="POST",
                headers={
                    "Authorization": f"Bearer {wtok}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "Content-Type": "application/json",
                },
                body=valid_generate_payload(
                    conversation_id=f"conv-{uid}",
                    request_id=f"req-conc-{i}",
                    message=f"Msg {i}",
                ),
            )
            parsed = json.loads(raw_b)
            return st, uid, parsed.get("owner_uid", "")

        with ThreadPoolExecutor(max_workers=6) as pool:
            results = list(pool.map(_worker, range(12)))
        for st, expected_uid, actual_uid in results:
            self.assertEqual(st, 200)
            self.assertEqual(expected_uid, actual_uid)
