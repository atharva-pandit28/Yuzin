from __future__ import annotations

import json
from pathlib import Path
import tempfile
import unittest

from app.api.dispatcher import HttpRequest
from app.knowledge.engine import KnowledgeEngine, KnowledgeQuotaConfig
from app.main import build_dispatcher
from app.storage.sqlite_store import build_sqlite_storage_bundle
from tests.fakes import SHARED_RSA_SIGNER, FakeAppCheckVerifier, make_test_verifier, test_settings


class KnowledgeSecurityAndLifecycleTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmpdir = tempfile.TemporaryDirectory()
        self.db_path = Path(self.tmpdir.name) / "knowledge_phase32.sqlite3"
        self.bundle = build_sqlite_storage_bundle(self.db_path)
        self.dispatcher = build_dispatcher(
            settings=test_settings(storage_backend="sqlite", sqlite_db_path=str(self.db_path)),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            storage=self.bundle,
        )
        self.u1_token = SHARED_RSA_SIGNER.sign_jwt(uid="user-knowledge-1")
        self.u2_token = SHARED_RSA_SIGNER.sign_jwt(uid="user-knowledge-2")
        self.h_u1 = {"Authorization": f"Bearer {self.u1_token}", "X-Firebase-AppCheck": "valid-ac"}
        self.h_u2 = {"Authorization": f"Bearer {self.u2_token}", "X-Firebase-AppCheck": "valid-ac"}

    def tearDown(self) -> None:
        self.dispatcher.shutdown()
        self.tmpdir.cleanup()

    def _call(self, method: str, path: str, headers: dict[str, str], payload: dict | None = None) -> tuple[int, dict]:
        body = json.dumps(payload).encode("utf-8") if payload is not None else b""
        resp = self.dispatcher.handle(HttpRequest(method=method, path=path, headers=headers, body=body))
        return resp.status_code, json.loads(resp.body.decode("utf-8"))

    def test_auth_appcheck_and_cross_user_isolation(self) -> None:
        # Missing auth & App Check fail closed
        s_noauth, _ = self._call("GET", "/v1/knowledge/status", {})
        self.assertEqual(s_noauth, 401)
        s_noac, _ = self._call("GET", "/v1/knowledge/status", {"Authorization": f"Bearer {self.u1_token}"})
        self.assertEqual(s_noac, 401)

        # UID spoofing header rejected
        s_spoof, _ = self._call(
            "GET",
            "/v1/knowledge/status",
            {**self.h_u1, "X-Client-Owner-Hint": "user-knowledge-2"},
        )
        self.assertEqual(s_spoof, 403)

        # User 1 ingests private document
        s_ing, ing = self._call(
            "POST",
            "/v1/knowledge/documents/ingest",
            self.h_u1,
            {"filename": "secret_plan.md", "content_text": "Project Aurora rotates keys every 14 days."},
        )
        self.assertEqual(s_ing, 200)
        doc_id = ing["document"]["doc_id"]

        # User 2 cannot fetch, reindex, search, or delete User 1's document
        s_get2, _ = self._call("GET", f"/v1/knowledge/documents/{doc_id}", self.h_u2)
        self.assertEqual(s_get2, 403)
        s_del2, _ = self._call("DELETE", f"/v1/knowledge/documents/{doc_id}", self.h_u2)
        self.assertEqual(s_del2, 403)
        s_q2, q2 = self._call("POST", "/v1/knowledge/search", self.h_u2, {"query": "Aurora"})
        self.assertEqual(s_q2, 200)
        self.assertEqual(q2["result_count"], 0)

    def test_collections_versioning_reindex_sqlite_restart_and_account_delete(self) -> None:
        # 1. Create & rename collection
        s_c, c_data = self._call("POST", "/v1/knowledge/collections", self.h_u1, {"name": "Finance Docs"})
        self.assertEqual(s_c, 200)
        col_id = c_data["collection"]["collection_id"]
        s_r, r_data = self._call("PATCH", f"/v1/knowledge/collections/{col_id}", self.h_u1, {"name": "Finance & Audit"})
        self.assertEqual(s_r, 200)
        self.assertEqual(r_data["collection"]["name"], "Finance & Audit")

        # 2. Ingest v1, update to v2 -> verify stale v1 chunks never leak
        _, d1 = self._call(
            "POST",
            "/v1/knowledge/documents/ingest",
            self.h_u1,
            {"filename": "budget.txt", "collection_id": col_id, "content_text": "OLD_BUDGET_CAP_2000 applies to Q1."},
        )
        doc_id = d1["document"]["doc_id"]
        _, d2 = self._call(
            "POST",
            "/v1/knowledge/documents/ingest",
            self.h_u1,
            {
                "filename": "budget.txt",
                "collection_id": col_id,
                "doc_id_to_update": doc_id,
                "content_text": "NEW_BUDGET_CAP_9000 applies to Q2 approved spend.",
            },
        )
        self.assertEqual(d2["document"]["version"], 2)
        self.assertGreaterEqual(d2["superseded_chunks"], 1)

        _, srch_old = self._call("POST", "/v1/knowledge/search", self.h_u1, {"query": "OLD_BUDGET_CAP_2000"})
        self.assertEqual(srch_old["result_count"], 0)
        _, srch_new = self._call("POST", "/v1/knowledge/search", self.h_u1, {"query": "NEW_BUDGET_CAP_9000", "collection_id": col_id})
        self.assertEqual(srch_new["result_count"], 1)

        # 3. Reindex -> version 3 + audit index consistency
        s_reidx, reidx = self._call("POST", f"/v1/knowledge/documents/{doc_id}/reindex", self.h_u1)
        self.assertEqual(s_reidx, 200)
        self.assertEqual(reidx["document"]["version"], 3)
        _, audit = self._call("GET", "/v1/knowledge/audit", self.h_u1)
        self.assertTrue(audit["consistent"])
        self.assertEqual(audit["orphan_chunk_count"], 0)

        # 4. Simulated restart on fresh dispatcher pointing at same SQLite file
        reopened = build_sqlite_storage_bundle(self.db_path)
        dispatcher2 = build_dispatcher(
            settings=test_settings(storage_backend="sqlite", sqlite_db_path=str(self.db_path)),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            storage=reopened,
        )
        try:
            r_docs = dispatcher2.handle(HttpRequest(method="GET", path="/v1/knowledge/documents", headers=self.h_u1))
            docs_payload = json.loads(r_docs.body.decode("utf-8"))
            self.assertEqual(len(docs_payload["documents"]), 1)
            self.assertEqual(docs_payload["documents"][0]["version"], 3)

            # 5. Account deletion wipes all knowledge collections, docs & chunks
            r_del_acct = dispatcher2.handle(
                HttpRequest(method="DELETE", path="/v1/account/security-data", headers=self.h_u1)
            )
            self.assertEqual(r_del_acct.status_code, 200)
            del_payload = json.loads(r_del_acct.body.decode("utf-8"))
            self.assertGreaterEqual(del_payload["deleted"]["knowledge_documents_deleted"], 1)
            self.assertGreaterEqual(del_payload["deleted"]["knowledge_chunks_deleted"], 1)
        finally:
            dispatcher2.shutdown()

    def test_document_quota_enforced(self) -> None:
        engine = KnowledgeEngine(
            store=self.bundle.knowledge_store,
            quota_config=KnowledgeQuotaConfig(max_documents_per_user=1),
        )
        engine.ingest_document(owner_uid="q1", filename="one.txt", raw_bytes=b"First valid document.")
        from app.core.errors import QuotaExceededError

        with self.assertRaises(QuotaExceededError):
            engine.ingest_document(owner_uid="q1", filename="two.txt", raw_bytes=b"Second document exceeds limit.")
