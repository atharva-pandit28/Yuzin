from __future__ import annotations

import json
import time
import unittest

from app.api.dispatcher import HttpRequest
from app.main import build_dispatcher
from app.security.app_check import FirebaseAdminAppCheckVerifier
from app.security.firebase_auth import FirebaseAdminIdTokenVerifier
from app.security.redaction import redact_text
from tests.fakes import (
    SECONDARY_RSA_SIGNER,
    SHARED_RSA_SIGNER,
    FakeAppCheckVerifier,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
    valid_generate_payload,
)


class AuthAndSecurityTests(unittest.TestCase):
    def setUp(self) -> None:
        self.stub = StubProviderAdapter()
        self.verifier = make_test_verifier(revoked_uids={"uid-revoked-user"})
        self.app_check = FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"})
        self.dispatcher = build_dispatcher(
            settings=test_settings(),
            token_verifier=self.verifier,
            app_check_verifier=self.app_check,
            adapters=[self.stub],
        )

    def tearDown(self) -> None:
        self.dispatcher.orchestrator.shutdown(wait=False)

    def test_01_auth_success_derives_uid_from_verified_rs256_jwt(self) -> None:
        token = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice-99")
        res = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={
                    "Authorization": f"Bearer {token}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "Content-Type": "application/json",
                },
                body=valid_generate_payload(conversation_id="conv-alice", request_id="req-01"),
            )
        )
        self.assertEqual(res.status_code, 200)
        body = json.loads(res.body)
        self.assertEqual(body["owner_uid"], "uid-alice-99")
        self.assertEqual(self.stub.calls[0].owner_uid, "uid-alice-99")

    def test_02_invalid_signature_wrong_aud_wrong_iss_alg_none_rejected_401(self) -> None:
        bad_tokens = [
            SECONDARY_RSA_SIGNER.sign_jwt(uid="uid-a", kid=SHARED_RSA_SIGNER.kid),  # forged sig for kid
            SHARED_RSA_SIGNER.sign_jwt(uid="uid-a", audience="other-firebase-project"),
            SHARED_RSA_SIGNER.sign_jwt(uid="uid-a", issuer="https://evil.example.com"),
            SHARED_RSA_SIGNER.sign_jwt(uid="uid-a", alg="none"),
            "not.a.jwt",
        ]
        for idx, bad_tok in enumerate(bad_tokens):
            res = self.dispatcher.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={
                        "Authorization": f"Bearer {bad_tok}",
                        "X-Firebase-AppCheck": "valid-ac",
                    },
                )
            )
            self.assertEqual(res.status_code, 401, f"Failed on case {idx}")
            self.assertEqual(json.loads(res.body)["error"]["code"], "INVALID_TOKEN")

    def test_03_expired_token_rejected_401_token_expired(self) -> None:
        now = int(time.time())
        expired_tok = SHARED_RSA_SIGNER.sign_jwt(
            uid="uid-alice",
            issued_at=now - 7200,
            expires_at=now - 3600,
            auth_time=now - 7200,
        )
        res = self.dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/providers",
                headers={
                    "Authorization": f"Bearer {expired_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
            )
        )
        self.assertEqual(res.status_code, 401)
        self.assertEqual(json.loads(res.body)["error"]["code"], "TOKEN_EXPIRED")

    def test_04_revoked_token_and_fail_closed_admin_verifier(self) -> None:
        revoked_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-revoked-user")
        res = self.dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/providers",
                headers={
                    "Authorization": f"Bearer {revoked_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
            )
        )
        self.assertEqual(res.status_code, 401)
        self.assertEqual(json.loads(res.body)["error"]["code"], "TOKEN_REVOKED")

        # Unapproved storage or require_https=False in production MUST fail closed (503 PRODUCTION_SECURITY_NOT_READY)
        misconfigured_prod = build_dispatcher(
            settings=test_settings(environment="production", require_https=False, storage_backend="memory"),
            token_verifier=FirebaseAdminIdTokenVerifier(project_id="gen-lang-client-0148336519"),
            app_check_verifier=self.app_check,
        )
        try:
            fail_policy = misconfigured_prod.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={
                        "Authorization": f"Bearer {SHARED_RSA_SIGNER.sign_jwt()}",
                        "X-Firebase-AppCheck": "valid-ac",
                    },
                )
            )
            self.assertEqual(fail_policy.status_code, 503)
            self.assertEqual(json.loads(fail_policy.body)["error"]["code"], "PRODUCTION_SECURITY_NOT_READY")
        finally:
            misconfigured_prod.shutdown(wait=False)

        # Even with valid HTTPS + Firestore storage policy, unavailable Firebase Auth SDK MUST fail closed (503)
        from app.storage.firestore_store import build_firestore_storage_bundle

        unready_auth = FirebaseAdminIdTokenVerifier(project_id="gen-lang-client-0148336519")
        unready_auth._auth_module = None  # Simulate SDK/ADC unavailable
        unready_auth._sdk_error = "Simulated SDK unavailability"
        ready_firestore_bundle = build_firestore_storage_bundle(
            project_id="gen-lang-client-0148336519",
            database_id="test-db",
            client=object(),  # Non-None dummy handle for readiness check before auth
        )
        prod_disp = build_dispatcher(
            settings=test_settings(
                environment="production",
                require_https=True,
                trust_proxy_headers=True,
                storage_backend="firestore",
            ),
            token_verifier=unready_auth,
            app_check_verifier=self.app_check,
            storage=ready_firestore_bundle,
        )
        try:
            fail_res = prod_disp.handle(
                HttpRequest(
                    method="GET",
                    path="/v1/providers",
                    headers={
                        "Authorization": f"Bearer {SHARED_RSA_SIGNER.sign_jwt()}",
                        "X-Firebase-AppCheck": "valid-ac",
                        "X-Forwarded-Proto": "https",
                    },
                )
            )
            self.assertEqual(fail_res.status_code, 503)
            self.assertEqual(json.loads(fail_res.body)["error"]["code"], "AUTH_VERIFIER_UNAVAILABLE")
        finally:
            prod_disp.shutdown(wait=False)

    def test_05_missing_auth_header_rejected_401(self) -> None:
        res = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={"X-Firebase-AppCheck": "valid-ac"},
                body=valid_generate_payload(),
            )
        )
        self.assertEqual(res.status_code, 401)
        self.assertEqual(json.loads(res.body)["error"]["code"], "MISSING_TOKEN")

    def test_06_app_check_fail_closed_and_honest_modes(self) -> None:
        tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice")
        missing_ac = self.dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/providers",
                headers={"Authorization": f"Bearer {tok}"},
            )
        )
        self.assertEqual(missing_ac.status_code, 401)
        self.assertEqual(json.loads(missing_ac.body)["error"]["code"], "APP_CHECK_REQUIRED")

        invalid_ac = self.dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/providers",
                headers={"Authorization": f"Bearer {tok}", "X-Firebase-AppCheck": "forged-token"},
            )
        )
        self.assertEqual(invalid_ac.status_code, 403)
        self.assertEqual(json.loads(invalid_ac.body)["error"]["code"], "APP_CHECK_INVALID")

        # Real FirebaseAdminAppCheckVerifier fails closed with 503 when SDK is unavailable in required mode
        unready_ac = FirebaseAdminAppCheckVerifier(enforcement_mode="required")
        unready_ac._app_check_module = None
        unready_ac._sdk_error = "SDK unavailable"
        outcome_ready, _ = unready_ac.is_ready()
        self.assertFalse(outcome_ready)

        # Optional staging mode never fakes verification when token is omitted
        opt_ac = FakeAppCheckVerifier(mode="optional")
        opt_outcome = opt_ac.verify_header(None)
        self.assertFalse(opt_outcome.verified)
        self.assertEqual(opt_outcome.mode, "optional")

    def test_07_ownership_isolation_and_spoofed_uid_rejection(self) -> None:
        alice_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice")
        bob_tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-bob")

        first = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={
                    "Authorization": f"Bearer {alice_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
                body=valid_generate_payload(conversation_id="shared-conv-id", request_id="r1"),
            )
        )
        self.assertEqual(first.status_code, 200)

        # Bob attempts to access Alice's conversation_id -> 403
        cross_user = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={
                    "Authorization": f"Bearer {bob_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
                body=valid_generate_payload(conversation_id="shared-conv-id", request_id="r2"),
            )
        )
        self.assertEqual(cross_user.status_code, 403)
        self.assertEqual(json.loads(cross_user.body)["error"]["code"], "CONVERSATION_OWNERSHIP_VIOLATION")

        # Client header owner hint spoofing -> 403
        header_spoof = self.dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/usage",
                headers={
                    "Authorization": f"Bearer {alice_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                    "X-Client-Owner-Hint": "uid-bob",
                },
            )
        )
        self.assertEqual(header_spoof.status_code, 403)
        self.assertEqual(json.loads(header_spoof.body)["error"]["code"], "UID_MISMATCH")

        # Body uid spoofing -> 403
        body_spoof = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={
                    "Authorization": f"Bearer {alice_tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
                body=valid_generate_payload(conversation_id="conv-2", request_id="r3", user_id="uid-bob"),
            )
        )
        self.assertEqual(body_spoof.status_code, 403)
        self.assertEqual(json.loads(body_spoof.body)["error"]["code"], "UID_SPOOFING_REJECTED")

    def test_15_secret_redaction_and_no_private_prompt_logging(self) -> None:
        raw = (
            "Authorization: Bearer eyJhbGciOiJSUzI1NiJ9.payload.sig "
            "key=AIzaSyTestGoogleKey1234567 gsk_supersecretkeyvalue123456 "
            "sk-openai1234567890 user@example.com https://host/x?signature=secret999"
        )
        cleaned = redact_text(raw)
        for forbidden in ("eyJhbGciOi", "AIzaSyTestGoogleKey", "gsk_supersecretkeyvalue", "sk-openai123", "user@example.com", "secret999"):
            self.assertNotIn(forbidden, cleaned)

        tok = SHARED_RSA_SIGNER.sign_jwt(uid="uid-alice")
        private_msg = "My private medical diary entry secret-phrase-7788"
        res = self.dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers={
                    "Authorization": f"Bearer {tok}",
                    "X-Firebase-AppCheck": "valid-ac",
                },
                body=valid_generate_payload(conversation_id="conv-priv", request_id="req-priv", message=private_msg),
            )
        )
        self.assertEqual(res.status_code, 200)
        all_logged_json = "\n".join(ev.to_json() for ev in self.dispatcher.logger.recent_events())
        self.assertNotIn(private_msg, all_logged_json)
        self.assertNotIn("uid-alice", all_logged_json)  # Only pseudonymous uid_hash is logged

    def test_require_https_enforced_in_production_mode(self) -> None:
        prod_disp = build_dispatcher(
            settings=test_settings(environment="production", require_https=True, trust_proxy_headers=True),
            token_verifier=self.verifier,
            app_check_verifier=self.app_check,
            adapters=[self.stub],
        )
        try:
            plain_http = prod_disp.handle(HttpRequest(method="GET", path="/health", scheme="http"))
            self.assertEqual(plain_http.status_code, 403)
            self.assertEqual(json.loads(plain_http.body)["error"]["code"], "HTTPS_REQUIRED")

            proxied_https = prod_disp.handle(
                HttpRequest(
                    method="GET",
                    path="/health",
                    scheme="http",
                    headers={"X-Forwarded-Proto": "https"},
                )
            )
            self.assertEqual(proxied_https.status_code, 200)
        finally:
            prod_disp.orchestrator.shutdown(wait=False)
