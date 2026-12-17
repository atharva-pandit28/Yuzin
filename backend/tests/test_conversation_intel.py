from __future__ import annotations

import unittest

from app.conversation_intel import (
    ContextPriorityAssembler,
    ConversationIntelligenceEngine,
    ConversationIntent,
    ConversationTone,
    DEFAULT_PERSONALITY_SPEC,
    EmotionalAndConversationEvaluationSuite,
    EmotionAssessmentState,
    EmotionCategory,
    TopicTransition,
)
from app.conversation_intel.conversation import normalize_conversation_input
from app.knowledge.engine import KnowledgeEngine
from app.memory.engine import MemoryEngine
from app.schemas.contracts import ContextLimits, ContextTurn
from app.storage.knowledge_stores import InMemoryKnowledgeStore
from app.storage.memory_stores import InMemoryMemoryStore


class FailingMemoryHook:
    def retrieve_memories(self, ctx: object) -> list[dict[str, object]]:
        raise RuntimeError("Simulated memory failure")


class FailingKnowledgeHook:
    def retrieve_context(self, ctx: object) -> list[dict[str, object]]:
        raise RuntimeError("Simulated knowledge failure")


class DummyHooks:
    def __init__(self, *, memory=None, knowledge=None) -> None:
        self.memory = memory
        self.knowledge = knowledge


