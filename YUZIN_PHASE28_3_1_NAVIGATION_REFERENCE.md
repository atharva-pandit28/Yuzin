# YUZIN PHASE 28.3.1 — NAVIGATION & HISTORY ARCHITECTURE REFERENCE

**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`)  
**Supersedes:** `YUZIN_PHASE28_3_NAVIGATION_REFERENCE.md` (with remediated Expanded history entry, unified presentation state, and synced-Room search semantics)

---

## 1. Adaptive Layout Behavior (`YuzinWindowSize`)

A single hoisted `movableContentOf` `YuzinNavHost` instance (`sharedNavHost`) is shared across all window size breakpoints so resize and sidebar-collapse transitions never unmount active destinations or lose scroll offsets.

| Window Width | Breakpoint | Primary Shell | History Drawer Presentation | Chat `history_button` Action |
|---|---|---|---|---|
| `< 600.dp` | `YuzinWindowSize.COMPACT` | Shared `ModalNavigationDrawer` + full-height Chat canvas | Transient modal sheet (`0.84f` width, max `320.dp`); closes on navigation or `drawer_close_btn` / Back | Opens `drawerState` |
| `600.dp – 839.dp` | `YuzinWindowSize.MEDIUM` | Shared `ModalNavigationDrawer` + left `NavigationRail` (`adaptive_navigation_rail`) | Transient modal sheet (`312.dp`); closes on navigation, `drawer_close_btn`, or Back | Opens `drawerState` (`rail_drawer_toggle_btn` also opens `drawerState`) |
| `>= 840.dp` | `YuzinWindowSize.EXPANDED` | Persistent `PermanentNavigationDrawer` (`296.dp`) when `effectiveExpandedDrawerVisible == true`; collapses to `NavigationRail` when `false` | Persistent sidebar remains open when selecting conversations or starting New Chat; collapses only via `drawer_close_btn` or `history_button` toggle | Toggles/reopens persistent sidebar (`setExpandedDrawerVisible(!effectiveExpandedDrawerVisible)`); never pushes duplicate `HistoryScreen` |

---

## 2. Presentation State Ownership & Transition Rules

1. **Transient Modal State (`drawerState`):** Stored via `rememberDrawerState(DrawerValue.Closed)` (`rememberSaveable`). Governs `COMPACT` and `MEDIUM` modal drawer visibility only. Opening or closing the modal never writes to DataStore.
2. **Durable Sidebar Preference (`expanded_drawer_visible`):** Stored in DataStore (`yuzin_conversation_prefs`, collected with `SharingStarted.Eagerly`, default `true`). Updated **only** by explicit Expanded-mode sidebar actions (`drawer_close_btn`, `rail_drawer_toggle_btn`, or `EXPANDED` `history_button`).
3. **Cross-Breakpoint Transition Rules (`YuzinNavigationShell`):**
   - `Compact <-> Medium`: Shares the same `ModalNavigationDrawer` and `drawerState`; open or closed modal state is preserved cleanly.
   - `(Compact|Medium) -> Expanded`: If the modal drawer was open, `expandedSessionOverride = true` keeps history visible in the Expanded sidebar and snaps `drawerState` closed without overwriting DataStore; otherwise Expanded honors durable `expanded_drawer_visible`.
   - `Expanded -> (Compact|Medium)`: Clears `expandedSessionOverride` and keeps `drawerState` closed so shrinking from desktop/tablet never obscures chat with an unexpected modal overlay.
   - **System Back (`BackHandler`):** Intercepts back only when `windowSize != EXPANDED && drawerState.isOpen` (closes modal first; otherwise delegates to `NavHost` backstack).

---

## 3. Navigation Destinations (`YuzinDestination`)

| Enum Value | Route String | Primary Entry Points | Edge-Swipe Gestures (`COMPACT`/`MEDIUM`) |
|---|---|---|---|
| `CHAT` | `"chat"` | Start destination, `drawer_quick_chat_btn`, `nav_chat_tab`, New Chat, Session selection, deep links | Yes |
| `ACTIONS` | `"actions"` | `drawer_quick_tools_btn`, `nav_tools_tab`, `ACTION_OPEN_BRIEFING` | Yes |
| `MEMORIES` | `"memories"` | `drawer_quick_memories_btn`, `nav_memories_tab`, Chat top controls | Yes |
| `PERSONALITY` | `"personality"` | `drawer_quick_style_btn` | Yes |
| `VOICE` | `"voice"` | `drawer_quick_voice_btn`, `nav_voice_tab` | Yes |
| `PRIVACY` | `"privacy"` | `drawer_settings_btn`, `rail_settings_btn`, Chat `settings_button` | Yes |
| `DIAGNOSTICS` | `"diagnostics"` | `PrivacyScreen` (`settings_ai_diagnostics_entry`), Chat `chat_ai_status_pill` | No (back pops stack) |
| `TRAINING_LAB` | `"training_lab"` | `PrivacyScreen` Training Lab entry | No (back pops stack) |
| `HISTORY` | `"history"` | Direct/backward-compatible NavHost route (e.g., standalone `HistoryScreen`) | No |
| `SIGN_IN` | `"sign_in"` | `drawer_account_card`, Chat `chat_account_signin_btn`, Settings account entry | No |

---

## 4. Conversation History & Cloud-to-Room Sync Model

1. **Sync-Backed Local Source of Truth:** When signed in, `CloudSyncEngine.syncForAccount` pulls `users/{uid}/sessions` and `users/{uid}/messages` via `FirestoreCloudSyncTransport.fetchUserBundle` (enforced by `isOwner(userId)` in `firestore.rules`) and converges them into Room tables (`conversation_sessions`, `conversation_messages`) stamped with `ownerId = uid`.
2. **Offline-First Owner-Scoped Search:** `ConversationHistoryCoordinator` debounces search queries (220ms) and executes `YuzinRepository.searchSessions` -> `ConversationDao.searchSessionsForOwner(ownerId, escapedQuery)` across all synced and local Room titles, summaries, and message bodies belonging strictly to `activeOwnerId`. No unbounded direct Firestore queries occur from the drawer search field.
3. **Organization Rules (`ConversationHistoryOrganizer`):** Excludes deleted/blank-ID sessions, deduplicates by `sessionId`, separates DataStore-pinned sessions (`pinned_sessions_<sanitizedOwnerId>`) into `Pinned` without duplication, and buckets remaining sessions chronologically (`Today`, `Yesterday`, `Previous 7 days`, `Previous 30 days`, `Older`).

---

## 5. Readiness Note for Phase 28.4

- Phase 28.4 `ChatScreen` and composer redesign may safely rely on `history_button` invoking `onOpenHistoryFromChat` (modal open on Compact/Medium, sidebar toggle/reopen on Expanded) and on `sharedNavHost` (`movableContentOf`) preserving `ChatScreen` state across breakpoint changes without adding secondary navigation controllers.
