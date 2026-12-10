from __future__ import annotations

import base64
from dataclasses import dataclass
import hashlib
import json
import time
from typing import Any, Callable, Protocol

from app.core.errors import ServiceUnavailableError, UnauthorizedError


@dataclass(frozen=True)
class AuthenticatedPrincipal:
    uid: str
    email: str | None = None
    email_verified: bool = False
    auth_provider: str = "firebase"
    issued_at: int = 0
    expires_at: int = 0
    token_id: str | None = None


class IdTokenVerifier(Protocol):
    def is_ready(self) -> tuple[bool, str]:
        ...

    def verify_bearer_header(self, authorization_header: str | None) -> AuthenticatedPrincipal:
        ...


def extract_bearer_token(authorization_header: str | None) -> str:
    if not authorization_header or not authorization_header.strip():
        raise UnauthorizedError("MISSING_TOKEN", "Missing Authorization Bearer token.")
    parts = authorization_header.strip().split(None, 1)
    if len(parts) != 2 or parts[0].lower() != "bearer" or not parts[1].strip():
        raise UnauthorizedError(
            "INVALID_AUTH_HEADER",
            "Authorization header must use Bearer token format.",
        )
    token = parts[1].strip()
    if len(token) > 16_384:
        raise UnauthorizedError("INVALID_TOKEN", "Authorization token exceeds maximum size.")
    return token


def _b64url_decode(segment: str) -> bytes:
    padding = "=" * ((4 - len(segment) % 4) % 4)
    try:
        return base64.urlsafe_b64decode(segment + padding)
    except Exception as exc:
        raise UnauthorizedError("INVALID_TOKEN", "Malformed Firebase ID token encoding.") from exc


# DER prefix for SHA-256 DigestInfo inside RSASSA-PKCS1-v1_5
_SHA256_DIGEST_INFO_PREFIX = bytes.fromhex("3031300d060960864801650304020105000420")


@dataclass(frozen=True)
class RsaPublicKey:
    n: int
    e: int


def verify_pkcs1_v15_sha256(message: bytes, signature: bytes, public_key: RsaPublicKey) -> bool:
    key_bytes = (public_key.n.bit_length() + 7) // 8
    if key_bytes < 128 or len(signature) != key_bytes:
        return False
    sig_int = int.from_bytes(signature, "big")
    em_int = pow(sig_int, public_key.e, public_key.n)
    em = em_int.to_bytes(key_bytes, "big")
    digest = hashlib.sha256(message).digest()
    t = _SHA256_DIGEST_INFO_PREFIX + digest
    ps_len = key_bytes - len(t) - 3
    if ps_len < 8:
        return False
    expected = b"\x00\x01" + (b"\xff" * ps_len) + b"\x00" + t
    return em == expected


class Rs256JwtTokenVerifier:
    """
    Cryptographic RS256 verifier validating Firebase-shaped ID token claims and RSA signatures.
    Intended for deterministic verification tests or injected public-key sets when official
    firebase-admin external network access is unavailable.
    """

    def __init__(
        self,
        project_id: str,
        public_keys_by_kid: dict[str, RsaPublicKey],
        clock_fn: Callable[[], float] = time.time,
        revoked_uids_fn: Callable[[str, int], bool] | None = None,
        clock_skew_seconds: int = 30,
    ) -> None:
        self._project_id = project_id.strip()
        self._public_keys = dict(public_keys_by_kid)
        self._clock = clock_fn
        self._is_revoked = revoked_uids_fn
        self._clock_skew = max(0, int(clock_skew_seconds))

    def is_ready(self) -> tuple[bool, str]:
        if not self._project_id or not self._public_keys:
            return False, "RS256 public key registry is empty."
        return True, "rs256_verifier_ready"

    def verify_bearer_header(self, authorization_header: str | None) -> AuthenticatedPrincipal:
        token = extract_bearer_token(authorization_header)
        segments = token.split(".")
        if len(segments) != 3:
            raise UnauthorizedError("INVALID_TOKEN", "Invalid Firebase ID token format.")

        header_raw, payload_raw, sig_raw = segments
        try:
            header = json.loads(_b64url_decode(header_raw).decode("utf-8"))
            claims = json.loads(_b64url_decode(payload_raw).decode("utf-8"))
        except UnauthorizedError:
            raise
        except Exception as exc:
            raise UnauthorizedError("INVALID_TOKEN", "Unreadable Firebase ID token payload.") from exc

        if not isinstance(header, dict) or not isinstance(claims, dict):
            raise UnauthorizedError("INVALID_TOKEN", "Invalid Firebase ID token structure.")

        alg = header.get("alg")
        if alg != "RS256":
            raise UnauthorizedError("INVALID_TOKEN", "Unsupported token signing algorithm.")
        kid = header.get("kid")
        if not isinstance(kid, str) or kid not in self._public_keys:
            raise UnauthorizedError("INVALID_TOKEN", "Unknown or missing signing key ID.")

        signature = _b64url_decode(sig_raw)
        signing_input = f"{header_raw}.{payload_raw}".encode("ascii")
        if not verify_pkcs1_v15_sha256(signing_input, signature, self._public_keys[kid]):
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token signature verification failed.")

        now = int(self._clock())
        exp = claims.get("exp")
        iat = claims.get("iat")
        if not isinstance(exp, (int, float)) or not isinstance(iat, (int, float)):
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token missing required timestamps.")
        if now >= int(exp) + self._clock_skew:
            raise UnauthorizedError("TOKEN_EXPIRED", "Firebase ID token has expired.")
        if int(iat) - self._clock_skew > now:
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token issued in the future.")

        auth_time = claims.get("auth_time")
        if auth_time is not None and (not isinstance(auth_time, (int, float)) or int(auth_time) - self._clock_skew > now):
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token auth_time is invalid.")

        expected_iss = f"https://securetoken.google.com/{self._project_id}"
        if claims.get("iss") != expected_iss:
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token issuer mismatch.")
        if claims.get("aud") != self._project_id:
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token audience mismatch.")

        sub = claims.get("sub")
        if not isinstance(sub, str) or not sub.strip() or len(sub) > 128:
            raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token subject (UID) is invalid.")
        uid = sub.strip()

        if self._is_revoked is not None and self._is_revoked(uid, int(auth_time or iat)):
            raise UnauthorizedError("TOKEN_REVOKED", "Firebase ID token has been revoked.")

        firebase_meta = claims.get("firebase") if isinstance(claims.get("firebase"), dict) else {}
        provider = firebase_meta.get("sign_in_provider") if isinstance(firebase_meta.get("sign_in_provider"), str) else "firebase"
        email = claims.get("email") if isinstance(claims.get("email"), str) else None
        email_verified = bool(claims.get("email_verified", False))
        return AuthenticatedPrincipal(
            uid=uid,
            email=email,
            email_verified=email_verified,
            auth_provider=provider or "firebase",
            issued_at=int(iat),
            expires_at=int(exp),
            token_id=claims.get("jti") if isinstance(claims.get("jti"), str) else None,
        )


