# YUZIN PHASE 28.6 — UI REFERENCE

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Phase:** 28.6 — Settings Hub, Personality, Memories, Privacy & Data, Account/Sync & Onboarding Polish  
**Design System Baseline:** Phase 28.2 Calm Companion Canvas (`YuzinTheme.colors`, `MaterialTheme.colorScheme`, `YuzinComponentShapes`, `YuzinTheme.spacing`, `YuzinTheme.motion`)

---

## 1. Navigation Routes (`YuzinDestination`)

| Route Key | Destination Composable | Primary Entry Points |
|---|---|---|
| `"settings"` | `SettingsScreen` | Chat TopBar `settings_button`, Drawer `drawer_settings_btn`, Medium Rail `rail_settings_btn`, Chat Quick Tools `quick_tool_settings` |
| `"settings_account"` | `SettingsAccountScreen` | Settings Hub (`settings_item_account`), Privacy (`privacy_open_account_btn`) |
| `"appearance"` | `AppearanceSettingsScreen` | Settings Hub (`settings_item_appearance`) |
| `"voice"` | `VoiceLanguageScreen` | Settings Hub (`settings_item_voice`), Personality (`personality_open_voice_btn`), Drawer/Rail Voice tab |
| `"personality"` | `PersonalityScreen` | Settings Hub (`settings_item_personality`), Drawer Personality item |
| `"memories"` | `MemoriesScreen` | Settings Hub (`settings_item_memories`), Privacy (`privacy_open_memories_btn`), Drawer/Rail Memories tab |
| `"privacy"` | `PrivacyScreen` | Settings Hub (`settings_item_privacy`), About (`about_open_privacy_btn`) |
| `"notifications"` | `NotificationsSettingsScreen` | Settings Hub (`settings_item_notifications`) |
| `"advanced_studio"` | `AdvancedStudioScreen` | Settings Hub (`settings_item_advanced_studio`), About (`about_open_studio_btn`) |
| `"about"` | `AboutYuzinScreen` | Settings Hub (`settings_item_about`) |
| `"diagnostics"` | `DiagnosticsScreen` | Advanced Studio (`settings_ai_diagnostics_entry`), Chat AI status pill (`chat_ai_status_pill`) |
| `"training_lab"` | `TrainingLabScreen` | Advanced Studio (`settings_training_lab_entry`) |
| `"sign_in"` | `SignInScreen` | Account section (`open_dedicated_signin_btn`), Drawer account card (`drawer_account_card`) |

---

## 2. Screen Catalog & Primary TestTags

### 2.1 `SettingsScreen` (`ui/screens/settings/SettingsScreen.kt`)
- Header & Search: `settings_screen_title`, `settings_back_btn`, `settings_search_input`, `settings_search_clear_btn`, `settings_hub_list`, `settings_search_empty_card`, `settings_empty_clear_btn`.
- 9 Category Rows (`>= 64.dp` height, adaptive `maxContentWidth` 640–760.dp):
  - `settings_item_account`, `settings_item_appearance`, `settings_item_voice`, `settings_item_personality`, `settings_item_memories`, `settings_item_privacy`, `settings_item_notifications`, `settings_item_advanced_studio`, `settings_item_about`.

### 2.2 `AppearanceSettingsScreen` (`ui/screens/settings/AppearanceSettingsScreen.kt`)
- `appearance_screen_title`, `appearance_back_btn`, `appearance_preview_card`
- Theme selectors (`>= 64.dp` height): `theme_btn_SYSTEM`, `theme_btn_DARK`, `theme_btn_LIGHT`

### 2.3 `NotificationsSettingsScreen` (`ui/screens/settings/NotificationsSettingsScreen.kt`)
- `notifications_screen_title`, `notifications_back_btn`, `notifications_paused_banner`
- Master & Alert switches: `notif_settings_pause_all_switch`, `notif_settings_proactive_switch`, `notif_settings_reminders_switch`, `notif_settings_spoken_reminders_switch`, `notif_settings_followups_switch`, `notif_settings_briefings_switch`, `notif_settings_checkins_switch`, `notif_settings_daily_summary_switch`, `notif_settings_quiet_hours_switch`
- Actions link: `notif_open_actions_btn`

