from __future__ import annotations

import threading
from typing import Protocol

from app.core.errors import BadRequestError, ForbiddenError
from app.storage.interfaces import OwnershipStore


ConversationOwnershipStore = OwnershipStore


class FirestoreSessionOwnershipHook(Protocol):
    def verify_session_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        ...


class InMemoryConversationOwnershipStore:
    """
    Development/test-only in-memory ownership store.
    Does not reveal whether another user's conversation exists when denying access.
    """

    def __init__(self, firestore_owner_lookup: FirestoreSessionOwnershipHook | None = None) -> None:
        self._lock = threading.Lock()
        self._owners: dict[str, str] = {}
        self._firestore_hook = firestore_owner_lookup

    def is_ready(self) -> tuple[bool, str]:
        return True, "in_memory_ownership_store_dev_only"

    def assert_and_bind_owner(self, conversation_id: str, authenticated_uid: str) -> None:
        clean_conv = (conversation_id or "").strip()
        clean_uid = (authenticated_uid or "").strip()
        if not clean_conv:
            raise BadRequestError("INVALID_CONVERSATION_ID", "conversation_id must not be empty.")
        if not clean_uid:
            raise ForbiddenError("OWNERSHIP_REQUIRED", "Authenticated UID is required.")

        if self._firestore_hook is not None:
            self._firestore_hook.verify_session_owner(clean_conv, clean_uid)

        with self._lock:
            existing_owner = self._owners.get(clean_conv)
            if existing_owner is None:
                self._owners[clean_conv] = clean_uid
                return
            if existing_owner != clean_uid:
                raise ForbiddenError(
                    "CONVERSATION_OWNERSHIP_VIOLATION",
                    "Access denied: conversation is unavailable for this account.",
                )

    def get_owner(self, conversation_id: str) -> str | None:
        with self._lock:
            return self._owners.get((conversation_id or "").strip())

    def delete_owner_records(self, authenticated_uid: str) -> int:
        with self._lock:
            targets = [cid for cid, owner in self._owners.items() if owner == authenticated_uid]
            for cid in targets:
                del self._owners[cid]
            return len(targets)


def assert_no_client_uid_spoofing(
    authenticated_uid: str,
    header_owner_hint: str | None = None,
) -> None:
    if header_owner_hint and header_owner_hint.strip() and header_owner_hint.strip() != authenticated_uid:
        raise ForbiddenError(
            "UID_MISMATCH",
            "Client owner hint does not match verified Firebase token UID.",
        )
