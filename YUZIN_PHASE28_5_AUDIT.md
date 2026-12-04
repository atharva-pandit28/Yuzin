# YUZIN PHASE 28.5 — VOICE MODE OVERLAY & YUZINORB 2.0 AUDIT

**Package:** `com.aistudio.yuzin.kmzrt` (source namespace `com.example`)  
**Scope:** Phase 28.5 pre-implementation audit of existing voice pipeline, orb UI, Phase 28.4 `ChatScreen` components, navigation shell, permissions, lifecycle, and design system.

---

## 1. Existing Architecture & Reusable Components

### 1.1 Speech Recognition & Voice Pipeline (`com.example.domain.speech`)
- **`SpeechRecognitionService.kt`**:
  - Already models an 8-state pipeline (`VoicePipelineState`) and sealed `SpeechRecognitionState`:
    - `Idle`, `RequestingPermission`, `Starting` (`INITIALIZING`), `Listening(rmsDb, partialText)`, `Processing(partialText)`, `Success(transcript, utteranceToken, languageLocale, isFinal)`, `Error(message, errorCode, isPermissionError)`, `Cancelled`.
  - Exposes `state: StateFlow<SpeechRecognitionState>`, `voiceState: StateFlow<VoicePipelineState>`, and `telemetry: StateFlow<VoiceDiagnosticsTelemetry>`.
  - Enforces single active `RecognizerHandle`, 30s listening timeout, 5.5s initialization timeout, 8s processing timeout, stale-callback rejection after cancel/destroy, and automatic 1.2s (`Cancelled`) / 3.5s (`Error`) reset to `Idle`.
  - Supports `startListening(languageLocale, preferOnDevice)`, `stopListening()`, `cancelListening(immediateIdle)`, `markRequestingPermission()`, `resetState()`, and `shutdown()`.
  - Supports English (`en-IN`), Hindi (`hi-IN`), and best-effort Hinglish without fabricating support claims.

### 1.2 Text-to-Speech (`TextToSpeechService.kt`)
- Exposes `isSpeaking: StateFlow<Boolean>`, `engineInitState: StateFlow<TtsInitState>`, `engineMode: StateFlow<TtsEngineMode>`, `hindiVoiceStatus`, `statusNotice: StateFlow<String?>`, `audioOutputRoute: StateFlow<String>` (`"Phone Speaker"`, `"Wired Headset"`, `"Bluetooth Audio"`), and `audioFocusState`.
- Supports `speak(..., dedupeKey)`, `stop()` (precedes `speak()` cleanly without post-speak cancellation races), `clearStatusNotice()`, and `ACTION_AUDIO_BECOMING_NOISY` / transient audio focus handling.

### 1.3 Unified Voice Conversation Coordinator (`VoiceConversationController.kt` & `YuzinViewModel.kt`)
- **`YuzinViewModel`** wires:
  - `speechState`, `voiceState`, `voiceTelemetry`, `isSpeaking`, `audioLevel` (`StateFlow<Float>` derived from `Listening.rmsDb`, `0f` otherwise), `orbState: StateFlow<OrbState>`, `voiceConversationUiState: StateFlow<VoiceConversationUiState>`, `liveTranscript: StateFlow<String>`, `recognizedTranscriptPreview: StateFlow<String>`, `streamingAssistantText: StateFlow<String?>`, `isThinking: StateFlow<Boolean>`, `messages: StateFlow<List<ConversationMessage>>`, `errorMessage: StateFlow<String?>`, `micPermissionDeniedPermanently: StateFlow<Boolean>`.
  - Action APIs: `startVoiceInput()`, `stopVoiceInput()`, `cancelVoiceInput()`, `toggleVoiceInput()`, `interruptSpeaking()`, `stopSpeech()`, `stopAiGeneration()`, `replaySpeech()`, `replayLastResponse()`, `setVoiceConversationEnabled()`, `toggleAutoSpeakResponse()`, `onMicrophonePermissionRequested()`, `onMicrophonePermissionResult()`, `clearError()`, `clearMicPermissionError()`, `retryLastPrompt()`.
  - Single-submission utterance guard via `lastConsumedUtteranceToken` and a 3-second duplicate-transcript window (`lastSubmittedVoiceTranscript` / `lastSubmittedVoiceTimeMs`).
  - Wake-word mic coordination (`pausedWakeForForegroundVoice` / `pausedWakeForTtsPlayback`) so foreground voice capture and background wake recognition never contend for hardware audio input.

### 1.4 Existing Orb, Indicators & Official Logo
- **`YuzinOrb.kt`** (`app/src/main/java/com/example/ui/components/YuzinOrb.kt`):
  - Currently defines only 5 `OrbState` values: `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`.
  - Uses `Canvas`, `rememberInfiniteTransition`, `YuzinTheme.colors`, `YuzinTheme.motion.reducedMotion`, `minimumInteractiveComponentSize()`, and `testTag("yuzin_orb")`.
  - Used by `OnboardingScreen.kt` (`OrbState.IDLE`) and verified by `YuzinPhase28_2DesignSystemTest.kt` and `YuzinVoicePipelineTest.kt`.
