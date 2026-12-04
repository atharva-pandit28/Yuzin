# YUZIN PHASE 28.5 — UI & DESIGN REFERENCE

**Theme Foundation:** Phase 28.2 Calm Companion Canvas (`YuzinTheme.colors`, `MaterialTheme.colorScheme`, `YuzinComponentShapes`, `YuzinTheme.motion`, `YuzinTheme.spacing`). Zero hardcoded hex colors exist in Phase 28.5 components.

---

## 1. YuzinOrb 2.0 State Matrix

| `OrbState` | Semantic Tokens | Motion Behavior | Reduced-Motion Behavior | Accessibility `stateDescription` |
| :--- | :--- | :--- | :--- | :--- |
| `IDLE` | `orbCore` + `orbSecondary` | Gentle 2.8s breathing pulse + 14s ambient orbit | Static calm ring (`scale = 1.0`) | `"Idle"` |
| `REQUESTING_PERMISSION` | `warning` + `orbCore` | Dashed cautious halo ring | Static dashed perimeter ring | `"Requesting permission"` |
| `INITIALIZING` | `orbSecondary` + `orbGlow` | 1.2s rotating setup sweep arc | Static setup sweep arc (`45deg`) | `"Initializing"` |
| `LISTENING` | `voiceListening` + `orbCore` | Real RMS-driven scale (`0..10f`), concentric ripples, & 24 acoustic ticks (`0` activity when silent) | Static steady ring + baseline RMS ticks | `"Listening"` |
| `PROCESSING` | `voiceProcessing` + `orbGlow` | Counter-rotating dual orbital thinking arcs (1.6s loop) | Steady static orbital arcs | `"Processing"` |
| `SPEAKING` | `voiceSpeaking` + `orbSecondary` | Fluid 0.9s sinusoidal aura bloom + 3 harmonic rings | Static expanded speaking halo | `"Speaking"` |
| `ERROR` | `error` + `warning` | Calm double-stroke error halo + center `!` emblem | Static error halo + `!` emblem | `"Error"` |
| `CANCELLED` | `textMuted` + `border` | Soft spring contraction (`0.92f`) and muted orbital settle | Static muted ring | `"Cancelled"` |

---

## 2. Full-Screen Voice Mode Overlay Layout & Entry Points

### Entry Points
- **Chat Top Bar Status Strip:** `open_voice_overlay_pill` (`"Voice Overlay"` pill placed cleanly after `chat_sync_status_pill`).
- **Chat Quick Tools Sheet (`+`):** `quick_tool_voice_overlay` (`"Voice Overlay"` tile under Companion Shortcuts).

### Adaptive Layouts (`BoxWithConstraints`)
- **COMPACT (`< 600dp`):** Vertical centered stack (`188.dp` `YuzinOrb` -> `StateIndicatorBadge` -> hint -> scrollable live transcript & assistant preview cards -> pinned `VoiceOverlayControlsBar`).
- **MEDIUM (`600dp..839dp`):** Centered single-column workspace (`widthIn(max = 640.dp)`, `216.dp` `YuzinOrb`).
- **EXPANDED (`>= 840dp`):** Two-column balanced workspace: Left pane displays `232.dp` `YuzinOrb`, `StateIndicatorBadge`, and action hint; Right pane (`widthIn(max = 520.dp)`) displays error recovery (when active), `VoiceLiveTranscriptCard`, and `VoiceAssistantPreviewCard`; Controls dock cleanly centered below.

---

## 3. Verified `testTag` Inventory

| Component / Element | `testTag` | Min Target Size |
| :--- | :--- | :--- |
| Top Bar Open Pill | `open_voice_overlay_pill` | `>= 48dp` |
| Quick Tools Shortcut | `quick_tool_voice_overlay` | `>= 48dp` |
| Overlay Root Surface | `voice_mode_overlay` | Full screen |
| Overlay Top Bar & Logo | `voice_overlay_top_bar`, `voice_overlay_brand_logo`, `voice_overlay_title`, `voice_overlay_route_label` | — |
| Overlay Close Button | `voice_overlay_close_btn` | `>= 48dp` |
| YuzinOrb 2.0 | `yuzin_orb` | `>= 48dp` (`188..232dp`) |
| State Indicator Badge | `state_indicator_badge` | `LiveRegionMode.Polite` |
| Live Transcript Card | `voice_overlay_transcript_card`, `voice_overlay_transcript_text` | `LiveRegionMode.Polite` |
| Assistant Preview Card | `voice_overlay_assistant_preview_card`, `voice_overlay_assistant_preview_text` | — |
| Error & Permission Card | `voice_overlay_error_card`, `voice_overlay_retry_btn`, `voice_overlay_open_settings_btn`, `voice_overlay_dismiss_error_btn` | `>= 48dp` |
| Bottom Controls Bar | `voice_overlay_controls_bar`, `voice_overlay_start_listening_btn`, `voice_overlay_stop_listening_btn`, `voice_overlay_primary_retry_btn`, `voice_overlay_stop_speaking_btn`, `voice_overlay_cancel_btn`, `voice_overlay_mute_output_btn`, `voice_overlay_return_chat_btn` | `>= 48dp` |
