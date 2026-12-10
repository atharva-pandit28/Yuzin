from __future__ import annotations

import asyncio
import json
import os
import signal
import socket
import subprocess
import sys
import tempfile
import time
import unittest
import urllib.error
import urllib.request

import httpx

import app.main as app_main
from app.api.fastapi_app import create_fastapi_app
from app.main import build_dispatcher
from tests.fakes import (
    SHARED_RSA_SIGNER,
    FakeAppCheckVerifier,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)

_BACKEND_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))


def _free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def _wait_for_port(host: str, port: int, timeout: float = 10.0) -> None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            with socket.create_connection((host, port), timeout=0.25):
                return
        except OSError:
            time.sleep(0.1)
    raise RuntimeError(f"Uvicorn server failed to bind {host}:{port} within {timeout}s")


def _http_call(method: str, url: str, headers: dict[str, str] | None = None, body: bytes | None = None) -> tuple[int, dict[str, str], dict]:
    req = urllib.request.Request(url, data=body, headers=headers or {}, method=method)
    try:
        with urllib.request.urlopen(req, timeout=5) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, {k.lower(): v for k, v in resp.headers.items()}, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8")
        return err.code, {k.lower(): v for k, v in err.headers.items()}, (json.loads(raw) if raw else {})


class FastApiAsgiAndUvicornTests(unittest.TestCase):
    def test_fastapi_asgi_app_inprocess_routes_auth_cors_payload_limits_and_shutdown(self) -> None:
        self.assertIsNotNone(app_main.app, "Default ASGI app (`app.main:app`) must initialize when fastapi is installed")

        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "asgi_test.sqlite3")
            disp = build_dispatcher(
                settings=test_settings(
                    storage_backend="sqlite",
                    sqlite_db_path=db_path,
                    max_request_body_bytes=4096,
                ),
                token_verifier=make_test_verifier(),
                app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
                adapters=[StubProviderAdapter(report_tokens=True)],
            )
            fastapi_app = create_fastapi_app(disp)

            async def _run_asgi_checks() -> None:
                transport = httpx.ASGITransport(app=fastapi_app)
                async with httpx.AsyncClient(transport=transport, base_url="http://testserver") as client:
                    # /health & /ready
                    h = await client.get("/health")
                    self.assertEqual(h.status_code, 200)
                    self.assertEqual(h.json()["status"], "ok")

                    r = await client.get("/ready")
                    self.assertEqual(r.status_code, 200)
                    self.assertTrue(r.json()["ready"])
                    self.assertEqual(r.json()["checks"]["storage"]["mode"], "sqlite_local")

                    # Missing auth -> 401
                    unauth = await client.get("/v1/providers")
                    self.assertEqual(unauth.status_code, 401)
                    self.assertEqual(unauth.json()["error"]["code"], "MISSING_TOKEN")

                    # Disallowed CORS Origin -> 403
                    bad_cors = await client.get("/health", headers={"Origin": "https://evil.example"})
                    self.assertEqual(bad_cors.status_code, 403)

                    # Valid preflight -> 204
                    preflight = await client.options(
                        "/v1/conversations/generate",
                        headers={
                            "Origin": "https://yuzin.app",
                            "Access-Control-Request-Method": "POST",
                        },
                    )
                    self.assertEqual(preflight.status_code, 204)
                    self.assertEqual(preflight.headers.get("access-control-allow-origin"), "https://yuzin.app")

                    tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-asgi-1")
                    auth_headers = {
                        "Authorization": f"Bearer {tok}",
                        "X-Firebase-AppCheck": "valid-ac",
                        "Origin": "https://yuzin.app",
                    }

                    # Payload > max_request_body_bytes (4096) -> 413
                    oversized = valid_generate_payload(message="x" * 5000)
                    r_big = await client.post("/v1/conversations/generate", headers=auth_headers, content=oversized)
                    self.assertEqual(r_big.status_code, 413)
                    self.assertEqual(r_big.json()["error"]["code"], "PAYLOAD_TOO_LARGE")

                    # Valid authenticated generate
                    r_ok = await client.post(
                        "/v1/conversations/generate",
                        headers=auth_headers,
                        content=valid_generate_payload(conversation_id="conv-asgi", request_id="req-asgi-1", message="Hello ASGI"),
                    )
                    self.assertEqual(r_ok.status_code, 200)
                    self.assertEqual(r_ok.json()["owner_uid"], "uid-asgi-1")
                    self.assertEqual(r_ok.json()["content"], "Reply: Hello ASGI")

            try:
                asyncio.run(_run_asgi_checks())
            finally:
                disp.shutdown(wait=False)

    def test_real_uvicorn_subprocess_serves_app_main_app_and_gracefully_shuts_down(self) -> None:
        port = _free_port()
        env = dict(os.environ)
        env["PYTHONPATH"] = _BACKEND_DIR
        env["YUZIN_ENV"] = "development"
        env["YUZIN_APP_CHECK_ENFORCEMENT"] = "required"
        env["YUZIN_REQUIRE_HTTPS"] = "false"

        proc = subprocess.Popen(
            [
                sys.executable,
                "-m",
                "uvicorn",
                "app.main:app",
                "--host",
                "127.0.0.1",
                "--port",
                str(port),
                "--log-level",
                "warning",
            ],
            cwd=_BACKEND_DIR,
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
        )
        try:
            _wait_for_port("127.0.0.1", port, timeout=10.0)
            base = f"http://127.0.0.1:{port}"

            s_h, h_hdrs, h_json = _http_call("GET", f"{base}/health")
            self.assertEqual(s_h, 200)
            self.assertEqual(h_json["status"], "ok")
            self.assertEqual(h_hdrs.get("x-content-type-options"), "nosniff")

            s_r, _, r_json = _http_call("GET", f"{base}/ready")
            self.assertEqual(s_r, 200)
            self.assertIn("firebase_auth_verifier", r_json["checks"])
            self.assertIn("storage", r_json["checks"])

            s_unauth, _, j_unauth = _http_call("GET", f"{base}/v1/providers")
            self.assertEqual(s_unauth, 401)
            self.assertEqual(j_unauth["error"]["code"], "MISSING_TOKEN")

            s_cors, _, j_cors = _http_call("GET", f"{base}/health", headers={"Origin": "https://untrusted.test"})
            self.assertEqual(s_cors, 403)
            self.assertEqual(j_cors["error"]["code"], "CORS_ORIGIN_DENIED")

            # Live Uvicorn routes Bearer malformed JWT directly into real FirebaseAdminIdTokenVerifier -> 401 INVALID_TOKEN
            s_bad_tok, _, j_bad_tok = _http_call(
                "GET",
                f"{base}/v1/providers",
                headers={"Authorization": "Bearer malformed_jwt"},
            )
            self.assertEqual(s_bad_tok, 401)
            self.assertEqual(j_bad_tok["error"]["code"], "INVALID_TOKEN")

            # Clean SIGTERM graceful shutdown
            proc.send_signal(signal.SIGTERM)
            ret = proc.wait(timeout=8.0)
            self.assertIn(ret, (0, -signal.SIGTERM), f"Expected clean Uvicorn SIGTERM exit, got {ret}")
            with self.assertRaises(OSError):
                with socket.create_connection(("127.0.0.1", port), timeout=0.5):
                    pass
        finally:
            if proc.poll() is None:
                proc.kill()
                proc.wait(timeout=5.0)
            for stream in (proc.stdout, proc.stderr):
                if stream is not None:
                    stream.close()


if __name__ == "__main__":
    unittest.main()