- **`StateIndicatorBadge.kt`** (`app/src/main/java/com/example/ui/components/StateIndicatorBadge.kt`):
  - Already handles `SpeechRecognitionState` (`RequestingPermission`, `Starting`, `Processing`, `Success`, `Cancelled`) and `OrbState`, using `LiveRegionMode.Polite` and `testTag("state_indicator_badge")`.
- **`YuzinBrandLogo.kt`**:
  - Official `yuzin_logo_dark` / `yuzin_logo_light` painter (`aspectRatio(1.43f)`). Must be reused directly and never recreated with vector paths or custom shapes.

### 1.5 Completed Phase 28.4 `ChatScreen` & Navigation Shell
- **`ChatScreen.kt`** delegates to 9 modular components (`ChatTopBar`, `ChatBannerSlot`, `ChatContextualCards`, `ChatMessageList`, `ChatMessageBubble`, `MarkdownMessageRenderer`, `ChatComposerBar`, `ChatQuickToolsSheet`, `ChatUiModels`).
- High-frequency flows (`audioLevel`, `liveTranscript`, `streamingAssistantText`) are isolated into leaf composables (`VoiceMicButtonWithLevel`, `ChatVoiceCaptureBanner`, `StreamingAssistantReplyCard`) so root `ChatScreen` does not recompose on every frame.
- **`YuzinNavigationShell.kt`** provides adaptive navigation across `COMPACT` (`ModalNavigationDrawer`), `MEDIUM` (`NavigationRail` + modal drawer), and `EXPANDED` (`PermanentNavigationDrawer` or `NavigationRail`), using `NavHost` and `movableContentOf`.
- **`MainActivity.kt`** already distinguishes configuration changes (`if (!isChangingConfigurations)`) before calling `viewModel.onAppBackgrounded()` in `onPause`/`onStop`, preventing rotation/window-resize from terminating active voice sessions.

---

## 2. Gaps Identified for Phase 28.5

1. **`OrbState` Enum Incomplete (5 vs 8 states)**:
   - Currently lacks `REQUESTING_PERMISSION`, `INITIALIZING`, `PROCESSING`, and `CANCELLED` (collapsing `Starting`, `Processing`, and `isThinking` into `THINKING`, and hiding `RequestingPermission` and `Cancelled` under `IDLE`).
   - Phase 28.5 requires explicit visual states in `OrbState`: `IDLE`, `REQUESTING_PERMISSION`, `INITIALIZING`, `LISTENING`, `PROCESSING`, `SPEAKING`, `ERROR`, `CANCELLED`.
2. **Orb Audio Reactivity & Recomposition Isolation**:
   - Current `YuzinOrb` takes `audioLevel: Float` directly, which would force any parent collecting `viewModel.audioLevel` to recompose on every RMS update (~10–20Hz). Adding a `StateFlow<Float>` overload/isolated leaf collector inside `YuzinOrb` keeps parent overlays stable while rendering genuine waveform reactivity strictly when `state == OrbState.LISTENING` and `audioLevel > 0f`.
3. **No Dedicated Full-Screen Voice Mode Overlay**:
   - Voice interaction currently lives inside an inline composer banner (`ChatVoiceCaptureBanner`) without a calm centered `YuzinOrb 2.0`, dedicated live transcript & streaming response canvas, or focused voice action controls.
4. **Control Precision for Phase 28.5**:
   - Microphone hardware does NOT have a partial OS SpeechRecognizer "mic mute" toggle without stopping recognition, whereas **Voice Output Mute/Unmute** (`spokenResponseEnabled` / `autoSpeakResponse` via `viewModel.toggleAutoSpeakResponse`) IS fully backed by existing infrastructure. Only real, wired controls will be exposed—no fake or stubbed controls.

---

## 3. Risks & Mitigations

