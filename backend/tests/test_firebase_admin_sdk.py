from __future__ import annotations

import unittest
from unittest.mock import patch

import firebase_admin
from firebase_admin import app_check as fb_app_check
from firebase_admin import auth as fb_auth
from google.api_core import exceptions as google_exceptions

from app.core.errors import ForbiddenError, ServiceUnavailableError, StorageUnavailableError, UnauthorizedError
from app.security.app_check import FirebaseAdminAppCheckVerifier
from app.security.firebase_auth import FirebaseAdminIdTokenVerifier
from app.storage.firestore_store import FirestoreSecurityStorage


class FirebaseAdminSdkIntegrationTests(unittest.TestCase):
    def test_firebase_admin_id_token_verifier_real_sdk_initialization_and_exceptions(self) -> None:
        verifier = FirebaseAdminIdTokenVerifier(
            project_id="gen-lang-client-0148336519",
            check_revoked=True,
        )
        ready, detail = verifier.is_ready()
        self.assertTrue(ready, f"Expected real firebase-admin verifier ready, got {detail}")

        # 1. Valid decoded claims returned by firebase_admin.auth.verify_id_token(..., check_revoked=True)
        with patch.object(
            fb_auth,
            "verify_id_token",
            return_value={
                "uid": "uid-firebase-real-1",
                "email": "yuzin.user@example.com",
                "email_verified": True,
                "iat": 1700000000,
                "exp": 1700003600,
                "firebase": {"sign_in_provider": "google.com"},
            },
        ) as mock_verify:
            principal = verifier.verify_bearer_header("Bearer real-looking.jwt.token")
            mock_verify.assert_called_once_with("real-looking.jwt.token", check_revoked=True)
            self.assertEqual(principal.uid, "uid-firebase-real-1")
            self.assertEqual(principal.auth_provider, "google.com")
            self.assertTrue(principal.email_verified)

        # 2. Official SDK ExpiredIdTokenError -> 401 TOKEN_EXPIRED
        with patch.object(
            fb_auth,
            "verify_id_token",
            side_effect=fb_auth.ExpiredIdTokenError("expired", cause=RuntimeError("exp")),
        ):
            with self.assertRaises(UnauthorizedError) as ctx_exp:
                verifier.verify_bearer_header("Bearer expired.jwt.token")
            self.assertEqual(ctx_exp.exception.code, "TOKEN_EXPIRED")

        # 3. Official SDK RevokedIdTokenError -> 401 TOKEN_REVOKED
        with patch.object(
            fb_auth,
            "verify_id_token",
            side_effect=fb_auth.RevokedIdTokenError("revoked"),
        ):
            with self.assertRaises(UnauthorizedError) as ctx_rev:
                verifier.verify_bearer_header("Bearer revoked.jwt.token")
            self.assertEqual(ctx_rev.exception.code, "TOKEN_REVOKED")

        # 4. Official SDK InvalidIdTokenError -> 401 INVALID_TOKEN
        with patch.object(
            fb_auth,
            "verify_id_token",
            side_effect=fb_auth.InvalidIdTokenError("invalid"),
        ):
            with self.assertRaises(UnauthorizedError) as ctx_inv:
                verifier.verify_bearer_header("Bearer invalid.jwt.token")
            self.assertEqual(ctx_inv.exception.code, "INVALID_TOKEN")

        # 5. Official SDK CertificateFetchError -> 503 AUTH_VERIFIER_UNAVAILABLE (fail-closed)
        with patch.object(
            fb_auth,
            "verify_id_token",
            side_effect=fb_auth.CertificateFetchError("cert fetch fail", cause=RuntimeError("net")),
        ):
            with self.assertRaises(ServiceUnavailableError) as ctx_cert:
                verifier.verify_bearer_header("Bearer any.jwt.token")
            self.assertEqual(ctx_cert.exception.code, "AUTH_VERIFIER_UNAVAILABLE")

        # 6. Malformed string passed directly into real firebase_admin.auth.verify_id_token without mocking
        with self.assertRaises(UnauthorizedError) as ctx_real_malformed:
            verifier.verify_bearer_header("Bearer not_a_valid_jwt")
        self.assertEqual(ctx_real_malformed.exception.code, "INVALID_TOKEN")

    def test_firebase_admin_app_check_verifier_real_sdk_paths(self) -> None:
        # Ensure default firebase_admin app exists
        if not firebase_admin._apps:  # noqa: SLF001
            firebase_admin.initialize_app(options={"projectId": "gen-lang-client-0148336519"})

        ac = FirebaseAdminAppCheckVerifier(enforcement_mode="required")
        ready, _ = ac.is_ready()
        self.assertTrue(ready)

        with patch.object(
            fb_app_check,
            "verify_token",
            return_value={"app_id": "1:519376884017:android:yuzin", "sub": "1:519376884017:android:yuzin"},
        ) as mock_ac:
            outcome = ac.verify_header("mock-valid-appcheck-jwt")
            mock_ac.assert_called_once_with("mock-valid-appcheck-jwt")
            self.assertTrue(outcome.verified)
            self.assertTrue(outcome.enforced)
            self.assertEqual(outcome.app_id, "1:519376884017:android:yuzin")

        # Real unmocked SDK rejects invalid token format with ForbiddenError(403 APP_CHECK_INVALID)
        with self.assertRaises(ForbiddenError) as ctx_bad_ac:
            ac.verify_header("not.a.real.appcheck")
        self.assertEqual(ctx_bad_ac.exception.code, "APP_CHECK_INVALID")

    def test_firestore_security_storage_recognizes_real_google_api_core_exceptions(self) -> None:
        class _RealExcTx:
            def __init__(self, exc: Exception) -> None:
                self._exc = exc

            def _clean_up(self) -> None:
                return None

            def _begin(self) -> None:
                return None

            def _commit(self) -> None:
                raise self._exc

            def _rollback(self) -> None:
                return None

        class _RealExcClient:
            def __init__(self, exc: Exception) -> None:
                self._exc = exc

            def transaction(self) -> _RealExcTx:
                return _RealExcTx(self._exc)

        # Real google.api_core.exceptions.Aborted -> retried and raises 503 after max attempts
        s_aborted = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="db",
            max_transaction_attempts=2,
            client=_RealExcClient(google_exceptions.Aborted("aborted")),
        )
        with self.assertRaises(StorageUnavailableError) as err_a:
            s_aborted._run_transaction(lambda _tx: None)
        self.assertEqual(err_a.exception.code, "STORAGE_UNAVAILABLE")

        # Real google.api_core.exceptions.DeadlineExceeded -> immediate 503 timeout error
        s_deadline = FirestoreSecurityStorage(
            project_id="gen-lang-client-0148336519",
            database_id="db",
            max_transaction_attempts=5,
            client=_RealExcClient(google_exceptions.DeadlineExceeded("deadline")),
        )
        with self.assertRaises(StorageUnavailableError) as err_d:
            s_deadline._run_transaction(lambda _tx: None)
        self.assertEqual(err_d.exception.code, "STORAGE_UNAVAILABLE")


if __name__ == "__main__":
    unittest.main()
