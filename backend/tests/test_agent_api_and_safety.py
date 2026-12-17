from __future__ import annotations

import json
import time
import unittest

from app.agent.models import ActionRiskLevel, ExecutionState
from app.api.dispatcher import HttpRequest
from app.core.errors import ForbiddenError
from app.main import build_dispatcher
from tests.fakes import (
    FakeAppCheckVerifier,
    SHARED_RSA_SIGNER,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
)


class AgentApiAndSafetyTests(unittest.TestCase):
    def _dispatcher(self):
        cfg = test_settings()
        return build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required"),
            adapters=[StubProviderAdapter(provider_id="groq", model_id="llama-3.3-70b-versatile")],
        )

    def _headers(self, uid: str) -> dict[str, str]:
        token = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
        return {
            "Authorization": f"Bearer {token}",
            "X-Firebase-AppCheck": "valid-appcheck-token",
            "Content-Type": "application/json",
        }

    def test_auth_and_app_check_required_on_agent_routes(self) -> None:
        d = self._dispatcher()
        try:
            self.assertEqual(d.handle(HttpRequest(method="GET", path="/v1/agent/diagnostics")).status_code, 401)
            tok = SHARED_RSA_SIGNER.sign_jwt(uid="u_alpha")
            no_ac = d.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/agent/tools",
                    headers={"Authorization": f"Bearer {tok}"},
                )
            )
            self.assertEqual(no_ac.status_code, 401)
        finally:
            d.shutdown()

    def test_anti_self_approval_cross_owner_and_replay_protection(self) -> None:
        d = self._dispatcher()
        try:
            d.agent_engine.register_tool_handler("note.manage", lambda u, a, s: {"summary": "Deleted"})
            headers_a = self._headers("owner_a")
            headers_b = self._headers("owner_b")

            # Submit HIGH risk delete action
            submit = d.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/agent/tasks",
                    headers={**headers_a, "Idempotency-Key": "idem-del-1"},
                    body=json.dumps({"message": "Delete my secret budget note", "conversation_id": "conv_a"}).encode(),
                )
            )
            self.assertEqual(submit.status_code, 200)
            submitted = json.loads(submit.body)
            task = submitted["task"]
            self.assertEqual(task["state"], ExecutionState.AWAITING_CONFIRMATION.value)
            conf_id = task["pending_confirmation"]["confirmation_id"]
            self.assertEqual(task["pending_confirmation"]["risk_level"], ActionRiskLevel.HIGH.value)

            # Duplicate idempotency key returns identical task instead of duplicating
            replay_submit = d.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/agent/tasks",
                    headers={**headers_a, "Idempotency-Key": "idem-del-1"},
                    body=json.dumps({"message": "Delete my secret budget note", "conversation_id": "conv_a"}).encode(),
                )
            )
            self.assertEqual(replay_submit.status_code, 200)
            self.assertTrue(json.loads(replay_submit.body)["replayed"])

            # Cross-account access rejected
            cross_get = d.handle(
                HttpRequest(
                    method="GET",
                    path=f"/v1/agent/tasks/{task['task_id']}",
                    headers=headers_b,
                )
            )
            self.assertEqual(cross_get.status_code, 403)

            # Model self-approval rejected
            self_approve = d.handle(
                HttpRequest(
                    method="POST",
                    path=f"/v1/agent/tasks/{task['task_id']}/confirm",
                    headers=headers_a,
                    body=json.dumps(
                        {
                            "confirmation_id": conf_id,
                            "approved": True,
                            "proposed_by_model": True,
                        }
                    ).encode(),
                )
            )
            self.assertEqual(self_approve.status_code, 403)

            # Legitimate confirmation executes step
            confirm_ok = d.handle(
                HttpRequest(
                    method="POST",
                    path=f"/v1/agent/tasks/{task['task_id']}/confirm",
                    headers=headers_a,
                    body=json.dumps({"confirmation_id": conf_id, "approved": True}).encode(),
                )
            )
            self.assertEqual(confirm_ok.status_code, 200)
            self.assertEqual(json.loads(confirm_ok.body)["task"]["state"], ExecutionState.COMPLETED.value)

            # Reusing same confirmation token on a second task fails
            second = d.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/agent/tasks",
                    headers=headers_a,
                    body=json.dumps({"message": "Delete my draft note", "conversation_id": "conv_a"}).encode(),
                )
            )
            second_task = json.loads(second.body)["task"]
            reuse_attempt = d.handle(
                HttpRequest(
                    method="POST",
                    path=f"/v1/agent/tasks/{second_task['task_id']}/confirm",
                    headers=headers_a,
                    body=json.dumps({"confirmation_id": conf_id, "approved": True}).encode(),
                )
            )
            self.assertEqual(reuse_attempt.status_code, 403)
        finally:
            d.shutdown()

    def test_account_deletion_and_diagnostics_redaction_and_cancel(self) -> None:
        d = self._dispatcher()
        try:
            headers_a = self._headers("owner_del")
            # Submit task with fake token-like string to verify audit redaction
            create_resp = d.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/agent/tasks",
                    headers=headers_a,
                    body=json.dumps(
                        {
                            "message": "Share this text: bearer gsk_testsecret1234567890",
                            "conversation_id": "conv_del",
                        }
                    ).encode(),
                )
            )
            self.assertEqual(create_resp.status_code, 200)
            task = json.loads(create_resp.body)["task"]
            self.assertNotIn("gsk_testsecret1234567890", json.dumps(task))

            # Diagnostics shows pending confirmation and zero raw secrets
            diag = d.handle(HttpRequest(method="GET", path="/v1/agent/diagnostics", headers=headers_a))
            self.assertEqual(diag.status_code, 200)
            diag_json = json.loads(diag.body)
            self.assertEqual(diag_json["pending_confirmations_count"], 1)
            self.assertNotIn("gsk_testsecret1234567890", json.dumps(diag_json))

            # Cancel pending task cleanly
            cancel_resp = d.handle(
                HttpRequest(
                    method="POST",
                    path=f"/v1/agent/tasks/{task['task_id']}/cancel",
                    headers=headers_a,
                )
            )
            self.assertEqual(cancel_resp.status_code, 200)
            self.assertEqual(json.loads(cancel_resp.body)["task"]["state"], ExecutionState.CANCELLED.value)

            # Account security deletion clears agent state cleanly
            del_resp = d.handle(HttpRequest(method="DELETE", path="/v1/account/security-data", headers=headers_a))
            self.assertEqual(del_resp.status_code, 200)
            deleted = json.loads(del_resp.body)["deleted"]
            self.assertGreaterEqual(deleted["agent_records_deleted"], 1)

            diag_after = json.loads(
                d.handle(HttpRequest(method="GET", path="/v1/agent/diagnostics", headers=headers_a)).body
            )
            self.assertEqual(diag_after["total_tasks"], 0)
        finally:
            d.shutdown()

    def test_stale_expired_confirmation_rejected(self) -> None:
        d = self._dispatcher()
        try:
            d.agent_engine.safety._ttl_ms = 1
            headers_a = self._headers("owner_exp")
            res = json.loads(
                d.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/agent/tasks",
                        headers=headers_a,
                        body=json.dumps({"message": "Delete my expired note", "conversation_id": "c_exp"}).encode(),
                    )
                ).body
            )["task"]
            conf_id = res["pending_confirmation"]["confirmation_id"]
            time.sleep(0.02)
            expired_confirm = d.handle(
                HttpRequest(
                    method="POST",
                    path=f"/v1/agent/tasks/{res['task_id']}/confirm",
                    headers=headers_a,
                    body=json.dumps({"confirmation_id": conf_id, "approved": True}).encode(),
                )
            )
            self.assertEqual(expired_confirm.status_code, 403)
        finally:
            d.shutdown()