| Risk | Mitigation |
| :--- | :--- |
| Breaking Phase 28.4 `ChatTopBar` 320dp layout or `>= 48dp` target tests | Keep the top action row of `ChatTopBar` (5 `IconButton`s) untouched; add the Voice Mode entry affordance in `ChatTopBar`'s scrollable status strip (`open_voice_overlay_pill`, `sizeIn(48.dp, 48.dp)`) and inside `ChatQuickToolsSheet` (`quick_tool_voice_overlay`), preserving `voice_mode_toggle_pill` and `voice_mic_button`. |
| Overlay not visible on full screen in `Expanded`/`Medium` rail layouts vs standalone `ChatScreen` tests | Store `isVoiceOverlayVisible: StateFlow<Boolean>` in `YuzinViewModel` (survives configuration changes). Host full-screen `VoiceModeOverlay` inside `YuzinNavigationShell` over the entire adaptive shell (`isVoiceOverlayHostedExternally = true` passed to `ChatScreen`), with fallback hosting inside standalone `ChatScreen` when `isVoiceOverlayHostedExternally == false`. |
| Root overlay recomposing at high frequency from `audioLevel`, `liveTranscript`, or `streamingAssistantText` | Pass `StateFlow`s down to dedicated leaf composables (`YuzinOrb`, `VoiceLiveTranscriptCard`, `VoiceAssistantPreviewCard`) so only tiny text/canvas regions recompose. |
| Stale voice sessions or mic leaks when leaving overlay or changing configuration | Preserve session across configuration changes (`MainActivity` `!isChangingConfigurations` + ViewModel-backed state). On explicit close / `BackHandler` dismissal, close overlay cleanly and cancel only in-flight mic capture if still active (`RequestingPermission`/`Starting`/`Listening`), avoiding phantom background captures. |
| Existing `YuzinOrb` / `StateIndicatorBadge` / `YuzinVoicePipelineTest` regressions | Keep backward-compatible `YuzinOrb(state, modifier, size, audioLevel, onClick)` default signature for `OnboardingScreen` and Phase 28.2 tests; map `Starting -> INITIALIZING`, `Processing || isThinking -> PROCESSING`, `RequestingPermission -> REQUESTING_PERMISSION`, `Cancelled -> CANCELLED`, `Error -> ERROR` in `YuzinViewModel.orbState` (preserving `assertNotEquals(OrbState.LISTENING, vm.orbState.value)` during `Starting`). |

---

## 4. Implementation Plan

1. **Upgrade `YuzinOrb.kt`, `StateIndicatorBadge.kt`, and `YuzinViewModel.orbState`**:
   - Define all 8 `OrbState` values (`IDLE`, `REQUESTING_PERMISSION`, `INITIALIZING`, `LISTENING`, `PROCESSING`, `SPEAKING`, `ERROR`, `CANCELLED`).
   - Add `StateFlow<Float>` isolated reactivity overload alongside the existing signature, distinct motion/color choreography per state (from `YuzinTheme.colors` + `YuzinTheme.motion`), zero fake audio waveform when `audioLevel <= 0f`, full `reducedMotion` compliance, and rich accessibility semantics (`contentDescription` + `stateDescription`).
   - Update `StateIndicatorBadge` so every `OrbState` renders its coherent semantic token styling and label.
2. **Create Full-Screen `VoiceModeOverlay` (`app/src/main/java/com/example/ui/screens/voice/`)**:
   - Modularize cleanly (<500 lines/file):
     - `VoiceModeOverlay.kt`: Full-screen surface (`MaterialTheme.colorScheme.background`), edge-to-edge `WindowInsets.statusBars` & `WindowInsets.navigationBars`, adaptive Compact / Medium / Expanded layouts (`BoxWithConstraints` + side-by-side layout on Expanded/wide panes), minimal top bar with `YuzinBrandLogo`, companion name, language/route indicator, and Close/Return button (`>= 48dp`), centered `YuzinOrb` 2.0, `StateIndicatorBadge`, and `BackHandler`.
     - `VoiceOverlayContentPanes.kt`: Isolated leaf cards for live partial/recognized transcript (`liveTranscript` + `recognizedTranscriptPreview` without fabricated placeholder transcripts) and assistant response preview (`streamingAssistantText` or latest real assistant reply in active session, with audio route info).
     - `VoiceOverlayControlsBar.kt`: Real action controls (`>= 48dp` targets, font-scale resilient) covering Start Listening, Stop Listening (when `Listening` to finalize utterance), Cancel Listening (during active capture), Interrupt / Stop Assistant Speech (when `Speaking`), Stop Generation (when `isThinking`), Mute/Unmute Voice Output (`toggleAutoSpeakResponse`), Retry (on recoverable error, plus App Settings shortcut if permanently denied), and Return to Text Chat.
3. **Wire `YuzinViewModel`, `ChatScreen`, `ChatTopBar`, `ChatQuickToolsSheet`, and `YuzinNavigationShell`**:
   - Add `_isVoiceOverlayVisible` / `openVoiceOverlay()` / `closeVoiceOverlay()` in `YuzinViewModel` (and clean `onCleared`/`onAppBackgrounded` safety).
   - Add `open_voice_overlay_pill` in `ChatTopBar` and `quick_tool_voice_overlay` in `ChatQuickToolsSheet`.
   - Integrate permission launcher inside `VoiceModeOverlay` for direct mic permission grants/denials from within the overlay.
4. **Verify Tests, All Existing Suites, and APK**:
   - Create `YuzinPhase28_5VoiceOverlayTest.kt` covering all 13 Phase 28.5 verification scenarios.
   - Run all test suites sequentially in controlled batches after final edits, build and verify `yuzin-debug.apk`, and produce all remaining Phase 28.5 reports.
