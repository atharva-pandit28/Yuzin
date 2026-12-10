from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import json
import os
import signal
import subprocess
import sys
import tempfile
import unittest
import urllib.error
import urllib.request

from tests.fakes import SHARED_RSA_SIGNER, valid_generate_payload

_BACKEND_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))

_WORKER_SCRIPT = r"""
import os, signal, sys
from app.api.http_server import LocalBackendHttpServer
from app.core.config import BackendSettings
from app.main import build_dispatcher
from app.security.firebase_auth import RsaPublicKey, Rs256JwtTokenVerifier
from tests.fakes import FakeAppCheckVerifier, StubProviderAdapter

pub_n = int(os.environ["YUZIN_TEST_PUB_N"])
pub_e = int(os.environ["YUZIN_TEST_PUB_E"])
db_path = os.environ["YUZIN_SQLITE_PATH"]

cfg = BackendSettings(
    environment="development",
    require_https=False,
    storage_backend="sqlite",
    sqlite_db_path=db_path,
    storage_timeout_seconds=5.0,
    app_check_enforcement="required",
    user_rate_limit_requests=int(os.environ.get("TEST_USER_RL", "30")),
    user_rate_limit_window_seconds=int(os.environ.get("TEST_USER_WINDOW", "60")),
    ip_rate_limit_requests=int(os.environ.get("TEST_IP_RL", "60")),
    ip_rate_limit_window_seconds=60,
    daily_user_request_limit=int(os.environ.get("TEST_DAILY_REQ", "250")),
    monthly_user_request_limit=5000,
    daily_user_token_limit=120000,
    monthly_user_token_limit=2000000,
    cors_allowed_origins=("https://yuzin.app",),
)

verifier = Rs256JwtTokenVerifier(
    project_id="gen-lang-client-0148336519",
    public_keys_by_kid={"yuzin-phase29-test-kid": RsaPublicKey(n=pub_n, e=pub_e)},
)
disp = build_dispatcher(
    settings=cfg,
    token_verifier=verifier,
    app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
    adapters=[StubProviderAdapter(report_tokens=True)],
)
server = LocalBackendHttpServer(disp, host="127.0.0.1", port=0)

def _stop(_sig, _frame):
    server.stop()
    sys.exit(0)

signal.signal(signal.SIGTERM, _stop)
signal.signal(signal.SIGINT, _stop)

_, port = server.address
print(f"READY:{port}", flush=True)
try:
    server.serve_forever()
finally:
    server.stop()
"""


def _spawn_worker(
    db_path: str,
    *,
    user_rl: int = 30,
    user_window: int = 60,
    ip_rl: int = 60,
    daily_req: int = 250,
) -> tuple[subprocess.Popen[str], str]:
    env = dict(os.environ)
    env["PYTHONPATH"] = _BACKEND_DIR
    env["YUZIN_SQLITE_PATH"] = db_path
    env["YUZIN_TEST_PUB_N"] = str(SHARED_RSA_SIGNER.public_key.n)
    env["YUZIN_TEST_PUB_E"] = str(SHARED_RSA_SIGNER.public_key.e)
    env["TEST_USER_RL"] = str(user_rl)
    env["TEST_USER_WINDOW"] = str(user_window)
    env["TEST_IP_RL"] = str(ip_rl)
    env["TEST_DAILY_REQ"] = str(daily_req)

    proc = subprocess.Popen(
        [sys.executable, "-c", _WORKER_SCRIPT],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        env=env,
        cwd=_BACKEND_DIR,
    )
    assert proc.stdout is not None
    line = proc.stdout.readline().strip()
    if not line.startswith("READY:"):
        stderr = proc.stderr.read() if proc.stderr else ""
        proc.kill()
        proc.wait(timeout=5)
        raise RuntimeError(f"Worker process failed to start: stdout={line!r} stderr={stderr!r}")
    port = int(line.split(":", 1)[1])
    return proc, f"http://127.0.0.1:{port}"


def _stop_worker(proc: subprocess.Popen[str]) -> None:
    if proc.poll() is None:
        proc.send_signal(signal.SIGTERM)
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=5)
    for stream in (proc.stdout, proc.stderr):
        if stream is not None:
            stream.close()


def _http_json(method: str, url: str, headers: dict[str, str], body: bytes | None = None) -> tuple[int, dict]:
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=5) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as err:
        return err.code, json.loads(err.read().decode("utf-8"))


