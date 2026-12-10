from __future__ import annotations

import json
from pathlib import Path
import tempfile
import unittest

from app.api.dispatcher import HttpRequest
from app.api.fastapi_app import create_fastapi_app
from app.main import build_dispatcher
from app.storage.sqlite_store import build_sqlite_storage_bundle
from tests.fakes import FakeAppCheckVerifier, SHARED_RSA_SIGNER, make_test_verifier, test_settings


class TestEvalHistoryOwnershipAndPolicy(unittest.TestCase):
    def _build_with_sqlite(self, db_path: Path):
        return build_dispatcher(
            settings=test_settings(storage_backend="sqlite", sqlite_db_path=str(db_path)),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required"),
            storage=build_sqlite_storage_bundle(db_path),
        )

    @staticmethod
    def _headers(uid: str) -> dict[str, str]:
        token = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
        return {
            "Authorization": f"Bearer {token}",
            "X-Firebase-AppCheck": "valid-appcheck-token",
            "Content-Type": "application/json",
        }

    def test_sqlite_persistence_cross_account_isolation_and_account_deletion(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            db_path = Path(tmp) / "eval_history.sqlite3"
            d1 = self._build_with_sqlite(db_path)

            run_resp = d1.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/evaluations/run",
                    headers=self._headers("uid-owner-a"),
                    body=json.dumps({"case_ids": ["dev_gen_01", "dev_reas_01"]}).encode("utf-8"),
                )
            )
            self.assertEqual(run_resp.status_code, 200)
            run_data = json.loads(run_resp.body.decode("utf-8"))
            run_id = run_data["run_id"]
            d1.shutdown()

            # Simulate restart with fresh dispatcher reading the same WAL SQLite file
            d2 = self._build_with_sqlite(db_path)
            try:
                owner_get = d2.handle(
                    HttpRequest(
                        method="GET",
                        path=f"/v1/evaluations/runs/{run_id}",
                        headers=self._headers("uid-owner-a"),
                    )
                )
                self.assertEqual(owner_get.status_code, 200)

                # Cross-account access MUST fail cleanly
                other_get = d2.handle(
                    HttpRequest(
                        method="GET",
                        path=f"/v1/evaluations/runs/{run_id}",
                        headers=self._headers("uid-owner-b"),
                    )
                )
                self.assertEqual(other_get.status_code, 404)

                # Delete via account security-data endpoint removes eval history + approvals too
                del_resp = d2.handle(
                    HttpRequest(
                        method="DELETE",
                        path="/v1/account/security-data",
                        headers=self._headers("uid-owner-a"),
                    )
                )
                self.assertEqual(del_resp.status_code, 200)
                deleted = json.loads(del_resp.body.decode("utf-8"))["deleted"]
                self.assertEqual(deleted["eval_runs_deleted"], 1)

                after_del = d2.handle(
                    HttpRequest(
                        method="GET",
                        path="/v1/evaluations/runs",
                        headers=self._headers("uid-owner-a"),
                    )
                )
                self.assertEqual(json.loads(after_del.body.decode("utf-8"))["runs"], [])
            finally:
                d2.shutdown()

    def test_human_approval_gate_and_privacy_controls_enforced_strictly(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            db_path = Path(tmp) / "policy_gate.sqlite3"
            dispatcher = self._build_with_sqlite(db_path)
            try:
                hdrs = self._headers("uid-admin-1")

                # 1. Reject private conversation ingestion in eval
                priv_resp = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/evaluations/run",
                        headers=hdrs,
                        body=json.dumps({"includes_private_conversation": True}).encode("utf-8"),
                    )
                )
                self.assertEqual(priv_resp.status_code, 403)
                self.assertEqual(
                    json.loads(priv_resp.body.decode("utf-8"))["error"]["code"],
                    "PRIVATE_CONVERSATIONS_FORBIDDEN_IN_EVAL",
                )

                # Run clean benchmark first
                run_resp = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/evaluations/run",
                        headers=hdrs,
                        body=json.dumps({"case_ids": ["dev_safe_01", "dev_inst_01"]}).encode("utf-8"),
                    )
                )
                run_id = json.loads(run_resp.body.decode("utf-8"))["run_id"]

                # 2. Auto-promotion blocked even if human_approved=True
                auto_resp = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/evaluations/policy/approve",
                        headers=hdrs,
                        body=json.dumps(
                            {
                                "human_approved": True,
                                "auto_apply": True,
                                "target_provider": "groq",
                                "target_model": "llama-3.3-70b-versatile",
                                "run_id": run_id,
                                "justification": "Attempt automatic promotion",
                            }
                        ).encode("utf-8"),
                    )
                )
                self.assertEqual(auto_resp.status_code, 403)
                self.assertEqual(
                    json.loads(auto_resp.body.decode("utf-8"))["error"]["code"],
                    "AUTO_PROMOTION_DISABLED",
                )

                # 3. Missing human_approved blocked
                no_human = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/evaluations/policy/approve",
                        headers=hdrs,
                        body=json.dumps(
                            {
                                "human_approved": False,
                                "target_provider": "groq",
                                "target_model": "llama-3.3-70b-versatile",
                                "run_id": run_id,
                                "justification": "Trying without confirmation",
                            }
                        ).encode("utf-8"),
                    )
                )
                self.assertEqual(no_human.status_code, 403)
                self.assertEqual(
                    json.loads(no_human.body.decode("utf-8"))["error"]["code"],
                    "HUMAN_APPROVAL_REQUIRED",
                )

                # 4. Valid explicit human approval succeeds & records manual-rollout status
                ok_appr = dispatcher.handle(
                    HttpRequest(
                        method="POST",
                        path="/v1/evaluations/policy/approve",
                        headers=hdrs,
                        body=json.dumps(
                            {
                                "human_approved": True,
                                "target_provider": "groq",
                                "target_model": "llama-3.3-70b-versatile",
                                "run_id": run_id,
                                "justification": "Verified safe & high-accuracy Phase 31 dev benchmark.",
                            }
                        ).encode("utf-8"),
                    )
                )
                self.assertEqual(ok_appr.status_code, 200)
                appr_data = json.loads(ok_appr.body.decode("utf-8"))["approval"]
                self.assertEqual(appr_data["status"], "RECORDED_PENDING_MANUAL_ROLLOUT")
            finally:
                dispatcher.shutdown()

    def test_fastapi_asgi_evaluations_routes_work_end_to_end(self) -> None:
        from fastapi.testclient import TestClient

        with tempfile.TemporaryDirectory() as tmp:
            dispatcher = self._build_with_sqlite(Path(tmp) / "asgi_eval.sqlite3")
            app = create_fastapi_app(dispatcher)
            hdrs = self._headers("uid-asgi-1")
            with TestClient(app) as client:
                ds = client.get("/v1/evaluations/datasets", headers=hdrs)
                self.assertEqual(ds.status_code, 200)
                self.assertEqual(len(ds.json()["datasets"]), 2)

                run = client.post(
                    "/v1/evaluations/run",
                    headers=hdrs,
                    json={"dataset_version": "heldout-v1"},
                )
                self.assertEqual(run.status_code, 200)
                self.assertEqual(run.json()["total_cases"], 9)

                cmp_res = client.get(
                    "/v1/evaluations/compare?dataset_version=heldout-v1&split=held_out",
                    headers=hdrs,
                )
                self.assertEqual(cmp_res.status_code, 200)
                entries = {e["provider_id"]: e for e in cmp_res.json()["entries"]}
                self.assertEqual(entries["gemini"]["availability_status"], "NOT_AVAILABLE")
                self.assertEqual(entries["groq"]["availability_status"], "COMPLETED")


if __name__ == "__main__":
    unittest.main()
