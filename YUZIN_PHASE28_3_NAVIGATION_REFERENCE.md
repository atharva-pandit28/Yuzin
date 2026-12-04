# YUZIN PHASE 28.3 — NAVIGATION & TEST TAG REFERENCE

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Scope:** Adaptive Navigation Shell, Destinations, DataStore Keys, and UI `testTag` Inventory

---

## 1. Adaptive Layout Behavior (`YuzinWindowSize`)

| Window Width | Breakpoint | Primary Shell | History Access |
|---|---|---|---|
| `< 600.dp` | `YuzinWindowSize.COMPACT` | `ModalNavigationDrawer` + full-height Chat canvas (no bottom bar) | Top bar `history_button` or swipe-right edge gesture |
| `600.dp – 839.dp` | `YuzinWindowSize.MEDIUM` | Left `NavigationRail` (`adaptive_navigation_rail`) + toggleable `ModalNavigationDrawer` | `rail_drawer_toggle_btn` or `history_button` |
| `>= 840.dp` | `YuzinWindowSize.EXPANDED` | Persistent `PermanentNavigationDrawer` (`296.dp`) when `isExpandedDrawerVisible == true`; collapses cleanly to `NavigationRail` | Always visible when expanded; `drawer_close_btn` collapses, `rail_drawer_toggle_btn` reopens |

---

## 2. Navigation Destinations (`YuzinDestination`)

| Enum Value | Route String | Entry Points | Top-Level Drawer Swipe Enabled |
|---|---|---|---|
| `CHAT` | `"chat"` | Start destination, `drawer_quick_chat_btn`, `nav_chat_tab`, New Chat, Session tap, deep links | Yes |
| `ACTIONS` | `"actions"` | `drawer_quick_tools_btn`, `nav_tools_tab`, `ACTION_OPEN_BRIEFING` | Yes |
| `MEMORIES` | `"memories"` | `drawer_quick_memories_btn`, `nav_memories_tab`, Chat top controls | Yes |
| `PERSONALITY` | `"personality"` | `drawer_quick_style_btn` | Yes |
| `VOICE` | `"voice"` | `drawer_quick_voice_btn`, `nav_voice_tab` | Yes |
| `PRIVACY` | `"privacy"` | `drawer_settings_btn`, `rail_settings_btn`, Chat `settings_button` | Yes |
| `DIAGNOSTICS` | `"diagnostics"` | `PrivacyScreen` -> `settings_ai_diagnostics_entry`, Chat `chat_ai_status_pill` | No (Back closes drawer first if open, then pops stack) |
| `TRAINING_LAB` | `"training_lab"` | `PrivacyScreen` -> Training Lab entry | No |
| `HISTORY` | `"history"` | Expanded mode `history_button` / direct route | No |
| `SIGN_IN` | `"sign_in"` | `drawer_account_card`, Chat account icon, Settings account entry | No |

---

## 3. DataStore Preferences (`ConversationPreferencesStore`)

- **File Name:** `yuzin_conversation_prefs` (`preferencesDataStoreFile`)
- **Keys:**
  - `pinned_sessions_<sanitizedOwnerId>` (`StringSet`): Owner-isolated set of pinned `sessionId` values.
  - `expanded_drawer_visible` (`Boolean`, default `true`): Persists Expanded-mode drawer open/collapsed state.

---

## 4. Conversation Organization Rules (`ConversationHistoryOrganizer`)

1. Sessions with `isDeleted == true` or blank `sessionId` are excluded.
2. Sessions are deduplicated by `sessionId` and sorted by `lastUpdated DESC`.
3. Pinned sessions appear strictly inside the top `Pinned` group (`PINNED`) and are omitted from chronological date buckets to guarantee zero duplication.
4. Unpinned sessions group into `TODAY`, `YESTERDAY`, `PREVIOUS_7_DAYS`, `PREVIOUS_30_DAYS`, and `OLDER` using the active device `TimeZone` (API 24+ `Calendar`).
5. Blank or whitespace-only titles render as `"Untitled conversation"`.

---

## 5. Key UI `testTag` Reference

### Drawer & Navigation Shell
- `history_drawer_content`, `modal_navigation_drawer_sheet`, `permanent_navigation_drawer`, `permanent_navigation_drawer_sheet`
- `drawer_brand_logo`, `drawer_close_btn`, `drawer_new_chat_btn`
- `drawer_search_input`, `drawer_search_clear_btn`, `drawer_search_empty_state`, `drawer_search_empty_clear_btn`
- `drawer_empty_state`, `drawer_history_list`, `drawer_pinned_section_header`, `drawer_date_section_<BUCKET>`
- `drawer_session_item_<sessionId>`, `drawer_session_active_badge_<sessionId>` *(inside clickable item; inspect with `useUnmergedTree = true`)*
- `drawer_session_menu_<sessionId>`, `session_action_pin_<sessionId>`, `session_action_rename_<sessionId>`, `session_action_delete_<sessionId>`
- `rename_session_dialog`, `rename_session_input`, `rename_session_confirm_btn`, `rename_session_cancel_btn`
- `delete_session_dialog`, `delete_session_confirm_btn`, `delete_session_cancel_btn`
- `drawer_quick_chat_btn`, `drawer_quick_tools_btn`, `drawer_quick_memories_btn`, `drawer_quick_voice_btn`, `drawer_quick_style_btn`
- `drawer_account_card`, `drawer_settings_btn`

### Adaptive Rail & Preserved Screen Tags
- `adaptive_navigation_rail`, `rail_drawer_toggle_btn`, `rail_new_chat_btn`, `rail_settings_btn`
- `nav_chat_tab`, `nav_tools_tab`, `nav_memories_tab`, `nav_voice_tab`
- Preserved Chat/History tags: `history_button`, `new_chat_button`, `settings_button`, `chat_text_input`, `history_start_new_chat`, `history_back_btn`

---

## 6. Integration Notes & Known Limitations for Phase 28.4

- `YuzinNavHost` passes `onOpenHistoryFromChat` into `ChatScreen` (`history_button` triggers modal drawer open on `COMPACT`/`MEDIUM` and `HISTORY` route on `EXPANDED`). Phase 28.4 `ChatTopBar` should keep `history_button` (with drawer/menu icon) and `new_chat_button` (`startNewChat()`) wired to these exact callbacks.
- `ChatScreen` currently handles `BackHandler` nowhere internally; system back behavior is managed at the shell level (`BackHandler(enabled = drawerState.isOpen)`) and via `NavHost`. Any Phase 28.4 bottom sheets or overlays (`VoiceSessionOverlay`, `+` Quick Action Sheet) must dismiss cleanly via sheet state or `BackHandler` without disrupting drawer dismissal.
- `YuzinDestination.CHAT` enables edge-swipe opening of the drawer (`allowGestures = true`), so horizontal carousels inside `ChatScreen` (e.g., quick prompt chips) should avoid overlapping the left system edge gesture zone.

