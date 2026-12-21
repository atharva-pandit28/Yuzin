from __future__ import annotations

import unittest

from app.conversation_intel.conversation import (
    ConversationIntelligenceAnalyzer,
    prepare_spoken_reply,
    split_sentences_safe,
)
from app.conversation_intel.multilingual import MultilingualConversationManager
from app.schemas.contracts import ContextTurn


class TestVoiceConversationIntelligence(unittest.TestCase):
    def test_split_sentences_safe_preserves_abbreviations_and_decimals(self) -> None:
        text = "Dr. Rao recorded 3.14 seconds at 24°C. e.g. the signal stayed clean! Next step follows."
        parts = split_sentences_safe(text)
        self.assertEqual(len(parts), 3)
        self.assertTrue(parts[0].startswith("Dr. Rao"))
        self.assertTrue(parts[2].startswith("Next step"))

    def test_prepare_spoken_reply_strips_markdown_urls_citations_and_intros(self) -> None:
        raw = (
            "Sure, I'd be happy to help!\n"
            "### Summary\n"
            "Read [Docs](https://example.com) [1] **today**.\n"
            "- Cost is ₹250 at 15% off.\n"
            "```python\nprint('hi')\n```\n"
            "Visit https://example.org/more for details."
        )
        spoken = prepare_spoken_reply(raw, max_sentences=5)
        self.assertNotIn("happy to help", spoken.lower())
        self.assertNotIn("https://", spoken)
        self.assertNotIn("[1]", spoken)
        self.assertNotIn("**", spoken)
        self.assertIn("250 rupees", spoken)
        self.assertIn("15 percent", spoken)
        self.assertIn("Code snippet omitted", spoken)

    def test_hinglish_followup_and_product_name_preservation(self) -> None:
        mgr = MultilingualConversationManager()
        det = mgr.detect(
            user_message="Yuzin mujhe TensorFlow aur Firebase ka ek example do",
            history=(),
            preferred_language="English",
        )
        self.assertEqual(det.effective_language, "Hinglish")
        self.assertIn("Yuzin", det.preserved_technical_terms)
        self.assertIn("TensorFlow", det.preserved_technical_terms)
        self.assertIn("Firebase", det.preserved_technical_terms)

    def test_voice_to_text_followup_resolves_example_request(self) -> None:
        analyzer = ConversationIntelligenceAnalyzer()
        history = (
            ContextTurn(role="user", content="Tell me about machine learning."),
            ContextTurn(role="assistant", content="Machine learning lets software learn patterns from data."),
        )
        res = analyzer.analyze(
            user_message="um, give me an example.",
            history=history,
            from_voice=True,
            spoken_output=True,
        )
        self.assertEqual(res.normalized_input, "give me an example.")
        self.assertEqual(res.resolved_referent, "Tell me about machine learning.")
        self.assertTrue(res.style_plan.spoken_optimized)


if __name__ == "__main__":
    unittest.main()
