# Yuzin Phase 42: Personal Assistant UI/UX

## Screens & Navigation
- **New Screen:** `app/src/main/java/com/example/ui/screens/assistant/PersonalAssistantScreen.kt`.
  - Uses centralized `YuzinTheme`, `YuzinSurfaceCard`, `YuzinBadge(label = ...)`, `YuzinPrimaryButton`, and `YuzinSectionHeader`.
  - Adaptive width (`widthIn(max = 760.dp)`) with responsive horizontal padding (`16.dp` compact / `24.dp` medium-expanded) and `WindowInsets.navigationBars` FAB padding.
  - Accessibility: `minimumInteractiveComponentSize()` (`>= 48.dp`), explicit `contentDescription` on icon buttons, and `snake_case` `testTag`s on primary interactive controls.
  - Includes Today's Plan card (honestly labeled `Priority Order` vs `Window Planned`), conflict warning indicator, Pending Confirmation banner, Assistant Suggestions preview card, filter chips (`Today`, `Overdue`, `Priority`, `Upcoming`, `Done`, `Goals`), task cards with toggle/start/edit/delete, goal progress cards, Create/Edit dialogs, friendly empty states, and opt-in Proactive Assistance toggle card.
- **Navigation Integration:** Added `YuzinDestination.ASSISTANT("assistant")` in `YuzinNavigationShell.kt` and `"Assistant"` quick chip in `YuzinNavigationDrawer.kt`. Chat remains the central primary destination.
- **Diagnostics Card:** Added `PersonalAssistantDiagnosticsCard` to `DiagnosticsScreen.kt` displaying Room v16 status, active/overdue counts, goals, conflicts, duplicates prevented, proactive mode, background AI disabled status, and external calendar connection status.
