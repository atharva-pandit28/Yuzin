# YUZIN PHASE 28.3.1 — NAVIGATION & HISTORY REMEDIATION REPORT

**Project:** Yuzin Android  
**Package:** `com.aistudio.yuzin.kmzrt`  
**Phase:** 28.3.1 — Navigation & History Remediation (Stabilization before Phase 28.4)  
**Design System:** Phase 28.2 Calm Companion Canvas  
**Room Schema:** Version 16 (unchanged — 25 entities, 13 DAOs, `MIGRATION_1_2`..`MIGRATION_15_16`)

---

## 1. Executive Summary

Phase 28.3.1 audited the Phase 28.3 adaptive navigation shell, conversation history pipeline, Firebase/Firestore sync integration, APK outputs, and unit/UI regression coverage. Verified navigation state, `NavHost` preservation, and Expanded-mode history entry defects were remediated cleanly with minimal, surgical changes while preserving Room v16, Firebase Auth/App Check/AI Logic/Firestore rules, `ConversationEngine`, voice/TTS pipelines, and deferred Phase 28.4 screen work.

---

## 2. Pre-Implementation Audit & Remediation Matrix

| Area | Audit Finding | Resolution Status | Summary of Action Taken |
|---|---|---|---|
| **Issue A — Expanded History Entry Point** | In `YuzinNavigationShell.kt`, `YuzinWindowSize.EXPANDED` passed `onOpenHistoryFromChat = { navigateTo(YuzinDestination.HISTORY) }` for both expanded and collapsed sidebar states, pushing a redundant `HistoryScreen` while the persistent sidebar existed or instead of reopening it. | **Fixed** | Wired `history_button` in `EXPANDED` to toggle/reopen the persistent sidebar (`viewModel.setExpandedDrawerVisible(!effectiveExpandedDrawerVisible)`) and clear any transient override, never pushing a duplicate `HistoryScreen`. |
| **Issue B — Navigation State & Resize Continuity** | `YuzinNavigationShell.kt` previously instantiated 4 separate `YuzinNavHost(...)` calls across `when (windowSize)` branches, tearing down `NavHost` and screen scroll state (`rememberLazyListState`) on `Compact <-> Medium <-> Expanded` resizes and sidebar collapses. `YuzinNavigationDrawerContent` also dismissed the persistent sidebar on session taps, and `isExpandedDrawerVisible` used `WhileSubscribed(5000)`. | **Fixed** | 1) Hoisted a single `movableContentOf` `YuzinNavHost` shared across all breakpoints.<br>2) Unified `COMPACT` and `MEDIUM` under a single `ModalNavigationDrawer` sharing `drawerState` (`rememberSaveable`).<br>3) Separated transient modal visibility (`drawerState`) and cross-breakpoint session bridge (`expandedSessionOverride`) from durable DataStore `expanded_drawer_visible` so Compact/Medium modal gestures never overwrite the Expanded preference and shrinking `Expanded -> Medium/Compact` never pops open an unwanted modal overlay.<br>4) Added `onDismissOnNavigation` in `YuzinNavigationDrawerContent` (`null` in `EXPANDED`, modal close in `COMPACT`/`MEDIUM`) so picking a session or tapping `New Chat` keeps the persistent sidebar open.<br>5) Switched `ConversationHistoryCoordinator.isExpandedDrawerVisible` to `SharingStarted.Eagerly`. |
| **Issue C — History Sync & Search Scope** | Verified `FirestoreCloudSyncTransport.fetchUserBundle(uid)` fetches `users/$uid/sessions` and `users/$uid/messages` (strictly `isOwner(userId)` in `firestore.rules`), `CloudSyncEngine.convergeSessions`/`convergeMessages` pulls remote records into owner-scoped Room tables, and `YuzinRepository.searchSessions` queries `ConversationDao.searchSessionsForOwner` across Room titles, summaries, and message text offline-first. | **Verified & Documented** | Confirmed no unbounded direct Firestore search queries or cross-owner leakage exist. Verified offline search, cross-account isolation, and DataStore pin isolation via new tests (`YuzinPhase28_3_1RemediationTest` Test 05) and updated `YUZIN_PHASE28_3_1_NAVIGATION_REFERENCE.md` to state the offline-first synced Room search model accurately. |
| **Issue D — APK Deliverable Parity** | Earlier `yuzin-debug.apk` differed from `app-debug.apk` because a subsequent build overwrote `app-debug.apk` after copying. | **Fixed** | Built fresh via `gradle :app:assembleDebug` after all production edits, copied `app-debug.apk` to `yuzin-debug.apk`, and verified identical byte size and SHA-256 hash (`453119d3044ba1de842f5e69107d77528ad83839d510510e37b43f6b446fd5a8`). |
| **Issue E — Full Suite Execution Coverage** | Phase 28.3 verification had run 16 of 38 test classes. | **Fixed** | Executed all 38 pre-existing test classes plus the new `YuzinPhase28_3_1RemediationTest` (39 suites, 712 tests total; 712 passed, 0 failed, 0 errors, 0 skipped). |
| **Issue F — Phase 28.3.1 Documentation Parity** | Phase 28.3 documentation needed remediation updates reflecting Expanded `history_button` behavior, resize/config state continuity, synced-Room search semantics, full 39-suite counts, and verified APK checksums. | **Fixed** | Generated the four Phase 28.3.1 reports strictly from observed source files, XML results, and APK tool outputs. |

