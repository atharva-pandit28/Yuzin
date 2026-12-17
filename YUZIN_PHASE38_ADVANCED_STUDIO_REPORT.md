# YUZIN PHASE 38 — ANDROID ADVANCED STUDIO UI REPORT

## 1. Overview
Implemented across:
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilModels.kt`
- `app/src/main/java/com/example/domain/teachercouncil/TeacherCouncilCoordinator.kt`
- `app/src/main/java/com/example/ui/screens/studio/StudioTeacherCouncilScreen.kt`
- `app/src/main/java/com/example/ui/screens/settings/AdvancedStudioScreen.kt`
- `app/src/main/java/com/example/ui/navigation/YuzinNavigationShell.kt` (`YuzinDestination.TEACHER_COUNCIL`)
- `app/src/main/java/com/example/ui/viewmodel/YuzinViewModel.kt`

## 2. UI Features & Design Compliance
- **Preserves Existing 5-Tab Studio Structure:** `StudioSection` (`OVERVIEW`, `KNOWLEDGE`, `TRAINING`, `EVALUATION`, `DIAGNOSTICS`) remains untouched. `Teacher Council & Learning Studio` launches cleanly from `AdvancedStudioScreen` (`testTag("studio_entry_teacher_council")`).
- **Truthful Teacher Status Cards:** Displays `OpenAI Teacher`, `Claude Teacher`, and `Groq Council Participant` honestly as `NOT_CONFIGURED`, explicitly stating separate API credits are required and consumer subscriptions do not grant API access.
- **Production Lock Banner:** Clearly confirms active chat remains on **Gemini via Firebase AI Logic** (`Auto-Switch: Disabled`, `Auto-Promotion: Disabled`, `Private Chats Excluded`).
- **Interactive Operator Controls:**
  - Candidate review queue with Approve / Reject / Quarantine state badges & `48.dp+` touch-target action buttons (`tc_approve_cand_*`).
  - Dry-run experiment creation (`tc_create_experiment_btn`), baseline-vs-candidate execution, explicit human model promotion gate (requires `evalReportId` + target + human approval), and instant Rollback control.
  - Independent Daily Scheduler switches (Enable/Disable, Pause/Resume, Manual Dry-Check) and offline evaluation runner (`teacher-council-dev-v1`, `teacher-council-heldout-v1`).
- **Accessibility & Material 3 Compliance:** Material 3 color tokens, `enableEdgeToEdge()`, `BackHandler`, `Scaffold` inset padding, and verified `>= 48.dp` touch targets tested in `YuzinPhase38TeacherCouncilTest`.