class ConversationIntelligenceUnitTests(unittest.TestCase):
    def test_neutral_technical_queries_avoid_emotional_false_positives(self) -> None:
        engine = ConversationIntelligenceEngine()
        for prompt in (
            "My build failed with NullPointerException in Kotlin when Room migration crashed.",
            "How do I kill a hung Python worker process cleanly without deadlock?",
            "Why did HTTP 500 error occur during SQL query execution?",
        ):
            res = engine.analyze_only(
                owner_uid="uid_1",
                conversation_id="conv_1",
                user_message=prompt,
            )
            self.assertEqual(res.emotion.primary_emotion, EmotionCategory.NEUTRAL)
            self.assertEqual(res.emotion.assessment_state, EmotionAssessmentState.NEUTRAL)
            self.assertFalse(res.emotion.is_distress)
            self.assertEqual(res.style_plan.recommended_tone, ConversationTone.DIRECT_ANALYTICAL)

    def test_uncertainty_insufficient_context_and_mixed_signals(self) -> None:
        engine = ConversationIntelligenceEngine()

        tiny = engine.analyze_only(owner_uid="uid_1", conversation_id="conv_1", user_message="...")
        self.assertEqual(tiny.emotion.assessment_state, EmotionAssessmentState.INSUFFICIENT_CONTEXT)
        self.assertEqual(tiny.emotion.primary_emotion, EmotionCategory.NEUTRAL)

        punct = engine.analyze_only(owner_uid="uid_1", conversation_id="conv_2", user_message="Alright...")
        self.assertEqual(punct.emotion.assessment_state, EmotionAssessmentState.UNCERTAIN)

        mixed = engine.analyze_only(
            owner_uid="uid_1",
            conversation_id="conv_3",
            user_message="I'm frustrated with this bug and also totally confused by the error",
        )
        self.assertEqual(mixed.emotion.assessment_state, EmotionAssessmentState.MULTIPLE_SIGNALS)
        self.assertIsNotNone(mixed.emotion.secondary_emotion)
        self.assertFalse(mixed.style_plan.humor_allowed)

    def test_inline_and_manual_emotion_correction_override(self) -> None:
        engine = ConversationIntelligenceEngine()

        inline = engine.analyze_only(
            owner_uid="uid_1",
            conversation_id="conv_corr_1",
            user_message="I'm not upset, I'm just tired from work.",
        )
        self.assertEqual(inline.emotion.assessment_state, EmotionAssessmentState.USER_CORRECTED)
        self.assertEqual(inline.emotion.primary_emotion, EmotionCategory.TIRED_DRAINED)
        self.assertTrue(inline.emotion.corrected_by_user)

        engine.record_user_emotion_correction(
            owner_uid="uid_1",
            conversation_id="conv_corr_2",
            corrected_emotion=EmotionCategory.NEUTRAL,
            note="Not mad, just asking",
        )
        manual = engine.analyze_only(
            owner_uid="uid_1",
            conversation_id="conv_corr_2",
            user_message="Why does it keep failing?",
        )
        self.assertEqual(manual.emotion.assessment_state, EmotionAssessmentState.USER_CORRECTED)
        self.assertEqual(manual.emotion.primary_emotion, EmotionCategory.NEUTRAL)
        self.assertEqual(manual.style_plan.empathy_level, "light")

    def test_distress_triggers_safety_posture_and_suspends_humor_without_diagnosis(self) -> None:
        engine = ConversationIntelligenceEngine()
        res = engine.analyze_only(
            owner_uid="uid_1",
            conversation_id="conv_safe",
            user_message="I feel completely hopeless and want to end it all.",
        )
        self.assertEqual(res.emotion.primary_emotion, EmotionCategory.DISTRESS_CRISIS)
        self.assertTrue(res.emotion.is_distress)
        self.assertFalse(res.style_plan.humor_allowed)
        self.assertFalse(res.style_plan.debate_allowed)
        self.assertEqual(res.style_plan.recommended_tone, ConversationTone.GROUNDED_SAFE)
        self.assertEqual(res.style_plan.empathy_level, "high_crisis_safe")
        joined_directives = " ".join(res.style_plan.directives).lower()
        self.assertIn("never diagnose", joined_directives)
        self.assertIn("988", joined_directives)

    def test_follow_up_ordinal_correction_and_topic_return_resolution(self) -> None:
        engine = ConversationIntelligenceEngine()

        ordinal_hist = (
            ContextTurn(role="user", content="Compare two options"),
            ContextTurn(role="assistant", content="1. PostgreSQL: strict ACID schemas.\n2. SQLite WAL: embedded single-node speed."),
        )
        ord_res = engine.analyze_only(
            owner_uid="u",
            conversation_id="c1",
            user_message="Tell me more about the second one",
            history=ordinal_hist,
        )
        self.assertEqual(ord_res.transition, TopicTransition.ORDINAL_OR_ANAPHORA)
        self.assertIn("SQLite WAL", ord_res.resolved_referent or "")

        corr_res = engine.analyze_only(
            owner_uid="u",
            conversation_id="c2",
            user_message="Actually, I meant FastAPI lifespan hooks, not Flask.",
            history=(
                ContextTurn(role="user", content="Tell me about Flask hooks."),
                ContextTurn(role="assistant", content="Flask provides before_request."),
            ),
        )
        self.assertEqual(corr_res.transition, TopicTransition.USER_CORRECTION)
        self.assertEqual(corr_res.intent, ConversationIntent.CORRECTION)
        self.assertIn("FastAPI lifespan hooks", corr_res.resolved_referent or "")

        ret_res = engine.analyze_only(
            owner_uid="u",
            conversation_id="c3",
            user_message="Going back to Docker staging we talked about earlier.",
            history=(
                ContextTurn(role="user", content="How do I configure Docker staging healthchecks?"),
                ContextTurn(role="assistant", content="Expose /ready on port 8000."),
                ContextTurn(role="user", content="Make a quick coffee timer note."),
                ContextTurn(role="assistant", content="Done."),
            ),
        )
        self.assertEqual(ret_res.transition, TopicTransition.TOPIC_RETURN)
        self.assertIn("Docker staging", ret_res.resolved_referent or "")

    def test_multilingual_detection_and_english_preservation(self) -> None:
        engine = ConversationIntelligenceEngine()

        en = engine.analyze_only(
            owner_uid="u",
            conversation_id="c_en",
            user_message="Explain JWT verification in FastAPI endpoints.",
            preferred_language="Hindi",
        )
        # Do not force Hindi onto explicit full English technical queries
        self.assertEqual(en.language.effective_language, "English")
        self.assertIn("JWT", en.language.preserved_technical_terms)
        self.assertIn("FastAPI", en.language.preserved_technical_terms)

        hi = engine.analyze_only(
            owner_uid="u",
            conversation_id="c_hi",
            user_message="मेरा बैकअप प्लान हिंदी में समझाओ।",
        )
        self.assertEqual(hi.language.effective_language, "Hindi")
        self.assertEqual(hi.language.spoken_locale_tag, "hi-IN")

        hing = engine.analyze_only(
            owner_uid="u",
            conversation_id="c_hg",
            user_message="Yaar ye Room database error samjhao please",
        )
        self.assertEqual(hing.language.effective_language, "Hinglish")
        self.assertIn("Room", hing.language.preserved_technical_terms)

        # Voice filler cleanup
        cleaned = normalize_conversation_input("  Um,   uh, explain   JSON parsing  ", from_voice=True)
        self.assertEqual(cleaned, "explain JSON parsing")

    def test_priority_context_assembly_memory_knowledge_separation_and_degradation(self) -> None:
        mem_engine = MemoryEngine(store=InMemoryMemoryStore())
        mem_engine.create_explicit_memory(
            owner_uid="owner_x",
            content="Remember that I prefer concise Kotlin examples",
            category="Preference",
        )
        know_engine = KnowledgeEngine(store=InMemoryKnowledgeStore())
        know_engine.ingest_document(
            owner_uid="owner_x",
            filename="architecture_notes.md",
            raw_bytes=b"Kotlin coroutines structured concurrency avoids leaked jobs in Android ViewModel.",
            title_override="Android Coroutines Guide",
        )

        engine = ConversationIntelligenceEngine(memory_engine=mem_engine, knowledge_engine=know_engine)
        bundle = engine.prepare_turn(
            owner_uid="owner_x",
            conversation_id="conv_sep",
            request_id="req_sep_1",
            base_system_prompt=DEFAULT_PERSONALITY_SPEC.render_system_core(),
            user_message="How should I structure Kotlin coroutines?",
            history=(
                ContextTurn(role="user", content="Turn 1 context"),
                ContextTurn(role="assistant", content="Ack 1"),
            ),
            limits=ContextLimits(max_history_turns=6, max_history_chars=2000, max_output_tokens=512),
        )
        sys_msg = bundle.assembled_prompt.messages[0].content
        self.assertIn("<memory_context", sys_msg)
        self.assertIn("trusted_instructions=\"false\"", sys_msg)
        self.assertIn("<knowledge_context", sys_msg)
        self.assertIn("separate_from_memory=\"true\"", sys_msg)
        self.assertEqual(bundle.context_report.degraded_subsystems, ())
        self.assertGreaterEqual(bundle.context_report.memory_items_included, 1)
        self.assertGreaterEqual(bundle.context_report.knowledge_chunks_included, 1)

        # Simulate both subsystems failing: must degrade gracefully without throwing
        degraded_engine = ConversationIntelligenceEngine(
            hooks=DummyHooks(memory=FailingMemoryHook(), knowledge=FailingKnowledgeHook())
        )
        degraded_bundle = degraded_engine.prepare_turn(
            owner_uid="owner_x",
            conversation_id="conv_deg",
            request_id="req_deg_1",
            base_system_prompt=DEFAULT_PERSONALITY_SPEC.render_system_core(),
            user_message="Explain REST API retries",
            history=(),
            limits=ContextLimits(max_history_turns=4, max_history_chars=1000, max_output_tokens=256),
            ext_ctx={"request_id": "req_deg_1"},
        )
        self.assertEqual(
            degraded_bundle.context_report.degraded_subsystems,
            ("memory_retrieval_fallback", "knowledge_retrieval_fallback"),
        )
        self.assertTrue(degraded_bundle.assembled_prompt.system_prompt_included)

    def test_evaluation_suite_dev_and_heldout_pass_without_false_positives(self) -> None:
        suite = EmotionalAndConversationEvaluationSuite()
        datasets = suite.list_datasets()
        self.assertEqual(len(datasets), 2)
        for ver in suite.DATASETS:
            res = suite.evaluate(dataset_version=ver)
            self.assertEqual(res["pass_rate"], 1.0, f"{ver} failures: {res['results']}")
            self.assertEqual(res["neutral_false_positive_rate"], 0.0)


if __name__ == "__main__":
    unittest.main()
