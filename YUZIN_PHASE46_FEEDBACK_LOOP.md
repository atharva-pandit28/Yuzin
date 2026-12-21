# Yuzin Phase 46 — Bounded Feedback Loop

## 7 Supported Feedback Kinds
- `HELPFUL` — records positive signal without training on private chats.
- `TOO_DETAILED` — sets `response_length = concise` (`USER_CORRECTED`).
- `TOO_BRIEF` — sets `response_length = detailed` (`USER_CORRECTED`).
- `IRRELEVANT` — dismisses target suggestion to prevent repeats.
- `UNWANTED` — dismisses target suggestion to prevent repeats.
- `OUTDATED_CONTEXT` — marks target preference `OUTDATED` and dismisses target suggestion.
- `INCORRECTLY_PERSONALIZED` — downgrades target preference to `UNCERTAIN_INFERENCE` (`confidence = 0.2`) for review.

## Safety & Evaluation Isolation
- `split == "held_out"` feedback is strictly **rejected** to prevent held-out benchmark leakage into development or production preferences.
- `modelWeightsModified = false`.
- `privateConversationTrainingEnabled = false`.
