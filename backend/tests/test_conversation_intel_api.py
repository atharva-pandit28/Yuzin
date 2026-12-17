from __future__ import annotations

import json
import unittest

from app.api.dispatcher import HttpRequest
from app.conversation_intel.models import EmotionCategory
from app.main import build_dispatcher
from tests.fakes import (
    FakeAppCheckVerifier,
    SHARED_RSA_SIGNER,
    StubProviderAdapter,
    make_test_verifier,
    test_settings,
)


class ConversationIntelApiTests(unittest.TestCase):
    def _dispatcher(self, adapter: StubProviderAdapter | None = None):
        cfg = test_settings()
        return build_dispatcher(
            settings=cfg,
            token_verifier=make_test_verifier(),
            app_check_verifier=FakeAppCheckVerifier(mode="required"),
            adapters=[adapter] if adapter is not None else None,
        )

    def _headers(self, uid: str = "valid-owner-uid") -> dict[str, str]:
        token = SHARED_RSA_SIGNER.sign_jwt(uid=uid)
        return {
            "Authorization": f"Bearer {token}",
            "X-Firebase-AppCheck": "valid-appcheck-token",
            "Content-Type": "application/json",
        }

    def test_auth_and_app_check_required_on_conversation_intel_routes(self) -> None:
        dispatcher = self._dispatcher()
        unauth = dispatcher.handle(HttpRequest(method="GET", path="/v1/conversation-intel/status"))
        self.assertEqual(unauth.status_code, 401)

        token = SHARED_RSA_SIGNER.sign_jwt(uid="valid-owner-uid")
        no_appcheck = dispatcher.handle(
            HttpRequest(
                method="GET",
                path="/v1/conversation-intel/status",
                headers={"Authorization": f"Bearer {token}"},
            )
        )
        self.assertEqual(no_appcheck.status_code, 401)

    def test_analyze_correct_emotion_diagnostics_and_eval_endpoints(self) -> None:
        adapter = StubProviderAdapter(provider_id="groq", model_id="llama-3.3-70b-versatile")
        dispatcher = self._dispatcher(adapter)
        headers = self._headers("valid-uid-alpha")

        # 1. Personality spec
        spec_resp = dispatcher.handle(
            HttpRequest(method="GET", path="/v1/conversation-intel/personality-spec", headers=headers)
        )
        self.assertEqual(spec_resp.status_code, 200)
        spec_json = json.loads(spec_resp.body)
        self.assertEqual(spec_json["personality_spec"]["version"], "34.1.0")

        # 2. Analyze endpoint
        analyze_resp = dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversation-intel/analyze",
                headers=headers,
                body=json.dumps(
                    {
                        "conversation_id": "conv_alpha_1",
                        "message": "I bombed my interview and feel discouraged",
                    }
                ).encode(),
            )
        )
        self.assertEqual(analyze_resp.status_code, 200)
        analyzed = json.loads(analyze_resp.body)
        self.assertEqual(analyzed["analysis"]["emotion"]["primary_emotion"], "sad_disappointed")
        self.assertFalse(analyzed["analysis"]["style_plan"]["humor_allowed"])

        # 3. Correct emotion + orchestrator turn consumes correction safely
        corr_resp = dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversation-intel/correct-emotion",
                headers=headers,
                body=json.dumps(
                    {
                        "conversation_id": "conv_alpha_1",
                        "corrected_emotion": EmotionCategory.NEUTRAL.value,
                        "note": "User said they are fine",
                    }
                ).encode(),
            )
        )
        self.assertEqual(corr_resp.status_code, 200)

        gen_resp = dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversations/generate",
                headers=headers,
                body=json.dumps(
                    {
                        "contract_version": "v1",
                        "conversation_id": "conv_alpha_1",
                        "request_id": "req_conv_intel_1",
                        "message": "How should I structure my retry?",
                        "preferred_provider": "groq",
                    }
                ).encode(),
            )
        )
        self.assertEqual(gen_resp.status_code, 200)
        self.assertEqual(len(adapter.calls), 1)
        sent_system = adapter.calls[0].assembled_prompt.messages[0].content
        self.assertIn("IDENTITY (34.1.0)", sent_system)
        self.assertIn("clarified how they feel", sent_system)

        # 4. Diagnostics must never leak private user text
        diag_resp = dispatcher.handle(
            HttpRequest(method="GET", path="/v1/conversation-intel/diagnostics", headers=headers)
        )
        self.assertEqual(diag_resp.status_code, 200)
        diag_text = diag_resp.body.decode("utf-8")
        self.assertNotIn("How should I structure my retry?", diag_text)
        diag_json = json.loads(diag_text)
        self.assertEqual(diag_json["status"], "active")
        self.assertEqual(diag_json["last_turn"]["analysis"]["emotion"]["assessment_state"], "user_corrected")

        # 5. Eval datasets + runner
        eval_resp = dispatcher.handle(
            HttpRequest(
                method="POST",
                path="/v1/conversation-intel/evaluate",
                headers=headers,
                body=json.dumps({"dataset_version": "phase34-heldout-v1"}).encode(),
            )
        )
        self.assertEqual(eval_resp.status_code, 200)
        eval_json = json.loads(eval_resp.body)
        self.assertEqual(eval_json["pass_rate"], 1.0)
        self.assertEqual(eval_json["neutral_false_positive_rate"], 0.0)

        # 6. Account wipe clears conversation_intel state
        del_resp = dispatcher.handle(
            HttpRequest(method="DELETE", path="/v1/account/security-data", headers=headers)
        )
        self.assertEqual(del_resp.status_code, 200)
        del_json = json.loads(del_resp.body)
        self.assertGreaterEqual(del_json["deleted"]["conversation_intel_states_deleted"], 1)


if __name__ == "__main__":
    unittest.main()
