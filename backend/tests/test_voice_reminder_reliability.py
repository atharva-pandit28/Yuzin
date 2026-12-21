from __future__ import annotations

import unittest

from app.agent.engine import AgentOrchestrationEngine
from app.agent.models import ActionRiskLevel, AgentIntentType, ExecutionState
from app.agent.registry import AgentToolRegistry
from app.core.errors import BadRequestError


class VoiceReminderReliabilityBackendTests(unittest.TestCase):
    def _build_engine(self) -> AgentOrchestrationEngine:
        return AgentOrchestrationEngine()

    def test_registry_exposes_reminder_manage_and_recurrence_schema(self) -> None:
        registry = AgentToolRegistry()
        create_tool = registry.get("reminder.create")
        self.assertIsNotNone(create_tool)
        create_fields = {f.name: f for f in create_tool.input_schema}
        self.assertIn("recurrence_rule", create_fields)

        manage_tool = registry.get("reminder.manage")
        self.assertIsNotNone(manage_tool)
        manage_fields = {f.name: f for f in manage_tool.input_schema}
        self.assertIn("operation", manage_fields)
        self.assertIn("REPEAT_OR_SNOOZE", manage_fields["operation"].allowed_values)
        self.assertIn("SNOOZE", manage_fields["operation"].allowed_values)
        self.assertIn("COMPLETE", manage_fields["operation"].allowed_values)
        self.assertIn("CANCEL", manage_fields["operation"].allowed_values)
        self.assertIn("snooze_minutes", manage_fields)

        # Unknown operation rejected cleanly
        with self.assertRaises(Exception):
            registry.validate_arguments("reminder.manage", {"operation": "FLY_TO_MOON"})

    def test_conversational_reminder_classification_and_missing_time_clarification(self) -> None:
        engine = self._build_engine()
        try:
            res_study = engine.classify(user_message="Remind me to study at 7 PM.")
            self.assertEqual(res_study.intent, AgentIntentType.ACTION_REQUEST)
            self.assertEqual(res_study.required_capabilities, ("reminder",))

            res_morning = engine.classify(user_message="Remind me every morning to exercise.")
            self.assertEqual(res_morning.intent, AgentIntentType.ACTION_REQUEST)
            self.assertEqual(res_morning.required_capabilities, ("reminder",))

            # Date-only request must trigger clarification rather than guessing an arbitrary hour
            res_meeting = engine.classify(user_message="Remind me about my meeting tomorrow.")
            self.assertEqual(res_meeting.intent, AgentIntentType.CLARIFICATION_REQUIRED)
            self.assertTrue(res_meeting.requires_clarification)
            self.assertIn("What time", res_meeting.clarification_prompt)

            res_timer = engine.classify(user_message="Set a timer for 20 minutes.")
            self.assertEqual(res_timer.intent, AgentIntentType.ACTION_REQUEST)
            self.assertEqual(res_timer.required_capabilities, ("timer",))

            res_again = engine.classify(user_message="Remind me again in 10 minutes.")
            self.assertEqual(res_again.intent, AgentIntentType.ACTION_REQUEST)
            self.assertEqual(res_again.required_capabilities, ("reminder",))
        finally:
            engine.shutdown()

    def test_planner_maps_recurrence_repeat_snooze_list_cancel_and_risk_tiers(self) -> None:
        engine = self._build_engine()
        try:
            # Recurring reminder creation
            res_morning = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Remind me every morning to exercise.",
            )
            steps_m = res_morning["plan"]["steps"]
            self.assertEqual(len(steps_m), 1)
            step_m = steps_m[0]
            self.assertEqual(step_m["tool_id"], "reminder.create")
            self.assertEqual(step_m["arguments"].get("recurrence_rule"), "DAILY")
            self.assertIn("exercise", step_m["arguments"].get("title", "").lower())
            self.assertEqual(step_m["risk_level"], ActionRiskLevel.MEDIUM.value)

            # Custom 3-day recurrence
            res_custom = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Remind me every 3 days at 8 PM to take vitamins.",
            )
            custom_step = res_custom["plan"]["steps"][0]
            self.assertEqual(custom_step["tool_id"], "reminder.create")
            self.assertEqual(custom_step["arguments"].get("recurrence_rule"), "CUSTOM:DAYS:3")

            # Remind me again in 10 minutes -> REPEAT_OR_SNOOZE (not CREATE)
            res_again = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Remind me again in 10 minutes.",
            )
            again_step = res_again["plan"]["steps"][0]
            self.assertEqual(again_step["tool_id"], "reminder.manage")
            self.assertEqual(again_step["arguments"].get("operation"), "REPEAT_OR_SNOOZE")
            self.assertEqual(again_step["arguments"].get("snooze_minutes"), 10)
            self.assertEqual(again_step["risk_level"], ActionRiskLevel.MEDIUM.value)

            # Listing reminders -> LOW risk (read-only)
            res_list = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Show my missed reminders",
            )
            list_step = res_list["plan"]["steps"][0]
            self.assertEqual(list_step["tool_id"], "reminder.manage")
            self.assertEqual(list_step["arguments"].get("operation"), "LIST")
            self.assertEqual(list_step["arguments"].get("scope"), "MISSED")
            self.assertEqual(list_step["risk_level"], ActionRiskLevel.LOW.value)
            self.assertFalse(list_step["requires_confirmation"])

            # Cancel reminders -> HIGH risk + confirmation required
            res_cancel = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Cancel all my reminders",
            )
            cancel_step = res_cancel["plan"]["steps"][0]
            self.assertEqual(cancel_step["tool_id"], "reminder.manage")
            self.assertEqual(cancel_step["arguments"].get("operation"), "CANCEL")
            self.assertEqual(cancel_step["arguments"].get("scope"), "ALL")
            self.assertEqual(cancel_step["risk_level"], ActionRiskLevel.HIGH.value)
            self.assertTrue(cancel_step["requires_confirmation"])
        finally:
            engine.shutdown()

    def test_ambiguous_reminder_plan_omitted_with_clarification_instead_of_guessing(self) -> None:
        engine = self._build_engine()
        try:
            res = engine.plan_only(
                owner_uid="u_alpha",
                conversation_id="c1",
                user_message="Remind me about my meeting tomorrow.",
            )
            self.assertEqual(res["classification"]["intent"], AgentIntentType.CLARIFICATION_REQUIRED.value)
            self.assertIsNone(res["plan"])
            self.assertIn("What time", res["note"])
        finally:
            engine.shutdown()


if __name__ == "__main__":
    unittest.main()
