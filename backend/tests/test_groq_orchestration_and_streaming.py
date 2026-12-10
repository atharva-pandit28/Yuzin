from __future__ import annotations

import asyncio
from concurrent.futures import ThreadPoolExecutor
import json
import threading
import unittest

import httpx

from app.api.dispatcher import HttpRequest
from app.api.fastapi_app import create_fastapi_app
from app.main import build_dispatcher
from app.providers.base import ProviderRuntimeState
from app.providers.groq_adapter import GroqProviderAdapter
from app.services.usage_control import ModelPricingRate
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FakeAppCheckVerifier,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


class GroqOrchestrationAndStreamingTests(unittest.TestCase):
    def test_unconfigured_groq_explicit_request_and_planned_provider_slots(self) -> None:
        disp = build_dispatcher(
            settings=test_settings(groq_api_key=""),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-unconf")
            headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}

            prov = disp.handle(HttpRequest(method="GET", path="/v1/providers", headers=headers))
            self.assertEqual(prov.status_code, 200)
            pjson = json.loads(prov.body)
            plist = {p["provider_id"]: p for p in pjson["providers"]}
            self.assertEqual(plist["groq"]["status"], ProviderRuntimeState.NOT_CONFIGURED)
            planned = {p["provider_id"]: p for p in pjson["planned_providers"]}
            self.assertIn("gemini", planned)
            self.assertIn("openai", planned)
            self.assertIn("local", planned)

            # Requesting groq explicitly fails with 503 PROVIDER_NOT_CONFIGURED
            explicit = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(preferred_provider="groq"),
                )
            )
            self.assertEqual(explicit.status_code, 503)
            self.assertEqual(json.loads(explicit.body)["error"]["code"], "PROVIDER_NOT_CONFIGURED")
        finally:
            disp.shutdown(wait=False)

    def test_end_to_end_groq_generate_idempotency_quota_cost_and_secret_redaction(self) -> None:
        upstream_calls = 0
        groq_secret = "gsk_phase30_secret_token_987654"

        def _groq_handler(request: httpx.Request) -> httpx.Response:
            nonlocal upstream_calls
            upstream_calls += 1
            body = json.loads(request.content.decode("utf-8"))
            user_prompt = body["messages"][-1]["content"]
            return httpx.Response(
                200,
                json={
                    "model": body["model"],
                    "choices": [
                        {
                            "index": 0,
                            "message": {"role": "assistant", "content": f"Groq reply: {user_prompt}"},
                            "finish_reason": "stop",
                        }
                    ],
                    "usage": {"prompt_tokens": 20, "completion_tokens": 10, "total_tokens": 30},
                },
            )

        cfg = test_settings(
            groq_api_key=groq_secret,
            daily_user_request_limit=1,
            monthly_user_request_limit=5,
        )
        groq_adapter = GroqProviderAdapter(cfg, transport=httpx.MockTransport(_groq_handler))
        disp = build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[groq_adapter],
            pricing_rates={("groq", "llama-3.3-70b-versatile"): ModelPricingRate(0.59, 0.79)},
        )
        try:
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-groq-e2e")
            headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}

            # 1) First request succeeds cleanly via GroqProviderAdapter
            r1 = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(
                        conversation_id="conv-g1",
                        request_id="req-g1",
                        message="Hello Groq",
                        preferred_provider="groq",
                    ),
                )
            )
            self.assertEqual(r1.status_code, 200)
            j1 = json.loads(r1.body)
            self.assertEqual(j1["owner_uid"], "uid-groq-e2e")
            self.assertEqual(j1["provider"]["provider_id"], "groq")
            self.assertEqual(j1["provider"]["model_id"], "llama-3.3-70b-versatile")
            self.assertEqual(j1["usage"]["total_tokens"], 30)
            self.assertIsNotNone(j1["usage"]["estimated_cost_usd"])
            self.assertEqual(upstream_calls, 1)

            # 2) Duplicate request_id replays idempotently WITHOUT calling Groq or consuming quota
            r_dup = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(
                        conversation_id="conv-g1",
                        request_id="req-g1",
                        message="Hello Groq",
                        preferred_provider="groq",
                    ),
                )
            )
            self.assertEqual(r_dup.status_code, 200)
            self.assertEqual(json.loads(r_dup.body)["content"], "Groq reply: Hello Groq")
            self.assertEqual(upstream_calls, 1)

            # 3) Provider status updated to AVAILABLE
            prov = disp.handle(HttpRequest(method="GET", path="/v1/providers", headers=headers))
            plist = {p["provider_id"]: p for p in json.loads(prov.body)["providers"]}
            self.assertEqual(plist["groq"]["status"], ProviderRuntimeState.AVAILABLE)

            # 4) Quota exhausted blocks second distinct request BEFORE hitting Groq
            r_quota = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=headers,
                    body=valid_generate_payload(
                        conversation_id="conv-g1",
                        request_id="req-g2",
                        message="Over quota",
                        preferred_provider="groq",
                    ),
                )
            )
            self.assertEqual(r_quota.status_code, 429)
            self.assertEqual(json.loads(r_quota.body)["error"]["code"], "USER_QUOTA_EXCEEDED")
            self.assertEqual(upstream_calls, 1)

            # 5) Structured logs contain zero Groq API key occurrences
            logs_serialized = "\n".join(ev.to_json() for ev in disp.logger.recent_events())
            self.assertNotIn(groq_secret, logs_serialized)
        finally:
            disp.shutdown(wait=False)

    def test_fastapi_asgi_sse_streaming_success_prestream_429_and_midstream_error(self) -> None:
        mode = ["ok"]

        def _stream_handler(_request: httpx.Request) -> httpx.Response:
            if mode[0] == "rate_limit":
                return httpx.Response(429, headers={"Retry-After": "15"}, json={"error": {"message": "Slow down"}})
            if mode[0] == "midstream_drop":
                body = (
                    'data: {"model":"llama-3.3-70b-versatile","choices":[{"delta":{"content":"Half "},"finish_reason":null}]}\n\n'
                ).encode("utf-8")
                return httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=body)
            body = (
                'data: {"model":"llama-3.3-70b-versatile","choices":[{"delta":{"content":"Stream "},"finish_reason":null}]}\n\n'
                'data: {"model":"llama-3.3-70b-versatile","choices":[{"delta":{"content":"works"},"finish_reason":"stop"}],"x_groq":{"usage":{"prompt_tokens":10,"completion_tokens":2,"total_tokens":12}}}\n\n'
                "data: [DONE]\n\n"
            ).encode("utf-8")
            return httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=body)

        cfg = test_settings(groq_api_key="gsk_sse_asgi_secret_123456", groq_max_retries=0)
        adapter = GroqProviderAdapter(cfg, transport=httpx.MockTransport(_stream_handler))
        disp = build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[adapter],
        )
        fastapi_app = create_fastapi_app(disp)

        async def _run() -> None:
            transport = httpx.ASGITransport(app=fastapi_app)
            async with httpx.AsyncClient(transport=transport, base_url="http://testserver") as client:
                tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-asgi-stream")
                headers = {
                    "Authorization": f"Bearer {tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "Origin": "https://yuzin.app",
                }

                # 1) Live incremental SSE stream succeeds & commits usage
                r_ok = await client.post(
                    "/v1/conversations/stream",
                    headers=headers,
                    content=valid_generate_payload(conversation_id="conv-sse", request_id="req-sse-ok", stream=True),
                )
                self.assertEqual(r_ok.status_code, 200)
                self.assertTrue(r_ok.headers["content-type"].startswith("text/event-stream"))
                self.assertIn("event: delta", r_ok.text)
                self.assertIn("event: done", r_ok.text)
                self.assertIn('"total_tokens": 12', r_ok.text)

                usage_ok = await client.get("/v1/usage", headers=headers)
                self.assertEqual(usage_ok.json()["daily_requests"], 1)
                self.assertEqual(usage_ok.json()["daily_tokens"], 12)

                # 2) Pre-stream 429 propagates HTTP 429 + Retry-After header cleanly
                mode[0] = "rate_limit"
                r_429 = await client.post(
                    "/v1/conversations/stream",
                    headers=headers,
                    content=valid_generate_payload(conversation_id="conv-sse", request_id="req-sse-429", stream=True),
                )
                self.assertEqual(r_429.status_code, 429)
                self.assertEqual(r_429.headers.get("retry-after"), "15")
                self.assertEqual(r_429.json()["error"]["code"], "PROVIDER_RATE_LIMITED")

                # 3) Mid-stream incomplete drop emits event: error and does NOT commit success quota
                mode[0] = "midstream_drop"
                r_drop = await client.post(
                    "/v1/conversations/stream",
                    headers=headers,
                    content=valid_generate_payload(conversation_id="conv-sse", request_id="req-sse-drop", stream=True),
                )
                self.assertEqual(r_drop.status_code, 200)
                self.assertIn("event: delta", r_drop.text)
                self.assertIn("event: error", r_drop.text)
                self.assertIn("INCOMPLETE_PROVIDER_STREAM", r_drop.text)

                usage_after_drop = await client.get("/v1/usage", headers=headers)
                usage_json = usage_after_drop.json()
                self.assertEqual(usage_json["daily_requests"], 3)
                self.assertEqual(usage_json["daily_tokens"], 12)
                self.assertEqual(
                    usage_json["failure_counts"],
                    {"upstream_rate_limited": 1, "incomplete_stream": 1},
                )

        try:
            asyncio.run(_run())
        finally:
            disp.shutdown(wait=False)

    def test_concurrent_groq_requests_across_users_preserve_isolation(self) -> None:
        def _handler(request: httpx.Request) -> httpx.Response:
            body = json.loads(request.content.decode("utf-8"))
            msg = body["messages"][-1]["content"]
            return httpx.Response(
                200,
                json={
                    "model": "llama-3.3-70b-versatile",
                    "choices": [{"message": {"role": "assistant", "content": f"Echo:{msg}"}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 8, "completion_tokens": 4, "total_tokens": 12},
                },
            )

        cfg = test_settings(groq_api_key="gsk_conc_secret_12345678", user_rate_limit_requests=100, ip_rate_limit_requests=200)
        disp = build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[GroqProviderAdapter(cfg, transport=httpx.MockTransport(_handler))],
        )

        def _worker(idx: int) -> tuple[int, str, str, str]:
            uid = f"uid-gconc-{idx % 4}"
            tok = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
            res = disp.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"},
                    body=valid_generate_payload(
                        conversation_id=f"conv-{uid}",
                        request_id=f"req-gconc-{idx}",
                        message=f"Ping {idx}",
                        preferred_provider="groq",
                    ),
                )
            )
            payload = json.loads(res.body)
            return res.status_code, uid, payload.get("owner_uid", ""), payload.get("content", "")

        try:
            with ThreadPoolExecutor(max_workers=6) as pool:
                results = list(pool.map(_worker, range(12)))
            for idx, (status, expected_uid, actual_uid, content) in enumerate(results):
                self.assertEqual(status, 200)
                self.assertEqual(expected_uid, actual_uid)
                self.assertEqual(content, f"Echo:Ping {idx}")
        finally:
            disp.shutdown(wait=False)

    def test_true_incremental_sse_delivery_and_midstream_client_disconnect_cleanup(self) -> None:
        import socket
        import time as _time
        import uvicorn

        first_chunk_sent = threading.Event()
        release_second_chunk = threading.Event()
        stream_closed = threading.Event()

        class _IncrementalByteStream(httpx.SyncByteStream):
            def __iter__(self):
                yield (
                    b'data: {"model":"llama-3.3-70b-versatile","choices":[{"delta":{"content":"First chunk "},"finish_reason":null}]}\n\n'
                )
                first_chunk_sent.set()
                release_second_chunk.wait(timeout=3.0)
                yield (
                    b'data: {"model":"llama-3.3-70b-versatile","choices":[{"delta":{"content":"Second chunk"},"finish_reason":"stop"}],"x_groq":{"usage":{"prompt_tokens":8,"completion_tokens":4,"total_tokens":12}}}\n\n'
                )
                yield b"data: [DONE]\n\n"

            def close(self) -> None:
                stream_closed.set()

        class _IncrementalTransport(httpx.BaseTransport):
            def handle_request(self, request: httpx.Request) -> httpx.Response:
                return httpx.Response(
                    200,
                    headers={"Content-Type": "text/event-stream"},
                    stream=_IncrementalByteStream(),
                )

        class _HookSpy:
            def __init__(self) -> None:
                self.calls = 0

            def retrieve_context(self, _ctx) -> list[str]:
                self.calls += 1
                return []

        from app.services.extensions import ReservedExtensionHooks

        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.bind(("127.0.0.1", 0))
            port = int(s.getsockname()[1])

        hook_spy = _HookSpy()
        cfg = test_settings(groq_api_key="gsk_inc_stream_secret_123456", groq_max_retries=0)
        adapter = GroqProviderAdapter(cfg, transport=_IncrementalTransport())
        disp = build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[adapter],
            hooks=ReservedExtensionHooks(knowledge=hook_spy),
        )
        fastapi_app = create_fastapi_app(disp)

        uv_config = uvicorn.Config(fastapi_app, host="127.0.0.1", port=port, log_level="error")
        uv_server = uvicorn.Server(uv_config)
        server_thread = threading.Thread(target=uv_server.run, daemon=True)
        server_thread.start()

        try:
            deadline = _time.monotonic() + 5.0
            while not uv_server.started and _time.monotonic() < deadline:
                _time.sleep(0.02)
            self.assertTrue(uv_server.started, "Uvicorn test server failed to start")

            base_url = f"http://127.0.0.1:{port}"
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-inc-disconnect")
            headers = {
                "Authorization": f"Bearer {tok}",
                "X-Firebase-AppCheck": "valid-ac",
                "Origin": "https://yuzin.app",
            }

            with httpx.Client(base_url=base_url, timeout=5.0) as client:
                # 1) Progressive chunk delivery over real TCP socket: receive delta 1 BEFORE chunk 2 is released
                received_events: list[str] = []
                with client.stream(
                    "POST",
                    "/v1/conversations/stream",
                    headers=headers,
                    content=valid_generate_payload(conversation_id="conv-inc", request_id="req-inc-1", stream=True),
                ) as resp:
                    self.assertEqual(resp.status_code, 200)
                    for line in resp.iter_lines():
                        if line.startswith("data:"):
                            received_events.append(line)
                            if len(received_events) == 1:
                                self.assertTrue(first_chunk_sent.wait(timeout=1.0))
                                self.assertFalse(release_second_chunk.is_set())
                                release_second_chunk.set()
                self.assertEqual(len(received_events), 3)  # delta1 + delta2 + done
                self.assertTrue(stream_closed.is_set())
                self.assertEqual(hook_spy.calls, 1)

                # 2) Client disconnects early after chunk 1 -> triggers cancel_event cleanly with zero extra tokens
                first_chunk_sent.clear()
                release_second_chunk.clear()
                stream_closed.clear()
                with client.stream(
                    "POST",
                    "/v1/conversations/stream",
                    headers=headers,
                    content=valid_generate_payload(conversation_id="conv-inc", request_id="req-inc-abort", stream=True),
                ) as aborted_resp:
                    self.assertEqual(aborted_resp.status_code, 200)
                    for line in aborted_resp.iter_lines():
                        if line.startswith("data:"):
                            break  # Close TCP socket mid-stream before chunk 2 arrives

                # Wait briefly so Starlette processes TCP disconnect & abandon_on_cancel sets cancel_event
                _time.sleep(0.08)
                release_second_chunk.set()
                _time.sleep(0.08)
                self.assertTrue(stream_closed.is_set())

                usage_after_abort = client.get("/v1/usage", headers=headers)
                self.assertEqual(usage_after_abort.status_code, 200)
                ujson = usage_after_abort.json()
                self.assertEqual(ujson["daily_tokens"], 12)  # Aborted stream added 0 tokens
                self.assertEqual(
                    ujson["failure_counts"].get("cancelled", 0) + ujson["failure_counts"].get("client_disconnected", 0),
                    1,
                )

                # 3) Unconfigured future slot & unknown provider routing errors
                bad_prov = client.post(
                    "/v1/conversations/generate",
                    headers=headers,
                    content=valid_generate_payload(
                        conversation_id="conv-inc",
                        request_id="req-bad-prov",
                        preferred_provider="openai",
                    ),
                )
                self.assertEqual(bad_prov.status_code, 503)
                self.assertEqual(bad_prov.json()["error"]["code"], "PROVIDER_NOT_CONFIGURED")

                unknown_prov = client.post(
                    "/v1/conversations/generate",
                    headers=headers,
                    content=valid_generate_payload(
                        conversation_id="conv-inc",
                        request_id="req-unk-prov",
                        preferred_provider="nonexistent_ai",
                    ),
                )
                self.assertEqual(unknown_prov.status_code, 400)
                self.assertEqual(unknown_prov.json()["error"]["code"], "UNKNOWN_PROVIDER")
        finally:
            release_second_chunk.set()
            uv_server.should_exit = True
            server_thread.join(timeout=5.0)
            disp.shutdown(wait=False)


if __name__ == "__main__":
    unittest.main()
