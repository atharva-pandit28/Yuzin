"""Unit tests for Phase 46 Personalization & Proactive Assistance (pure stdlib)."""

from __future__ import annotations

import unittest

from app.personalization import (
    GoalHabitKind,
    GovernedProactiveSuggestion,
    GovernedSuggestionCategory,
    MemoryEntryAdapter,
    PersonalizationEngine,
    PersonalizationFeedbackKind,
    PreferenceCategory,
    PreferenceProvenance,
    ProactiveGovernancePrefs,
    SuggestionActionRisk,
    build_communication_plan,
    build_phase46_capability_registry,
    evaluate_preference_update,
    expire_outdated,
    extract_temporary_override,
    generate_governed_suggestions,
    rank_memories,
)
from app.reasoning_coding.engine import build_extended_capability_registry


class TestPhase46Personalization(unittest.TestCase):
    def test_registry_preserves_phase45_21_and_adds_6(self) -> None:
        p45 = build_extended_capability_registry()
        p46 = build_phase46_capability_registry()
        self.assertEqual(len(p45), 21)
        self.assertEqual(len(p46), 27)

    def test_preference_provenance_conflict_expiry_and_sensitive_blocking(self) -> None:
        now = 1_760_000_000.0
        tmp = evaluate_preference_update("u1", PreferenceCategory.RESPONSE_LENGTH, "len", "short", PreferenceProvenance.TEMPORARY_INSTRUCTION, [], now)
        self.assertFalse(tmp.saved)

        rep = evaluate_preference_update("u1", PreferenceCategory.RESPONSE_LENGTH, "len", "concise", PreferenceProvenance.REPEATED_BEHAVIOR, [], now)
        self.assertTrue(rep.saved)
        self.assertFalse(rep.record.confirmed_by_user)  # type: ignore[union-attr]
        self.assertTrue(rep.requires_user_confirmation)

        exp = evaluate_preference_update("u1", PreferenceCategory.LANGUAGE, "lang", "Hinglish", PreferenceProvenance.EXPLICITLY_STATED, [], now)
        self.assertTrue(exp.saved)
        self.assertTrue(exp.record.confirmed_by_user)  # type: ignore[union-attr]

        weak = evaluate_preference_update("u1", PreferenceCategory.LANGUAGE, "lang", "French", PreferenceProvenance.UNCERTAIN_INFERENCE, [exp.record], now)  # type: ignore[list-item]
        self.assertFalse(weak.saved)
        self.assertTrue(weak.requires_user_confirmation)

        sens = evaluate_preference_update("u1", PreferenceCategory.COMMUNICATION, "health", "my diagnosis is diabetes", PreferenceProvenance.EXPLICITLY_STATED, [], now)
        self.assertFalse(sens.saved)

        cred = evaluate_preference_update("u1", PreferenceCategory.COMMUNICATION, "key", "sk-1234567890abcdef1234", PreferenceProvenance.EXPLICITLY_STATED, [], now)
        self.assertFalse(cred.saved)

        old = expire_outdated([rep.record], now + 40 * 86400)  # type: ignore[list-item]
        self.assertEqual(old[0].provenance, PreferenceProvenance.OUTDATED)

    def test_current_turn_override_and_voice_continuity(self) -> None:
        now = 1_760_000_000.0
        pref = evaluate_preference_update("u1", PreferenceCategory.RESPONSE_LENGTH, "l", "detailed", PreferenceProvenance.EXPLICITLY_STATED, [], now).record
        plan = build_communication_plan("u1", [pref], extract_temporary_override("Keep it short in Hindi"), is_voice_output=True)  # type: ignore[list-item]
        self.assertTrue(plan.overridden_by_current_message)
        self.assertEqual(plan.effective_length, "concise")
        self.assertEqual(plan.language_hint, "Hindi")
        self.assertEqual(plan.formatting_style, "spoken_plain")

    def test_proactive_governance_quiet_hours_cap_dismiss_snooze_and_dedup(self) -> None:
        now = 1_760_000_000.0
        cands = [
            GovernedProactiveSuggestion("s1", "u1", GovernedSuggestionCategory.DEADLINE, "T1", "S1", "Task 1", "Due soon", 0.9, "Fresh", expires_at_s=now + 3600),
            GovernedProactiveSuggestion("s1", "u1", GovernedSuggestionCategory.DEADLINE, "T1 dup", "S1", "Task 1", "Due soon", 0.8, "Fresh", expires_at_s=now + 3600),
            GovernedProactiveSuggestion("s2", "u1", GovernedSuggestionCategory.GOAL_FOLLOW_UP, "T2", "S2", "Goal 1", "Next step", 0.7, "Fresh", action_risk=SuggestionActionRisk.HIGH_CONSEQUENTIAL, expires_at_s=now + 3600),
            GovernedProactiveSuggestion("s3", "other", GovernedSuggestionCategory.DEADLINE, "Foreign", "X", "X", "X", 1.0, "Fresh", expires_at_s=now + 3600),
        ]
        prefs = ProactiveGovernancePrefs(enabled=True, max_suggestions_per_day=1, quiet_hours_enabled=True, quiet_start_hour=22, quiet_end_hour=7)

        # Quiet hours suppresses all
        q_out, q_sup = generate_governed_suggestions("u1", cands, prefs, set(), {}, now, hour_of_day=23)
        self.assertTrue(all(s.suppressed_reason for s in q_out))
        self.assertEqual(len(q_out), 2)
        self.assertEqual(q_sup, 2)

        # Active hour respects cap=1, dismiss=s1, snooze=s2
        a_out, _ = generate_governed_suggestions("u1", cands, prefs, {"s1"}, {}, now, hour_of_day=14)
        self.assertTrue(next(s for s in a_out if s.id == "s1").dismissed)
        self.assertIsNone(next(s for s in a_out if s.id == "s2").suppressed_reason)
        self.assertTrue(next(s for s in a_out if s.id == "s2").requires_confirmation)

        snz_out, _ = generate_governed_suggestions("u1", cands, prefs, set(), {"s1": now + 600}, now, hour_of_day=14)
        self.assertEqual(next(s for s in snz_out if s.id == "s1").suppressed_reason, "Snoozed by user")

    def test_recall_dedup_conflict_outdated_and_owner_isolation(self) -> None:
        now = 1_760_000_000.0
        res = rank_memories(
            "u1",
            "compose android",
            [
                MemoryEntryAdapter("1", "u1", "Style", "Short answers", "INTERACTION", True, now),
                MemoryEntryAdapter("2", "u1", "Style", "Detailed essays", "INTERACTION", True, now - 10),
                MemoryEntryAdapter("3", "u1", "Project", "Android Compose app", "PROJECT", True, now - 200 * 86400),
                MemoryEntryAdapter("4", "u1", "Project", "Android Compose app", "PROJECT", True, now - 201 * 86400),
                MemoryEntryAdapter("5", "other", "Project", "Other owner Android Compose", "PROJECT", True, now),
            ],
            now_s=now,
        )
        self.assertEqual(res.suppressed_duplicate_count, 1)
        self.assertTrue(res.conflicts_detected)
        self.assertTrue(res.outdated_ids)
        self.assertFalse(res.semantic_embeddings_configured)
        self.assertTrue(all(m.owner_id == "u1" for m in res.ranked_memories))

    def test_engine_owner_validation_feedback_isolation_and_evals(self) -> None:
        engine = PersonalizationEngine()
        with self.assertRaises(ValueError):
            engine.set_preference(" ", PreferenceCategory.LANGUAGE, "lang", "English")
        with self.assertRaises(ValueError):
            engine.get_diagnostics("")

        engine.add_goal("u1", GoalHabitKind.LEARNING_OBJECTIVE, "Learn Kotlin coroutines")
        ok_held, _, err = engine.submit_feedback("u1", PersonalizationFeedbackKind.TOO_BRIEF, split="held_out")
        self.assertFalse(ok_held)
        self.assertIsNotNone(err)

        ok_prod, ev, _ = engine.submit_feedback("u1", PersonalizationFeedbackKind.TOO_DETAILED, split="production")
        self.assertTrue(ok_prod)
        self.assertIsNotNone(ev)

        diag = engine.get_diagnostics("u1")
        self.assertFalse(diag.duplicate_memory_store_created)
        self.assertFalse(diag.model_weights_modified)
        self.assertFalse(diag.private_conversation_training_enabled)
        self.assertEqual(diag.extended_capabilities_count, 27)
        self.assertEqual(diag.tracked_goals_count, 1)

        dev, held = engine.run_evaluations()
        self.assertEqual(dev.passed_cases, dev.total_cases)
        self.assertEqual(held.passed_cases, held.total_cases)


if __name__ == "__main__":
    unittest.main()