class MultiProcessAndRestartTests(unittest.TestCase):
    def test_two_os_processes_share_quotas_ownership_idempotency_and_survive_restart(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "shared_quota.sqlite3")
            proc_a, url_a = _spawn_worker(db_path, user_rl=50, ip_rl=100, daily_req=5)
            proc_b, url_b = _spawn_worker(db_path, user_rl=50, ip_rl=100, daily_req=5)
            proc_c: subprocess.Popen[str] | None = None
            try:
                self.assertNotEqual(proc_a.pid, proc_b.pid)
                self.assertNotEqual(url_a, url_b)

                alice_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice-mp")
                bob_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-bob-mp")
                headers_a = {
                    "Authorization": f"Bearer {alice_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "Content-Type": "application/json",
                }
                headers_b = {
                    "Authorization": f"Bearer {bob_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "Content-Type": "application/json",
                }

                # 1. Alice generates on Instance A -> creates persistent ownership & quota #1
                s1, j1 = _http_json(
                    "POST",
                    f"{url_a}/v1/conversations/generate",
                    headers_a,
                    valid_generate_payload(conversation_id="conv-mp-1", request_id="req-mp-1", message="Hello from A"),
                )
                self.assertEqual(s1, 200)
                self.assertEqual(j1["owner_uid"], "uid-alice-mp")

                # 2. Bob attempts Alice's conversation_id on Instance B -> blocked 403 immediately
                s_bob, j_bob = _http_json(
                    "POST",
                    f"{url_b}/v1/conversations/generate",
                    headers_b,
                    valid_generate_payload(conversation_id="conv-mp-1", request_id="req-bob-1"),
                )
                self.assertEqual(s_bob, 403)
                self.assertEqual(j_bob["error"]["code"], "CONVERSATION_OWNERSHIP_VIOLATION")

                # 3. Fire 8 concurrent requests for Alice split across BOTH Instance A & Instance B
                # Remaining daily quota = 5 - 1 = 4 -> MUST allow exactly 4 more (total 5) and reject 4 with 429!
                def _call_idx(i: int) -> tuple[int, dict]:
                    target_url = url_a if i % 2 == 0 else url_b
                    return _http_json(
                        "POST",
                        f"{target_url}/v1/conversations/generate",
                        headers_a,
                        valid_generate_payload(
                            conversation_id="conv-mp-1",
                            request_id=f"req-mp-conc-{i}",
                            message=f"Burst {i}",
                        ),
                    )

                with ThreadPoolExecutor(max_workers=8) as pool:
                    outcomes = list(pool.map(_call_idx, range(8)))

                ok_count = sum(1 for code, _ in outcomes if code == 200)
                quota_count = sum(
                    1 for code, body in outcomes if code == 429 and body.get("error", {}).get("code") == "USER_QUOTA_EXCEEDED"
                )
                self.assertEqual(ok_count, 4, f"Expected exact quota=4 remaining across two OS processes, got {outcomes}")
                self.assertEqual(quota_count, 4, f"Expected exact 4 quota rejections, got {outcomes}")

                # 4. Kill Instance A and spawn brand-new Instance C on the same DB (process restart durability)
                _stop_worker(proc_a)
                proc_c, url_c = _spawn_worker(db_path, user_rl=50, ip_rl=100, daily_req=5)
                self.assertNotEqual(proc_c.pid, proc_a.pid)

                # Replay req-mp-1 on brand-new Instance C -> succeeds via persistent idempotency cache without quota hit!
                s_replay, j_replay = _http_json(
                    "POST",
                    f"{url_c}/v1/conversations/generate",
                    headers_a,
                    valid_generate_payload(conversation_id="conv-mp-1", request_id="req-mp-1", message="Hello from A"),
                )
                self.assertEqual(s_replay, 200)
                self.assertEqual(j_replay["content"], j1["content"])

                # New request for Alice on Instance C -> STILL blocked 429 USER_QUOTA_EXCEEDED!
                s_after_restart, j_after_restart = _http_json(
                    "POST",
                    f"{url_c}/v1/conversations/generate",
                    headers_a,
                    valid_generate_payload(conversation_id="conv-mp-1", request_id="req-mp-after-restart"),
                )
                self.assertEqual(s_after_restart, 429)
                self.assertEqual(j_after_restart["error"]["code"], "USER_QUOTA_EXCEEDED")

                # Ownership still intact after restart
                s_bob_after, _ = _http_json(
                    "POST",
                    f"{url_c}/v1/conversations/generate",
                    headers_b,
                    valid_generate_payload(conversation_id="conv-mp-1", request_id="req-bob-after"),
                )
                self.assertEqual(s_bob_after, 403)
            finally:
                _stop_worker(proc_a)
                _stop_worker(proc_b)
                if proc_c is not None:
                    _stop_worker(proc_c)

    def test_two_os_processes_share_rate_limits_across_instances_and_restart(self) -> None:
        import time as _time

        # Ensure the 5-request + process-restart sequence runs cleanly inside a single 300s window
        if (_time.time() % 300) > 280:
            _time.sleep(300 - (_time.time() % 300) + 0.2)

        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = os.path.join(tmpdir, "shared_ratelimit.sqlite3")
            proc_a, url_a = _spawn_worker(db_path, user_rl=4, user_window=300, ip_rl=100, daily_req=50)
            proc_b, url_b = _spawn_worker(db_path, user_rl=4, user_window=300, ip_rl=100, daily_req=50)
            proc_c: subprocess.Popen[str] | None = None
            try:
                tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-charlie-rl")
                headers = {"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "valid-ac"}

                # 2 requests on Instance A + 2 requests on Instance B == 4 allowed
                self.assertEqual(_http_json("GET", f"{url_a}/v1/providers", headers)[0], 200)
                self.assertEqual(_http_json("GET", f"{url_a}/v1/providers", headers)[0], 200)
                self.assertEqual(_http_json("GET", f"{url_b}/v1/providers", headers)[0], 200)
                self.assertEqual(_http_json("GET", f"{url_b}/v1/providers", headers)[0], 200)

                # Restart Instance A -> 5th request on Instance C MUST still be rejected 429 RATE_LIMIT_EXCEEDED!
                _stop_worker(proc_a)
                proc_c, url_c = _spawn_worker(db_path, user_rl=4, user_window=300, ip_rl=100, daily_req=50)
                s5, j5 = _http_json("GET", f"{url_c}/v1/providers", headers)
                self.assertEqual(s5, 429)
                self.assertEqual(j5["error"]["code"], "RATE_LIMIT_EXCEEDED")
            finally:
                _stop_worker(proc_a)
                _stop_worker(proc_b)
                if proc_c is not None:
                    _stop_worker(proc_c)


if __name__ == "__main__":
    unittest.main()
