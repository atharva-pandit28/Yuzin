# YUZIN PHASE 28.4 — UI REFERENCE

**Phase:** 28.4 — ChatScreen & Composer Redesign  
**Design System:** Phase 28.2 Calm Companion Canvas (`YuzinTheme`, `MaterialTheme.colorScheme`, `YuzinComponentShapes`, `YuzinMotion`, `YuzinTheme.spacing`)  

---

## 1. Visual Hierarchy & Layout Structure

`ChatScreen` organizes the conversation viewport into 4 non-overlapping bands with edge-to-edge `WindowInsets` discipline:

1. **Top Header (`ChatTopBar.kt`):**
   - Respects `WindowInsets.statusBars`.
   - Leading navigation button (`history_button`, `>= 48.dp`) + official vector `YuzinBrandLogo(height = 18.dp)` + `app_title_text`.
   - Trailing action cluster (`new_chat_button`, `theme_toggle_btn`, `chat_account_signin_btn`, `settings_button`), each enforcing `.sizeIn(minWidth = 48.dp, minHeight = 48.dp)`.
   - Compact horizontal status pill strip (`chat_ai_status_pill`, `voice_mode_toggle_pill`, `wake_status_pill`, `chat_sync_status_pill`) showing friendly user-facing labels (`Online`, `Ready`, `Thinking`, `Offline`, `Local`).
2. **Contextual Banner & Card Slot (`ChatContextualCards.kt`):**
   - Consolidates active notices into a single prioritized banner (`chat_priority_banner`, `chat_sync_conflict_banner`, `chat_account_status_banner`) with queued notice count rather than stacking competing banners.
   - Hosts structured interactive companion cards (`due_call_prompt_card`, `pending_contact_resolution_card`, `pending_followup_suggestion_card`).
3. **Responsive Reading Canvas (`ChatMessageList.kt` + `ChatMessageBubble.kt` + `ChatStreamingIndicator.kt`):**
   - `BoxWithConstraints` enforces calm editorial line lengths (`640.dp` Medium, `720.dp` Expanded).
   - Empty state (`empty_conversation_state`) shows `YuzinBrandLogo`, welcome copy, 4 starter prompt chips (`empty_prompt_chip_0..3`), and `start_conversation_btn`.
   - Transcript list (`chat_transcript_list`) uses stable message ID keys, distinct user (`UserMessageBubble`, `YuzinComponentShapes.UserBubble`, `primaryContainer`) vs assistant (`AssistantMessageBlock`, `YuzinComponentShapes.AssistantCard`, `surface`) styling, `MarkdownMessageRenderer`, memory badges, validated source cards, knowledge citations (`chat_knowledge_citations_card`), retry fallback (`retry_message_btn`), and `48.dp` message actions (`replay_speech_<id>`, `copy_message_<id>`, `feedback_pos_<id>`, `feedback_neg_<id>`).
   - `jump_to_latest_btn` FAB surfaces when scrolled away from the latest turn.
4. **Floating Pill Composer (`ChatComposerBar.kt`):**
   - Floating pill (`floating_chat_composer`, `YuzinComponentShapes.Composer`) with `imePadding()` and `WindowInsets.navigationBars` padding.
   - Integrates `quick_tools_button` (opens `ChatQuickToolsSheet`), multiline `chat_text_input`, `replay_last_response_btn`, `voice_output_toggle_btn`, `voice_mic_button` (`VoiceMicButtonWithLevel`), `stop_generation_btn` / `stop_speaking_button`, `chat_send_button` (with empty-send guard), `recognized_transcript_preview`, and `voice_capture_banner`.

---

## 2. Design Token Mapping