### 2.4 `AdvancedStudioScreen` (`ui/screens/settings/AdvancedStudioScreen.kt`)
- `advanced_studio_screen_title`, `advanced_studio_back_btn`
- Entries: `settings_ai_diagnostics_entry`, `settings_training_lab_entry`
- Extracted AI Budget & Telemetry card: `ai_budget_card`, `ai_budget_btn_ECONOMY`, `ai_budget_btn_BALANCED`, `ai_budget_btn_HIGH`, `toggle_deep_blaze_model`, `reset_ai_usage_btn`

### 2.5 `AboutYuzinScreen` (`ui/screens/settings/AboutYuzinScreen.kt`)
- `about_screen_title`, `about_back_btn`, `about_identity_card`, `about_version_text`, `about_open_privacy_btn`, `about_open_studio_btn`

### 2.6 `SettingsAccountScreen` & `SignInScreen`
- `settings_account_screen_title`, `settings_account_back_btn`, `account_google_signin_btn`, `open_dedicated_signin_btn`
- `signin_screen`, `signin_back_button`, `signin_status_banner`, `signin_error_text`, `signin_google_button`, `signin_continue_guest_button`, `signin_account_name`, `signin_account_email`, `signin_sync_now_button`, `signin_switch_account_button`, `signin_signout_button`, `signin_return_chat_button`

### 2.7 `PrivacyScreen` (`ui/screens/PrivacyScreen.kt`)
- `privacy_screen_title`, `privacy_back_btn`, `privacy_storage_banner`, `privacy_scope_card`, `privacy_open_memories_btn`, `privacy_open_account_btn`, `privacy_open_app_settings_btn`, `export_data_btn`, `clear_followups_btn`, `purge_data_btn`, `confirm_purge_data_btn`

### 2.8 `PersonalityScreen` (`ui/screens/PersonalityScreen.kt`)
- `personality_screen_title`, `personality_back_btn`, `personality_active_summary_card`, `personality_voice_reply_switch`, `personality_open_voice_btn`, `personality_future_turns_note`
- Preserved controls: `gear_card_ADAPTIVE` / `FRIEND` / `ASSISTANT` / `DEBATE`, `preset_*`, `slider_sarcasm`, `slider_dark_humor`, `tone_chip_*`, `pacing_chip_*`, `code_switch_chip_*`, `research_mode_*`

### 2.9 `MemoriesScreen` (`ui/screens/MemoriesScreen.kt`)
- `memories_back_btn`, `add_memory_button`, `clear_memories_button`, `memories_owner_banner`, `memories_scope_explainer`, `memories_enabled_switch`, `memory_search_input`, `memories_list`
- Card & Dialog actions: `memory_card_<id>`, `confirm_memory_btn_<id>`, `edit_memory_btn_<id>`, `delete_memory_btn_<id>`, `confirm_delete_memory_dialog`, `confirm_delete_memory_btn`, `confirm_clear_all_memories_dialog`, `confirm_clear_all_memories_btn`, `memory_content_input`, `save_memory_dialog_btn`

### 2.10 `OnboardingScreen` (`ui/screens/OnboardingScreen.kt`)
- Step 1 Welcome: `YuzinBrandLogo`, `onboarding_theme_card`, `onboarding_theme_SYSTEM`, `onboarding_theme_DARK`, `onboarding_theme_LIGHT`, `onboarding_user_name_input`, `onboarding_google_signin_btn`
- Navigation & Voice Preview: `skip_onboarding_button`, `onboarding_back_button`, `onboarding_continue_button`, `onboarding_ai_nickname_input`, `preview_voice_btn`

---

## 3. Accessibility & Responsive Behavior

- All TopAppBar icon buttons, chips, filter chips, switches, and card action rows enforce `minimumInteractiveComponentSize()` or explicit `heightIn(min = 48.dp)`–`64.dp`.
- All screens center column/list content cleanly inside responsive `BoxWithConstraints` max-width bounds (`560.dp`–`760.dp`) with `WindowInsets.navigationBars` padding.
- Every visual indicator uses `MaterialTheme.colorScheme` / `YuzinTheme.colors` semantic tokens for dark and light modes with zero hardcoded hex colors in new/polished composables.