---

## 3. Production Files Modified

1. `app/src/main/java/com/example/ui/navigation/YuzinNavigationShell.kt`
   - Hoisted `sharedNavHost` via `remember(viewModel, navController) { movableContentOf { ... } }` with `rememberUpdatedState` callbacks and live `navController.currentBackStackEntry?.destination?.route` checks inside `navigateTo`.
   - Unified `YuzinWindowSize.COMPACT` and `YuzinWindowSize.MEDIUM` inside a single `ModalNavigationDrawer` sharing `drawerState` (`rememberSaveable`), adding `YuzinAdaptiveNavigationRail` when `windowSize == YuzinWindowSize.MEDIUM`.
   - Added `expandedSessionOverride` and `previousWindowSize` (`rememberSaveable`) plus a `LaunchedEffect(windowSize)` transition handler:
     - `(Compact|Medium) -> Expanded` when modal is open promotes visibility via `expandedSessionOverride = true` and snaps `drawerState` closed without mutating DataStore.
     - `Expanded -> (Compact|Medium)` clears `expandedSessionOverride` while keeping the modal closed so shrinking never covers chat unexpectedly.
     - Explicit collapse/expand/toggle in `Expanded` clears `expandedSessionOverride` and persists only the durable DataStore `expanded_drawer_visible` preference.
   - Wired `onOpenHistoryAction` in `Expanded` to toggle/reopen the persistent sidebar instead of navigating to `YuzinDestination.HISTORY`.
   - Scoped `allowGestures` and `BackHandler` to `windowSize != YuzinWindowSize.EXPANDED`.
2. `app/src/main/java/com/example/ui/navigation/YuzinNavigationDrawer.kt`
   - Added `onDismissOnNavigation: (() -> Unit)? = onCloseDrawer` parameter so modal drawers close on session selection while `EXPANDED` `PermanentNavigationDrawer` stays open (`onDismissOnNavigation = null`).
3. `app/src/main/java/com/example/ui/history/ConversationHistoryCoordinator.kt`
   - Updated `isExpandedDrawerVisible` to `SharingStarted.Eagerly` so collapsed durable sidebar state never briefly flashes back to `true` across resubscriptions.

---

## 4. Verification of Non-Regression & Scope Preservation

- **Room v16 Preserved:** `AppDatabase.kt` remains at `version = 16` with 25 entities, 13 DAOs, and `MIGRATION_1_2` through `MIGRATION_15_16` untouched.
- **Security & Cloud Preserved:** `firestore.rules` (727 lines), App Check (`configureAppCheck`), Google Sign-In (`AuthManager`), `CloudSyncEngine`, `ConversationEngine`, memory pipelines, and voice/TTS pipelines remain untouched.
- **Phase 28.4 Deferred:** `ChatScreen.kt` layout/composer redesign, voice session overlays, Settings consolidation, and Advanced Studio were NOT started in this phase.