| Surface / Role | Token Used |
| --- | --- |
| Screen canvas background | `MaterialTheme.colorScheme.background` |
| User message bubble | `MaterialTheme.colorScheme.primaryContainer` + `YuzinComponentShapes.UserBubble` |
| Assistant response card | `MaterialTheme.colorScheme.surface` + `YuzinComponentShapes.AssistantCard` |
| Floating composer container | `MaterialTheme.colorScheme.surfaceContainerHigh` + `YuzinComponentShapes.Composer` |
| Inline & fenced code typography | `YuzinTheme.typography.codeBlock` (`JetBrainsMonoFontFamily`) |
| Blockquote accent stripe | `MaterialTheme.colorScheme.primary` (`3.dp`, `IntrinsicSize.Min` height) |
| Motion transitions | `YuzinTheme.motion` (`reducedMotion` aware) |
| Responsive max reading width | `YuzinTheme.spacing.readingMaxWidth(windowSize)` |

*All styling uses theme tokens with zero hardcoded hex color literals in new composables.*

---

## 3. Quick Tools Bottom Sheet (`ChatQuickToolsSheet.kt`)

- `ModalBottomSheet` (`chat_quick_tools_sheet`) containing strictly companion-focused tools:
  - **Conversation Mode Selector:** `gear_pill_ADAPTIVE`, `gear_pill_FRIEND`, `gear_pill_ASSISTANT`, `gear_pill_DEBATE`.
  - **Personality Presets:** `quick_preset_<PRESET_NAME>`.
  - **Suggested Prompts:** `quick_tool_prompt_0..3`.
  - **Companion Shortcuts:** `quick_tool_memories`, `quick_tool_actions`, `quick_tool_voice`, `quick_tool_settings`, plus Fine-tune link to Personality.
- Explicitly excludes developer/diagnostics/training lab tooling from the primary chat sheet.

---

## 4. Complete `testTag` Inventory

- **Header:** `history_button`, `app_title_text`, `new_chat_button`, `theme_toggle_btn`, `chat_account_signin_btn`, `settings_button`, `chat_ai_status_pill`, `voice_mode_toggle_pill`, `wake_status_pill`, `chat_sync_status_pill`
- **Transcript & Empty State:** `chat_transcript_list`, `jump_to_latest_btn`, `empty_conversation_state`, `empty_prompt_chip_0..3`, `start_conversation_btn`, `message_bubble_<id>`
- **Markdown & Bubble Actions:** `markdown_code_block_<idx>`, `copy_code_block_btn_<idx>`, `markdown_table`, `chat_knowledge_citations_card`, `retry_message_btn`, `replay_speech_<id>`, `copy_message_<id>`, `feedback_pos_<id>`, `feedback_neg_<id>`
- **Streaming:** `thinking_bubble`, `thinking_indicator`, `streaming_assistant_text`, `thinking_stop_btn`
- **Composer & Voice:** `floating_chat_composer`, `quick_tools_button`, `chat_text_input`, `replay_last_response_btn`, `voice_output_toggle_btn`, `voice_mic_button`, `chat_send_button`, `stop_generation_btn`, `stop_speaking_button`, `voice_capture_banner`, `cancel_voice_button`, `recognized_transcript_preview`, `edit_recognized_transcript_btn`, `dismiss_recognized_preview_btn`
- **Quick Tools Sheet:** `chat_quick_tools_sheet`, `gear_pill_<KEY>`, `quick_preset_<NAME>`, `quick_tool_prompt_<idx>`, `quick_tool_memories`, `quick_tool_actions`, `quick_tool_voice`, `quick_tool_settings`
- **Banners, Cards & Feedback Dialog:** `chat_priority_banner`, `chat_sync_conflict_banner`, `chat_resolve_conflicts_btn`, `chat_account_status_banner`, `dismiss_account_status_btn`, `open_mic_settings_btn`, `voice_retry_button`, `due_call_prompt_card`, `due_call_now_btn`, `due_call_edit_btn`, `due_call_later_btn`, `due_call_dismiss_btn`, `pending_contact_resolution_card`, `allow_contacts_permission_btn`, `save_without_contact_btn`, `contact_candidate_<id>`, `contact_phone_option_<idx>`, `manual_contact_phone_input`, `submit_manual_number_btn`, `pending_followup_suggestion_card`, `confirm_followup_btn`, `convert_followup_reminder_btn`, `dismiss_followup_suggestion_btn`, `feedback_reason_<REASON>`, `feedback_correction_input`, `feedback_note_input`, `feedback_submit_btn`