class FirebaseAdminIdTokenVerifier:
    """
    Production Firebase ID token verifier using the official Firebase Admin Python SDK
    (`firebase_admin.auth.verify_id_token(..., check_revoked=...)`).
    Fails closed whenever the SDK or service credentials are unavailable.
    """

    def __init__(self, project_id: str, check_revoked: bool = True) -> None:
        self._project_id = project_id.strip()
        self._check_revoked = check_revoked
        self._sdk_error: str | None = None
        self._firebase_admin: Any = None
        self._auth_module: Any = None
        self._initialize_sdk()

    def _initialize_sdk(self) -> None:
        try:
            import firebase_admin  # type: ignore
            from firebase_admin import auth as firebase_auth  # type: ignore

            if not firebase_admin._apps:  # noqa: SLF001
                options = {"projectId": self._project_id} if self._project_id else None
                firebase_admin.initialize_app(options=options)
            self._firebase_admin = firebase_admin
            self._auth_module = firebase_auth
            self._sdk_error = None
        except Exception as exc:
            self._firebase_admin = None
            self._auth_module = None
            self._sdk_error = f"{type(exc).__name__}: firebase-admin unavailable or unconfigured"

    def is_ready(self) -> tuple[bool, str]:
        if self._auth_module is None:
            return False, self._sdk_error or "firebase-admin is not initialized."
        return True, "firebase_admin_ready"

    def verify_bearer_header(self, authorization_header: str | None) -> AuthenticatedPrincipal:
        token = extract_bearer_token(authorization_header)
        if self._auth_module is None:
            raise ServiceUnavailableError(
                "AUTH_VERIFIER_UNAVAILABLE",
                "Authentication service is not configured in this environment.",
                retryable=False,
            )

        auth = self._auth_module
        try:
            decoded = auth.verify_id_token(token, check_revoked=self._check_revoked)
        except Exception as exc:
            name = type(exc).__name__
            if name == "ExpiredIdTokenError":
                raise UnauthorizedError("TOKEN_EXPIRED", "Firebase ID token has expired.") from exc
            if name == "RevokedIdTokenError":
                raise UnauthorizedError("TOKEN_REVOKED", "Firebase ID token has been revoked.") from exc
            if name in {"InvalidIdTokenError", "UserDisabledError", "ValueError"}:
                raise UnauthorizedError("INVALID_TOKEN", "Firebase ID token is invalid.") from exc
            if name in {
                "CertificateFetchError",
                "UnavailableError",
                "DeadlineExceededError",
                "InternalError",
                "InsufficientPermissionError",
                "UnexpectedResponseError",
                "ConfigurationNotFoundError",
                "DefaultCredentialsError",
                "RefreshError",
                "TransportError",
            }:
                raise ServiceUnavailableError(
                    "AUTH_VERIFIER_UNAVAILABLE",
                    "Authentication service or signing certificates unavailable.",
                    retryable=True,
                ) from exc
            raise UnauthorizedError("INVALID_TOKEN", "Authentication verification failed.") from exc

        uid = str(decoded.get("uid") or decoded.get("sub") or "").strip()
        if not uid:
            raise UnauthorizedError("INVALID_TOKEN", "Verified Firebase token missing UID.")

        firebase_meta = decoded.get("firebase") if isinstance(decoded.get("firebase"), dict) else {}
        provider = firebase_meta.get("sign_in_provider") if isinstance(firebase_meta.get("sign_in_provider"), str) else "firebase"
        return AuthenticatedPrincipal(
            uid=uid,
            email=decoded.get("email"),
            email_verified=bool(decoded.get("email_verified", False)),
            auth_provider=provider or "firebase",
            issued_at=int(decoded.get("iat") or 0),
            expires_at=int(decoded.get("exp") or 0),
            token_id=decoded.get("jti"),
        )
