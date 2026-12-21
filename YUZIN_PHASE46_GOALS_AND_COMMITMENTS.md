# Yuzin Phase 46 — Goals & Commitments

## Data Model & Distinction
- `GoalHabitRecord` tracks `GOAL`, `PROJECT`, `COMMITMENT`, and `LEARNING_OBJECTIVE` with lifecycle statuses `ACTIVE`, `PAUSED`, `ARCHIVED`, and `COMPLETED`.
- Converts Phase 42 `PersonalGoal` records directly into `GoalHabitRecord`s while preserving owner scoping and linked task counts.
- Keeps goals strictly distinct from tasks (`UserTask`) and proactive suggestions (`GovernedProactiveSuggestion`).
- Users control status transitions (pause, archive, complete) — Yuzin never turns every conversation into a tracked goal and never infers motivation, discipline, health, or finances.
