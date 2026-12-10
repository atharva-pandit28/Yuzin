from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import tempfile
import unittest

from app.api.dispatcher import HttpRequest
from app.main import build_dispatcher
from app.providers.base import (
    NormalizedProviderRequest,
    NormalizedProviderResponse,
    NormalizedProviderUsage,
    ProviderCapabilities,
)
from app.services.extensions import ExtensionContext, MemoryRetrieverHook, ReservedExtensionHooks
from app.storage.sqlite_store import build_sqlite_storage_bundle
from tests.fakes import SHARED_RSA_SIGNER, FakeAppCheckVerifier, make_test_verifier, test_settings


class _RecordingProviderAdapter:
    def __init__(self) -> None:
        self.last_system_prompt = ""

    @property
    def capabilities(self) -> ProviderCapabilities:
        return ProviderCapabilities(
            provider_id="groq",
            display_name="RecordingStub",
            default_model_id="llama-3.3-70b-versatile",
            supported_models=("llama-3.3-70b-versatile",),
        )

    def is_configured(self) -> tuple[bool, str]:
        return True, "configured"

    def runtime_status(self) -> dict:
        return {
            "provider_id": "groq",
            "display_name": "RecordingStub",
            "configured": True,
            "status": "ready",
            "status_reason": "ready",
            "default_model_id": "llama-3.3-70b-versatile",
            "supported_models": ["llama-3.3-70b-versatile"],
            "capabilities": {
                "text_generation": True,
                "streaming": False,
                "tool_calling": False,
                "structured_output": False,
                "usage_reporting": True,
                "max_context_window": 8192,
            },
        }

    def generate(self, req: NormalizedProviderRequest) -> NormalizedProviderResponse:
        if req.assembled_prompt and req.assembled_prompt.messages:
            self.last_system_prompt = req.assembled_prompt.messages[0].content
        return NormalizedProviderResponse(
            provider_id="groq",
            model_id="llama-3.3-70b-versatile",
            content="Reply received.",
            finish_reason="stop",
            usage=NormalizedProviderUsage(
                prompt_tokens=20,
                completion_tokens=5,
                total_tokens=25,
                tokens_reported_by_provider=True,
            ),
        )

    def stream(self, req: NormalizedProviderRequest):
        raise NotImplementedError


class _FailingMemoryHook(MemoryRetrieverHook):
    def retrieve_memories(self, ctx: ExtensionContext) -> list[dict]:
        _ = ctx
        raise RuntimeError("Simulated memory store outage")


class MemorySecurityAndApiTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmpdir = tempfile.TemporaryDirectory()
        self.db_path = Path(self.tmpdir.name) / "mem_api.sqlite3"
        self.bundle = build_sqlite_storage_bundle(self.db_path)
        self.provider = _RecordingProviderAdapter()
        self.dispatcher = build_dispatcher(
            settings=test_settings(storage_backend="sqlite", sqlite_db_path=str(self.db_path)),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[self.provider],
            storage=self.bundle,
        )
        self.u1_tok = SHARED_RSA_SIGNER.sign_jwt(uid="user-mem-1")
        self.u2_tok = SHARED_RSA_SIGNER.sign_jwt(uid="user-mem-2")
        self.h1 = {"Authorization": f"Bearer {self.u1_tok}", "X-Firebase-AppCheck": "valid-ac"}
        self.h2 = {"Authorization": f"Bearer {self.u2_tok}", "X-Firebase-AppCheck": "valid-ac"}

    def tearDown(self) -> None:
        self.dispatcher.shutdown()
        self.tmpdir.cleanup()

    def _call(self, method: str, path: str, headers: dict[str, str], payload: dict | None = None) -> tuple[int, dict]:
        body = json.dumps(payload).encode("utf-8") if payload is not None else b""
        resp = self.dispatcher.handle(HttpRequest(method=method, path=path, headers=headers, body=body))
        return resp.status_code, json.loads(resp.body.decode("utf-8"))

    def test_auth_appcheck_and_cross_account_memory_isolation(self) -> None:
        s0, _ = self._call("GET", "/v1/memory/status", {})
        self.assertEqual(s0, 401)
        s1, _ = self._call("GET", "/v1/memory/status", {"Authorization": f"Bearer {self.u1_tok}"})
        self.assertEqual(s1, 401)

        s_create, created = self._call(
            "POST",
            "/v1/memory/items",
            self.h1,
            {"content": "User builds Kotlin Multiplatform libraries", "memory_type": "PROJECT"},
        )
        self.assertEqual(s_create, 200)
        mem_id = created["created_records"][0]["memory_id"]

        # User 2 cannot read, modify, or delete User 1's memory
        s_get2, _ = self._call("GET", f"/v1/memory/items/{mem_id}", self.h2)
        self.assertEqual(s_get2, 404)
        s_del2, _ = self._call("DELETE", f"/v1/memory/items/{mem_id}", self.h2)
        self.assertEqual(s_del2, 404)
        s_ret2, ret2 = self._call("POST", "/v1/memory/retrieve", self.h2, {"query": "Kotlin Multiplatform"})
        self.assertEqual(s_ret2, 200)
        self.assertEqual(ret2["hit_count"], 0)

    def test_orchestrator_injects_memory_and_account_delete_wipes_all(self) -> None:
        self._call(
            "POST",
            "/v1/memory/items",
            self.h1,
            {"content": "Always provide concise Kotlin Compose snippets", "memory_type": "PROCEDURAL"},
        )
        self._call(
            "POST",
            "/v1/memory/extract",
            self.h1,
            {"user_message": "Sure", "inferred_hint": {"category": "Style", "content": "Likes short recaps"}},
        )

        # Chat generation receives <memory_context>
        s_gen, _ = self._call(
            "POST",
            "/v1/conversations/generate",
            self.h1,
            {
                "conversation_id": "conv_mem_1",
                "request_id": "req_mem_1",
                "message": "Show me a Kotlin Compose snippet",
                "preferred_provider": "groq",
            },
        )
        self.assertEqual(s_gen, 200)
        self.assertIn("<memory_context>", self.provider.last_system_prompt)
        self.assertIn("Kotlin Compose", self.provider.last_system_prompt)

        # Account deletion wipes memories, candidates, and conflicts
        s_wipe, wipe = self._call("DELETE", "/v1/account/security-data", self.h1)
        self.assertEqual(s_wipe, 200)
        self.assertGreaterEqual(wipe["deleted"]["memories_deleted"], 1)
        self.assertGreaterEqual(wipe["deleted"]["candidates_deleted"], 1)

        s_list, listed = self._call("GET", "/v1/memory/items?include_inactive=true", self.h1)
        self.assertEqual(s_list, 200)
        self.assertEqual(len(listed["memories"]), 0)

    def test_concurrent_memory_writes_and_memory_hook_failure_fallback(self) -> None:
        def _worker(i: int) -> int:
            status, _ = self._call(
                "POST",
                "/v1/memory/items",
                self.h1,
                {"content": f"Project workspace module number {i} uses Jetpack Compose"},
            )
            return status

        with ThreadPoolExecutor(max_workers=6) as pool:
            statuses = list(pool.map(_worker, range(6)))
        self.assertTrue(all(st == 200 for st in statuses))
        s_items, items = self._call("GET", "/v1/memory/items", self.h1)
        self.assertEqual(s_items, 200)
        self.assertEqual(len(items["memories"]), 6)

        # Failing memory hook MUST NOT break conversation generation
        failing_dispatcher = build_dispatcher(
            settings=test_settings(storage_backend="memory"),
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required", valid_tokens={"valid-ac"}),
            adapters=[self.provider],
            hooks=ReservedExtensionHooks(memory=_FailingMemoryHook()),
        )
        try:
            resp = failing_dispatcher.handle(
                HttpRequest(
                    method="POST",
                    path="/v1/conversations/generate",
                    headers=self.h1,
                    body=json.dumps(
                        {
                            "conversation_id": "conv_safe",
                            "request_id": "req_safe_1",
                            "message": "Say hello cleanly",
                            "preferred_provider": "groq",
                        }
                    ).encode("utf-8"),
                )
            )
            self.assertEqual(resp.status_code, 200)
        finally:
            failing_dispatcher.shutdown()


if __name__ == "__main__":
    unittest.main()
