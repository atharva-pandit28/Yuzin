from __future__ import annotations

import json
import threading
import time
import unittest

import httpx

from app.providers.base import (
    NormalizedProviderRequest,
    ProviderAdapterError,
    ProviderRuntimeState,
)
from app.providers.groq_adapter import GroqProviderAdapter
from app.schemas.contracts import ContextLimits, ContextTurn
from tests.fakes import test_settings


def _req(
    *,
    request_id: str = "req-groq-1",
    message: str = "Explain monotonicity briefly.",
    model_id: str | None = None,
    cancel_event: threading.Event | None = None,
) -> NormalizedProviderRequest:
    return NormalizedProviderRequest(
        request_id=request_id,
        conversation_id="conv-groq-1",
        owner_uid="uid-groq-1",
        message=message,
        history=(
            ContextTurn(role="user", content="Hi"),
            ContextTurn(role="assistant", content="Hello!"),
        ),
        limits=ContextLimits(max_history_turns=10, max_history_chars=4_000, max_output_tokens=512),
        model_id=model_id,
        cancel_event=cancel_event,
    )


class GroqProviderAdapterTests(unittest.TestCase):
    def test_missing_key_or_disabled_reports_not_configured_without_network(self) -> None:
        called = False

        def _handler(_request: httpx.Request) -> httpx.Response:
            nonlocal called
            called = True
            return httpx.Response(200, json={})

        adapter_no_key = GroqProviderAdapter(
            test_settings(groq_api_key=""),
            transport=httpx.MockTransport(_handler),
        )
        self.assertEqual(adapter_no_key.is_configured(), (False, "missing_groq_api_key"))
        self.assertEqual(adapter_no_key.runtime_status().state, ProviderRuntimeState.NOT_CONFIGURED)
        with self.assertRaises(ProviderAdapterError) as ctx:
            adapter_no_key.generate(_req())
        self.assertEqual(ctx.exception.code, "PROVIDER_NOT_CONFIGURED")
        self.assertFalse(called)

        adapter_disabled = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_fake_test_secret_99999", groq_enabled=False),
            transport=httpx.MockTransport(_handler),
        )
        self.assertEqual(adapter_disabled.is_configured(), (False, "groq_disabled_by_config"))
        self.assertEqual(adapter_disabled.runtime_status().state, ProviderRuntimeState.NOT_CONFIGURED)
        self.assertFalse(called)

    def test_configured_state_and_successful_non_streaming_generate(self) -> None:
        captured: dict[str, object] = {}

        def _handler(request: httpx.Request) -> httpx.Response:
            captured["url"] = str(request.url)
            captured["auth"] = request.headers.get("Authorization")
            captured["client_req_id"] = request.headers.get("X-Client-Request-Id")
            captured["body"] = json.loads(request.content.decode("utf-8"))
            return httpx.Response(
                200,
                json={
                    "id": "chatcmpl-test-1",
                    "object": "chat.completion",
                    "model": "llama-3.3-70b-versatile",
                    "choices": [
                        {
                            "index": 0,
                            "message": {"role": "assistant", "content": "Monotonic clocks never go backwards."},
                            "finish_reason": "stop",
                        }
                    ],
                    "usage": {"prompt_tokens": 35, "completion_tokens": 8, "total_tokens": 43},
                    "x_groq": {"id": "req_groq_trace_123"},
                },
            )

        adapter = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_key_abc12345678"),
            transport=httpx.MockTransport(_handler),
        )
        self.assertEqual(adapter.runtime_status().state, ProviderRuntimeState.CONFIGURED)

        resp = adapter.generate(_req())
        self.assertEqual(captured["url"], "https://api.groq.com/openai/v1/chat/completions")
        self.assertEqual(captured["auth"], "Bearer gsk_test_key_abc12345678")
        self.assertEqual(captured["client_req_id"], "req-groq-1")
        body = captured["body"]
        assert isinstance(body, dict)
        self.assertEqual(body["model"], "llama-3.3-70b-versatile")
        self.assertFalse(body["stream"])
        self.assertEqual(body["max_tokens"], 512)
        self.assertEqual([m["role"] for m in body["messages"]], ["system", "user", "assistant", "user"])

        self.assertEqual(resp.content, "Monotonic clocks never go backwards.")
        self.assertEqual(resp.provider_id, "groq")
        self.assertEqual(resp.model_id, "llama-3.3-70b-versatile")
        self.assertEqual(resp.finish_reason, "stop")
        self.assertEqual(resp.provider_request_id, "req_groq_trace_123")
        self.assertTrue(resp.usage.tokens_reported_by_provider)
        self.assertEqual(resp.usage.prompt_tokens, 35)
        self.assertEqual(resp.usage.completion_tokens, 8)
        self.assertEqual(resp.usage.total_tokens, 43)
        self.assertEqual(adapter.runtime_status().state, ProviderRuntimeState.AVAILABLE)

    def test_invalid_model_and_401_413_error_mapping_with_secret_scrubbing(self) -> None:
        secret = "gsk_super_secret_key_xyz98765"

        def _auth_fail(_request: httpx.Request) -> httpx.Response:
            return httpx.Response(
                401,
                json={"error": {"message": f"Invalid key {secret}"}},
            )

        adapter = GroqProviderAdapter(
            test_settings(groq_api_key=secret, groq_max_retries=2),
            transport=httpx.MockTransport(_auth_fail),
        )
        with self.assertRaises(ProviderAdapterError) as bad_model:
            adapter.generate(_req(model_id="disallowed-model-99b"))
        self.assertEqual(bad_model.exception.code, "INVALID_MODEL")
        self.assertFalse(bad_model.exception.retryable)

        with self.assertRaises(ProviderAdapterError) as auth_err:
            adapter.generate(_req())
        self.assertEqual(auth_err.exception.code, "PROVIDER_AUTHENTICATION_FAILED")
        self.assertFalse(auth_err.exception.retryable)
        self.assertNotIn(secret, auth_err.exception.safe_message)
        self.assertEqual(adapter.runtime_status().state, ProviderRuntimeState.AUTHENTICATION_FAILED)

        # 413 context too large
        def _too_large(_request: httpx.Request) -> httpx.Response:
            return httpx.Response(413, json={"error": {"message": f"Request too large for token {secret}"}})

        adapter_413 = GroqProviderAdapter(
            test_settings(groq_api_key=secret, groq_max_retries=1),
            transport=httpx.MockTransport(_too_large),
        )
        with self.assertRaises(ProviderAdapterError) as err_413:
            adapter_413.generate(_req())
        self.assertEqual(err_413.exception.code, "CONTEXT_LIMIT_EXCEEDED")
        self.assertEqual(err_413.exception.http_status, 413)
        self.assertNotIn(secret, err_413.exception.safe_message)

    def test_429_retry_after_honored_and_long_cooldown_fails_fast_with_header(self) -> None:
        sleeps: list[float] = []
        attempts = 0

        def _handler_short(_request: httpx.Request) -> httpx.Response:
            nonlocal attempts
            attempts += 1
            if attempts == 1:
                return httpx.Response(429, headers={"Retry-After": "1"}, json={"error": {"message": "Rate limit"}})
            return httpx.Response(
                200,
                json={
                    "model": "llama-3.1-8b-instant",
                    "choices": [{"message": {"role": "assistant", "content": "Recovered after wait"}, "finish_reason": "stop"}],
                    "usage": {"prompt_tokens": 5, "completion_tokens": 3, "total_tokens": 8},
                },
            )

        adapter = GroqProviderAdapter(
            test_settings(
                groq_api_key="gsk_test_retry_after_123456",
                groq_max_retries=1,
                groq_retry_max_wait_seconds=3.0,
            ),
            transport=httpx.MockTransport(_handler_short),
            sleep_fn=sleeps.append,
        )
        res = adapter.generate(_req(model_id="llama-3.1-8b-instant"))
        self.assertEqual(res.content, "Recovered after wait")
        self.assertEqual(sleeps, [1.0])
        self.assertEqual(adapter.runtime_status().state, ProviderRuntimeState.AVAILABLE)

        # Long Retry-After > groq_retry_max_wait_seconds -> fail fast without sleeping, forward Retry-After header
        long_sleeps: list[float] = []
        now_val = [100.0]

        def _handler_long(_request: httpx.Request) -> httpx.Response:
            return httpx.Response(429, headers={"Retry-After": "20"}, json={"error": {"message": "Busy"}})

        adapter_long = GroqProviderAdapter(
            test_settings(
                groq_api_key="gsk_test_retry_after_123456",
                groq_max_retries=2,
                groq_retry_max_wait_seconds=3.0,
            ),
            transport=httpx.MockTransport(_handler_long),
            sleep_fn=long_sleeps.append,
            clock_fn=lambda: now_val[0],
        )
        with self.assertRaises(ProviderAdapterError) as err_429:
            adapter_long.generate(_req())
        self.assertEqual(err_429.exception.code, "PROVIDER_RATE_LIMITED")
        self.assertEqual(err_429.exception.http_status, 429)
        self.assertEqual(err_429.exception.headers.get("Retry-After"), "20")
        self.assertEqual(long_sleeps, [])
        self.assertEqual(adapter_long.runtime_status().state, ProviderRuntimeState.RATE_LIMITED)

        # Advances clock beyond 20s cooldown -> returns cleanly to CONFIGURED
        now_val[0] = 125.0
        self.assertEqual(adapter_long.runtime_status().state, ProviderRuntimeState.CONFIGURED)

    def test_5xx_timeout_connection_retries_and_malformed_empty_truncation_responses(self) -> None:
        # 503 then success with jittered exponential backoff
        sleeps: list[float] = []
        calls = 0

        def _flaky_503(_request: httpx.Request) -> httpx.Response:
            nonlocal calls
            calls += 1
            if calls == 1:
                return httpx.Response(503, json={"error": {"message": "Overloaded"}})
            return httpx.Response(
                200,
                json={
                    "model": "llama-3.3-70b-versatile",
                    "choices": [{"message": {"role": "assistant", "content": "Cut off output"}, "finish_reason": "length"}],
                },
            )

        adapter_503 = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_503_1234567890", groq_max_retries=1, groq_retry_backoff_base_seconds=0.2),
            transport=httpx.MockTransport(_flaky_503),
            sleep_fn=sleeps.append,
            jitter_fn=lambda _a, _b: 1.0,
        )
        resp = adapter_503.generate(_req())
        self.assertEqual(calls, 2)
        self.assertEqual(sleeps, [0.2])
        self.assertEqual(resp.finish_reason, "length")
        self.assertFalse(resp.usage.tokens_reported_by_provider)
        self.assertIsNone(resp.usage.total_tokens)

        # Persistent ReadTimeout -> TEMPORARILY_UNAVAILABLE + PROVIDER_TIMEOUT
        def _timeout_handler(request: httpx.Request) -> httpx.Response:
            raise httpx.ReadTimeout("timed out", request=request)

        adapter_to = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_to_1234567890", groq_max_retries=1, groq_retry_backoff_base_seconds=0.05),
            transport=httpx.MockTransport(_timeout_handler),
            sleep_fn=lambda _d: None,
        )
        with self.assertRaises(ProviderAdapterError) as err_to:
            adapter_to.generate(_req())
        self.assertEqual(err_to.exception.code, "PROVIDER_TIMEOUT")
        self.assertEqual(err_to.exception.http_status, 504)
        self.assertEqual(adapter_to.runtime_status().state, ProviderRuntimeState.TEMPORARILY_UNAVAILABLE)

        # ConnectError -> PROVIDER_CONNECTION_ERROR
        def _conn_handler(request: httpx.Request) -> httpx.Response:
            raise httpx.ConnectError("refused", request=request)

        adapter_conn = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_conn_1234567890", groq_max_retries=0),
            transport=httpx.MockTransport(_conn_handler),
        )
        with self.assertRaises(ProviderAdapterError) as err_conn:
            adapter_conn.generate(_req())
        self.assertEqual(err_conn.exception.code, "PROVIDER_CONNECTION_ERROR")
        self.assertEqual(err_conn.exception.http_status, 503)

        # Malformed JSON -> MALFORMED_PROVIDER_RESPONSE
        adapter_bad_json = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_json_1234567890"),
            transport=httpx.MockTransport(lambda _r: httpx.Response(200, content=b"{not-json")),
        )
        with self.assertRaises(ProviderAdapterError) as err_json:
            adapter_bad_json.generate(_req())
        self.assertEqual(err_json.exception.code, "MALFORMED_PROVIDER_RESPONSE")

        # Empty content -> EMPTY_PROVIDER_RESPONSE
        adapter_empty = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_empty_1234567890"),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(200, json={"choices": [{"message": {"content": "   "}, "finish_reason": "stop"}]})
            ),
        )
        with self.assertRaises(ProviderAdapterError) as err_empty:
            adapter_empty.generate(_req())
        self.assertEqual(err_empty.exception.code, "EMPTY_PROVIDER_RESPONSE")

    def test_cancellation_aborts_retry_wait_cleanly(self) -> None:
        cancel_event = threading.Event()
        attempts = 0

        def _handler(_request: httpx.Request) -> httpx.Response:
            nonlocal attempts
            attempts += 1
            return httpx.Response(503, json={"error": {"message": "Retry me"}})

        adapter = GroqProviderAdapter(
            test_settings(
                groq_api_key="gsk_test_cancel_1234567890",
                groq_max_retries=2,
                groq_retry_backoff_base_seconds=2.0,
                groq_retry_max_wait_seconds=2.0,
            ),
            transport=httpx.MockTransport(_handler),
        )

        def _trigger_cancel() -> None:
            time.sleep(0.05)
            cancel_event.set()

        t = threading.Thread(target=_trigger_cancel, daemon=True)
        t.start()
        with self.assertRaises(ProviderAdapterError) as ctx:
            adapter.generate(_req(cancel_event=cancel_event))
        t.join(timeout=1.0)
        self.assertEqual(ctx.exception.code, "REQUEST_CANCELLED")
        self.assertEqual(attempts, 1)

    def test_streaming_sse_deltas_usage_and_incomplete_stream_detection(self) -> None:
        sse_body = (
            ": keepalive\n\n"
            'data: {"id":"1","model":"llama-3.3-70b-versatile","choices":[{"index":0,"delta":{"role":"assistant","content":"Hello "},"finish_reason":null}]}\n\n'
            'data: {"id":"1","model":"llama-3.3-70b-versatile","choices":[{"index":0,"delta":{"content":"Groq!"},"finish_reason":null}]}\n\n'
            'data: {"id":"1","model":"llama-3.3-70b-versatile","choices":[{"index":0,"delta":{},"finish_reason":"stop"}],"x_groq":{"id":"xg-1","usage":{"prompt_tokens":12,"completion_tokens":2,"total_tokens":14}}}\n\n'
            "data: [DONE]\n\n"
        ).encode("utf-8")

        captured_req: dict[str, object] = {}

        def _stream_handler(request: httpx.Request) -> httpx.Response:
            captured_req["body"] = json.loads(request.content.decode("utf-8"))
            return httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=sse_body)

        adapter = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_sse_1234567890"),
            transport=httpx.MockTransport(_stream_handler),
        )
        chunks = list(adapter.stream(_req()))
        self.assertTrue(captured_req["body"]["stream"])  # type: ignore[index]
        self.assertEqual(captured_req["body"]["stream_options"], {"include_usage": True})  # type: ignore[index]
        self.assertEqual([c.delta_text for c in chunks], ["Hello ", "Groq!", ""])
        self.assertTrue(chunks[-1].is_final)
        self.assertEqual(chunks[-1].finish_reason, "stop")
        assert chunks[-1].usage is not None
        self.assertEqual(chunks[-1].usage.total_tokens, 14)
        self.assertEqual(adapter.runtime_status().state, ProviderRuntimeState.AVAILABLE)

        # Truncated SSE stream without finish_reason or [DONE] -> INCOMPLETE_PROVIDER_STREAM
        incomplete_body = (
            'data: {"id":"2","model":"llama-3.3-70b-versatile","choices":[{"index":0,"delta":{"content":"Partial"},"finish_reason":null}]}\n\n'
        ).encode("utf-8")
        adapter_inc = GroqProviderAdapter(
            test_settings(groq_api_key="gsk_test_sse_inc_1234567890"),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=incomplete_body)
            ),
        )
        with self.assertRaises(ProviderAdapterError) as err_inc:
            list(adapter_inc.stream(_req()))
        self.assertEqual(err_inc.exception.code, "INCOMPLETE_PROVIDER_STREAM")

    def test_http_400_403_404_422_498_500_502_mapping_and_config_security(self) -> None:
        secret = "gsk_matrix_secret_abcdef123456"

        # 1) BackendSettings repr hides key and groq_config_issues enforces HTTPS & allowlist
        bad_url_cfg = test_settings(
            environment="production",
            groq_api_key=secret,
            groq_base_url="http://api.groq.com/openai/v1",
        )
        self.assertNotIn(secret, repr(bad_url_cfg))
        self.assertTrue(any("HTTPS" in issue for issue in bad_url_cfg.groq_config_issues()))
        adapter_bad_url = GroqProviderAdapter(bad_url_cfg)
        self.assertEqual(adapter_bad_url.runtime_status().state, ProviderRuntimeState.NOT_CONFIGURED)

        bad_model_cfg = test_settings(
            groq_api_key=secret,
            groq_default_model="unapproved-model",
            groq_allowed_models=("llama-3.3-70b-versatile",),
        )
        self.assertTrue(any("YUZIN_GROQ_ALLOWED_MODELS" in issue for issue in bad_model_cfg.groq_config_issues()))

        # 2) Non-retryable 400 / 404 / 422 map to 400 PROVIDER_BAD_REQUEST with secret scrubbing
        for status in (400, 404, 422):
            calls = [0]

            def _bad_req(_req_http: httpx.Request, st: int = status, c: list[int] = calls) -> httpx.Response:
                c[0] += 1
                return httpx.Response(st, json={"error": {"message": f"Bad param for key {secret}"}})

            adp = GroqProviderAdapter(
                test_settings(groq_api_key=secret, groq_max_retries=2),
                transport=httpx.MockTransport(_bad_req),
            )
            with self.assertRaises(ProviderAdapterError) as err:
                adp.generate(_req())
            self.assertEqual(err.exception.http_status, 400)
            self.assertEqual(err.exception.code, "PROVIDER_BAD_REQUEST")
            self.assertFalse(err.exception.retryable)
            self.assertNotIn(secret, err.exception.safe_message)
            self.assertEqual(calls[0], 1)

        # 3) 403 maps to 502 PROVIDER_AUTHENTICATION_FAILED and AUTHENTICATION_FAILED state
        adp_403 = GroqProviderAdapter(
            test_settings(groq_api_key=secret, groq_max_retries=1),
            transport=httpx.MockTransport(lambda _r: httpx.Response(403, json={"error": {"message": f"Denied {secret}"}})),
        )
        with self.assertRaises(ProviderAdapterError) as err_403:
            adp_403.generate(_req())
        self.assertEqual(err_403.exception.code, "PROVIDER_AUTHENTICATION_FAILED")
        self.assertEqual(adp_403.runtime_status().state, ProviderRuntimeState.AUTHENTICATION_FAILED)
        self.assertNotIn(secret, err_403.exception.safe_message)

        # 4) 498 flex capacity maps to retryable 429 PROVIDER_RATE_LIMITED
        adp_498 = GroqProviderAdapter(
            test_settings(groq_api_key=secret, groq_max_retries=0),
            transport=httpx.MockTransport(lambda _r: httpx.Response(498, headers={"Retry-After": "12"})),
        )
        with self.assertRaises(ProviderAdapterError) as err_498:
            adp_498.generate(_req())
        self.assertEqual(err_498.exception.code, "PROVIDER_RATE_LIMITED")
        self.assertEqual(err_498.exception.http_status, 429)
        self.assertEqual(err_498.exception.headers.get("Retry-After"), "12")
        self.assertEqual(adp_498.runtime_status().state, ProviderRuntimeState.RATE_LIMITED)

        # 5) 500 & 502 retry then fail with 503 PROVIDER_UNAVAILABLE
        for st in (500, 502):
            calls_5xx = [0]

            def _h_5xx(_r: httpx.Request, code: int = st, cnt: list[int] = calls_5xx) -> httpx.Response:
                cnt[0] += 1
                return httpx.Response(code, content=b"server fault")

            adp_5xx = GroqProviderAdapter(
                test_settings(groq_api_key=secret, groq_max_retries=1, groq_retry_backoff_base_seconds=0.01),
                transport=httpx.MockTransport(_h_5xx),
                sleep_fn=lambda _d: None,
            )
            with self.assertRaises(ProviderAdapterError) as err_5xx:
                adp_5xx.generate(_req())
            self.assertEqual(calls_5xx[0], 2)
            self.assertEqual(err_5xx.exception.code, "PROVIDER_UNAVAILABLE")
            self.assertEqual(adp_5xx.runtime_status().state, ProviderRuntimeState.TEMPORARILY_UNAVAILABLE)

    def test_sse_edge_cases_and_retry_deadline_timeout_clamping(self) -> None:
        secret = "gsk_sse_edge_secret_123456"

        # 1) Trailing usage-only chunk with choices=[] after finish_reason="stop"
        sse_trailing_usage = (
            'data: {"model":"llama-3.1-8b-instant","choices":[{"delta":{"content":"Done text"},"finish_reason":"stop"}]}\n\n'
            'data: {"model":"llama-3.1-8b-instant","choices":[],"usage":{"prompt_tokens":9,"completion_tokens":2,"total_tokens":11}}\n\n'
            "data: [DONE]\n\n"
        ).encode("utf-8")
        adp_trailing = GroqProviderAdapter(
            test_settings(groq_api_key=secret),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=sse_trailing_usage)
            ),
        )
        chunks = list(adp_trailing.stream(_req(model_id="llama-3.1-8b-instant")))
        self.assertEqual(chunks[0].delta_text, "Done text")
        self.assertTrue(chunks[-1].is_final)
        self.assertEqual(chunks[-1].finish_reason, "stop")
        assert chunks[-1].usage is not None
        self.assertEqual(chunks[-1].usage.total_tokens, 11)

        # 2) Inline SSE error JSON scrubs secret cleanly
        sse_inline_err = (
            f'data: {{"error":{{"message":"Stream key {secret} failed"}}}}\n\n'
        ).encode("utf-8")
        adp_inline_err = GroqProviderAdapter(
            test_settings(groq_api_key=secret),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=sse_inline_err)
            ),
        )
        with self.assertRaises(ProviderAdapterError) as err_inline:
            list(adp_inline_err.stream(_req()))
        self.assertEqual(err_inline.exception.code, "PROVIDER_STREAM_ERROR")
        self.assertNotIn(secret, err_inline.exception.safe_message)

        # 3) Empty SSE stream completing with [DONE] and zero text -> EMPTY_PROVIDER_RESPONSE
        adp_empty_sse = GroqProviderAdapter(
            test_settings(groq_api_key=secret),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(
                    200,
                    headers={"Content-Type": "text/event-stream"},
                    content=b'data: {"choices":[{"delta":{},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n',
                )
            ),
        )
        with self.assertRaises(ProviderAdapterError) as err_empty:
            list(adp_empty_sse.stream(_req()))
        self.assertEqual(err_empty.exception.code, "EMPTY_PROVIDER_RESPONSE")

        # 4) Malformed JSON inside SSE -> MALFORMED_PROVIDER_RESPONSE
        adp_bad_sse = GroqProviderAdapter(
            test_settings(groq_api_key=secret),
            transport=httpx.MockTransport(
                lambda _r: httpx.Response(200, headers={"Content-Type": "text/event-stream"}, content=b"data: {bad\n\n")
            ),
        )
        with self.assertRaises(ProviderAdapterError) as err_bad:
            list(adp_bad_sse.stream(_req()))
        self.assertEqual(err_bad.exception.code, "MALFORMED_PROVIDER_RESPONSE")

        # 5) Remaining deadline timeout clamping on retry
        recorded_timeouts: list[dict[str, float | None]] = []
        now_clock = [10.0]

        def _timeout_capture(request: httpx.Request) -> httpx.Response:
            recorded_timeouts.append(dict(request.extensions.get("timeout", {})))
            if len(recorded_timeouts) == 1:
                now_clock[0] += 3.5  # Simulate slow first attempt
                return httpx.Response(503, content=b"retry")
            return httpx.Response(
                200,
                json={"choices": [{"message": {"content": "ok"}, "finish_reason": "stop"}]},
            )

        adp_deadline = GroqProviderAdapter(
            test_settings(
                groq_api_key=secret,
                groq_timeout_seconds=5.0,
                groq_connect_timeout_seconds=4.0,
                groq_max_retries=1,
                groq_retry_backoff_base_seconds=0.1,
            ),
            transport=httpx.MockTransport(_timeout_capture),
            sleep_fn=lambda d: now_clock.__setitem__(0, now_clock[0] + d),
            jitter_fn=lambda _a, _b: 1.0,
            clock_fn=lambda: now_clock[0],
        )
        out = adp_deadline.generate(_req())
        self.assertEqual(out.content, "ok")
        self.assertEqual(len(recorded_timeouts), 2)
        first_read = recorded_timeouts[0]["read"]
        second_read = recorded_timeouts[1]["read"]
        assert first_read is not None and second_read is not None
        self.assertAlmostEqual(first_read, 5.0, places=2)
        self.assertLess(second_read, 2.0)


if __name__ == "__main__":
    unittest.main()
