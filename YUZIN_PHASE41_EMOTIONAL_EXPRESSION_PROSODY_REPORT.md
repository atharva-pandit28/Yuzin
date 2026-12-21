# Yuzin Phase 41 — Emotional Expression & Prosody Report

## Integration with Phase 34
- `NaturalSpeechPreparer.resolveProsody(emotion, stylePlan)` maps Phase 34 `EmotionAnalysisResult` and `ResponseStylePlan` to conservative, natural `SpeechProsodyProfile` bounds (`rateMultiplier` 0.90–1.03, `pitchMultiplier` 0.96–1.02).
- `YuzinViewModel.speakWithMicCoordination` receives `aiResponse.conversationAnalysis?.emotion` and `stylePlan` and applies bounded modulation within `[0.65f, 1.75f]` speed and `[0.80f, 1.20f]` pitch.

## Safety Guardrails
- **Distress / Crisis (`GROUNDED_SAFE`):** Calm slower cadence (`0.90x`), lowered gentle pitch (`0.96x`), shorter paused chunks (`175` chars), `calmModeActive = true`.
- **Frustrated / Sad / Anxious / Tired:** Gentle calmer pacing (`0.92x–0.94x`), never artificially enthusiastic or cheerful.
- **User Correction Honored:** When `emotion.correctedByUser == true`, neutral prosody (`1.0x`) is used instead of overriding the user's stated state.
- **Zero Diagnosis / Zero Dependency:** Prosody never implies personal human feelings, medical/psychological diagnosis, or emotional dependency.
