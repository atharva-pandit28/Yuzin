# Yuzin Phase 28.7 — UI Reference (Actions Hub & Spoken Timer Settings)

**Design System:** Phase 28.2 Calm Companion Canvas (`YuzinTheme`)  
**Responsive Breakpoints:** `YuzinWindowSize.COMPACT` (`< 600dp`), `MEDIUM` (`600–839dp`), `EXPANDED` (`>= 840dp`)

---

## 1. Component Hierarchy & File Boundaries

```text
ActionsScreen (thin coordinator, collects non-ticking collections)
├── ActionsTopBar
├── ActionsBannersSection (permission, exact-alarm, pending confirmation, feedback)
├── ActionsCategorySection (scrollable FilterChips across 6 tabs + active counts)
└── Tab Content (adaptive 1-col Compact / 2-col Medium & Expanded):
    ├── ActionsTab.QUICK_TOOLS -> QuickToolsDashboardSection
    │   ├── TimersSectionCard
    │   │   ├── Spoken timer completion toggle (`timer_spoken_toggle`)
    │   │   ├── Custom timer CTA (`custom_timer_button`)
    │   │   ├── Quick presets (`quick_timer_5m`, `quick_timer_10m`, `quick_timer_15m`, `quick_timer_30m`)
    │   │   └── TimerCard (leaf StateFlow<TimerDisplayState> collector; 1-Hz isolated)
    │   ├── InstantAlarmsCard (`instant_alarms_card`)
    │   ├── SearchCalendarCard (`search_calendar_card`)
    │   ├── SystemShortcutsCard (`system_shortcuts_card`)
    │   └── InstantCreateCard (`instant_create_card`)
    ├── ActionsTab.REMINDERS -> RemindersListView -> ReminderCard (delivery badges + snooze/complete/edit/delete)
    ├── ActionsTab.PROACTIVE -> ActionsCompanionSection
    ├── ActionsTab.TASKS -> TasksListView -> TaskCard
    ├── ActionsTab.NOTES -> NotesListView (with `notes_search_input`) -> NoteCard
    └── ActionsTab.HISTORY -> ActionHistoryListView
```

---

## 2. Performance Isolation Pattern (1-Hz Timer Recomposition)

1. `ActionsScreen` passes `observeTimerDisplayState: (ActiveTimer) -> StateFlow<TimerDisplayState>` to `TimersSectionCard`.
2. `TimerCard` is the **sole leaf subscriber** via `displayStateFlow.collectAsStateWithLifecycle()`.
3. Verified by Compose test `26`: 5 consecutive 1-Hz countdown ticks update `timer_remaining_text_<id>` 5 times with **0 parent recompositions and 0 sibling recompositions**.

---

## 3. Verified `testTag` Inventory

### Navigation, Chrome & Banners
- Screen root: `actions_screen`
- Top bar: `actions_back_button`, `add_reminder_button`, `add_note_button`, `add_task_button`, `clear_history_button`
- Category tabs: `actions_tab_<tab>`, e.g. `actions_tab_quick_tools`, `actions_tab_reminders`, `actions_tab_proactive`, `actions_tab_tasks`, `actions_tab_notes`, `actions_tab_history`
- Banners: `actions_notification_permission_banner`, `actions_exact_alarm_banner`, `actions_pending_confirmation_card`

### Quick Tools & Leaf Timers
- List: `quick_tools_dashboard_list`
- Section & presets: `timers_section_card`, `custom_timer_button`, `timer_spoken_toggle`, `quick_timer_5m`, `quick_timer_10m`, `quick_timer_15m`, `quick_timer_30m`
- Leaf card & controls: `active_timer_<id>`, `timer_status_badge_<id>`, `timer_remaining_text_<id>`, `pause_timer_button_<id>`, `resume_timer_button_<id>`, `reset_timer_button_<id>`, `dismiss_timer_button_<id>`, `cancel_timer_button_<id>`
- Other quick cards: `instant_alarms_card`, `search_calendar_card`, `system_shortcuts_card`, `instant_create_card`, `quick_add_reminder`, `quick_add_note`, `quick_add_task`

### Reminders & Status Badges
- List / Empty: `actions_reminders_list`, `actions_reminders_empty`, `empty_add_reminder_button`
- Card & badges: `reminder_status_badge_<id>` (child `Text` semantics merged into `YuzinBadge` via `semantics(mergeDescendants = true) {}` so TalkBack and Compose semantics read `"Pending"`, `"Due"`, `"Notified"`, `"Spoken"`, etc. cleanly)

### Companion, Tasks, Notes & Dialogs
- Companion: `companion_lazy_list`, `switch_proactive_companion`, `switch_pause_proactive`, `clear_all_followups_btn`, `switch_checkins_enabled`, `freq_chip_<key>`, `switch_daily_briefing`, `switch_briefing_calendar`, `preview_briefing_btn`, `send_briefing_chat_btn`, `daily_briefing_preview_card`, `switch_quiet_hours`, `followup_card_<id>`, `followup_approve_<id>`, `followup_complete_<id>`, `followup_postpone_<id>`, `followup_to_reminder_<id>`, `followup_to_task_<id>`, `followup_dismiss_<id>`, `followup_delete_<id>`
- Workspace lists: `task_card_<id>`, `notes_search_input`, `note_card_<id>`
- Dialogs (`ActionsDialogs.kt`): `confirm_delete_button`, `custom_timer_minutes_input`, `custom_timer_seconds_input`, `custom_timer_label_input`, `start_custom_timer_button`, `save_reminder_button`, `reminder_title_input`, `reminder_custom_time_input`, `change_reminder_contact_button`, `remove_reminder_contact_button`, `link_reminder_contact_button`, `contact_picker_search_input`, `dialog_manual_phone_input`, `save_note_button`, `note_title_input`, `note_content_input`, `save_task_button`, `task_title_input`
- Notification Settings (`NotificationsSettingsScreen.kt`): `notif_settings_spoken_timers_switch`

---

## 4. Accessibility Compliance

- All TopAppBar icon buttons use explicit `.size(48.dp)`.
- Action buttons (`custom_timer_button`, `quick_timer_*`, `pause_timer_button_*`, `resume_timer_button_*`, `reset_timer_button_*`, `cancel_timer_button_*`, `dismiss_timer_button_*`, follow-up chips) enforce `.heightIn(min = 48.dp)`.
- `YuzinBadge` merges icon + label descendants (`semantics(mergeDescendants = true) {}`) for concise screen-reader announcements.
- Countdown text attaches descriptive `contentDescription` (`"<label>, <countdownText>"`).
