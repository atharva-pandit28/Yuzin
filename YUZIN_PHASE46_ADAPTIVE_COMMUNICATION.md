# Yuzin Phase 46 — Adaptive Communication

## Current-Turn Precedence
`PreferenceLearningEngine.extractTemporaryOverride(...)` detects explicit instructions in the current message (concise/detailed, beginner/advanced, English/Hindi/Hinglish, bullets/table). Those overrides **always take priority** over stored preferences (`overriddenByCurrentMessage = true`).

## Voice & Text Continuity
- Voice output automatically selects `formattingStyle = "spoken_plain"` and defaults length to `"concise"` unless overridden.
- Preserves natural English, Hindi, and Hinglish language hints across text and voice.
- Integrates cautiously with Phase 34 `EmotionAnalysisResult` without exposing robotic templates or diagnosing feelings.
