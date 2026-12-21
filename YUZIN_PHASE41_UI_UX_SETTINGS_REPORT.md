# Yuzin Phase 41 — UI/UX & Settings Report

## Voice Controls & Existing Composer
- Preserved `ChatComposerBar` (accessible >=48dp touch targets, RMS pulse ring, listening/processing/speaking indicators, stop speaking, stop generation, replay last, volume toggle, transcript preview/edit/dismiss).
- Preserved `ChatBannerSlot` retry button (`voice_retry_button`) and permanent permission Settings shortcut (`open_mic_settings_btn`).

## New Spoken Response Behavior Setting
- Added `SpokenResponseBehavior` (`CONCISE`, `BALANCED`/"Natural", `DETAILED`) persisted per owner in `ConversationPreferencesStore` (Preferences DataStore — Room DB v16 completely untouched).
- Exposed `spokenResponseBehavior` and `setSpokenResponseBehavior` in `YuzinViewModel` and wired directly into `speakWithMicCoordination`.
- Added accessible `FilterChip` controls (`spoken_behavior_concise`, `spoken_behavior_balanced`, `spoken_behavior_detailed`) in `VoiceLanguageScreen.kt` directly above `Speaking Speed` with `Modifier.minimumInteractiveComponentSize()`.
- Written chat messages remain complete and unaltered regardless of spoken behavior setting.
