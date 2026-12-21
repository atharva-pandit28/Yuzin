"""Phase 46 pure-stdlib models mirroring Android PersonalizationModels.kt."""

from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Dict, List, Optional, Set

from app.specialized.models import CapabilityRegistryEntry


class PreferenceCategory(str, Enum):
    COMMUNICATION = "communication"
    RESPONSE_LENGTH = "response_length"
    EXPLANATION_DEPTH = "explanation_depth"
    LANGUAGE = "language"
    FORMATTING = "formatting"
    LEARNING = "learning"
    TECHNICAL_SKILL = "technical_skill"
    RECURRING_INTEREST = "recurring_interest"
    PRODUCTIVITY = "productivity"
    ACCESSIBILITY = "accessibility"
    INTERACTION_STYLE = "interaction_style"
    RECURRING_GOAL = "recurring_goal"


class PreferenceProvenance(str, Enum):
    TEMPORARY_INSTRUCTION = "temporary_instruction"
    USER_CORRECTED = "user_corrected"
    EXPLICITLY_STATED = "explicitly_stated"
    REPEATED_BEHAVIOR = "repeated_behavior"
    UNCERTAIN_INFERENCE = "uncertain_inference"
    OUTDATED = "outdated"

    @property
    def priority_rank(self) -> int:
        return {
            PreferenceProvenance.TEMPORARY_INSTRUCTION: 6,
            PreferenceProvenance.USER_CORRECTED: 5,
            PreferenceProvenance.EXPLICITLY_STATED: 4,
            PreferenceProvenance.REPEATED_BEHAVIOR: 3,
            PreferenceProvenance.UNCERTAIN_INFERENCE: 2,
            PreferenceProvenance.OUTDATED: 1,
        }[self]


class PersonalizationFeedbackKind(str, Enum):
    HELPFUL = "helpful"
    TOO_DETAILED = "too_detailed"
    TOO_BRIEF = "too_brief"
    IRRELEVANT = "irrelevant"
    INCORRECTLY_PERSONALIZED = "incorrectly_personalized"
    OUTDATED_CONTEXT = "outdated_context"
    UNWANTED = "unwanted"


class SuggestionActionRisk(str, Enum):
    LOW_INFORMATIONAL = "low_informational"
    MEDIUM_STATE_CHANGE = "medium_state_change"
    HIGH_CONSEQUENTIAL = "high_consequential"


class GovernedSuggestionCategory(str, Enum):
    DEADLINE = "deadline"
    UNFINISHED_TASK = "unfinished_task"
    OVERDUE_COMMITMENT = "overdue_commitment"
    SCHEDULE_CONFLICT = "schedule_conflict"
    GOAL_FOLLOW_UP = "goal_follow_up"
    RECURRING_TASK = "recurring_task"
    RELEVANT_NOTE = "relevant_note"
    KNOWLEDGE_RESOURCE = "knowledge_resource"
    EVENT_PREP = "event_prep"


class GoalHabitKind(str, Enum):
    GOAL = "goal"
    PROJECT = "project"
    COMMITMENT = "commitment"
    LEARNING_OBJECTIVE = "learning_objective"


class GoalHabitStatus(str, Enum):
    ACTIVE = "active"
    PAUSED = "paused"
    ARCHIVED = "archived"
    COMPLETED = "completed"


@dataclass
class UserPreferenceRecord:
    id: str
    owner_id: str
    category: PreferenceCategory
    key: str
    value: str
    provenance: PreferenceProvenance
    confidence: float
    observed_count: int = 1
    confirmed_by_user: bool = False
    created_at_s: float = 0.0
    updated_at_s: float = 0.0
    expires_at_s: Optional[float] = None
    source_note: str = ""


@dataclass
class PreferenceUpdateOutcome:
    saved: bool
    record: Optional[UserPreferenceRecord] = None
    blocked_reason: Optional[str] = None
    conflict_note: Optional[str] = None
    requires_user_confirmation: bool = False


@dataclass
class TemporaryTurnOverride:
    preferred_length: Optional[str] = None
    preferred_depth: Optional[str] = None
    language_hint: Optional[str] = None
    formatting_hint: Optional[str] = None
    tone_hint: Optional[str] = None


@dataclass
class AdaptiveCommunicationPlan:
    effective_length: str
    effective_depth: str
    language_hint: str
    formatting_style: str
    tone_hint: str
    is_voice_output: bool = False
    empathy_note: str = ""
    emotion_interpretation_cautious: bool = True
    applied_preference_ids: List[str] = field(default_factory=list)
    overridden_by_current_message: bool = False
    directive_summary: str = ""


@dataclass
class ProactiveGovernancePrefs:
    enabled: bool = True
    max_suggestions_per_day: int = 5
    quiet_hours_enabled: bool = True
    quiet_start_hour: int = 22
    quiet_end_hour: int = 7
    allowed_categories: Set[GovernedSuggestionCategory] = field(default_factory=lambda: set(GovernedSuggestionCategory))
    respect_dismissals: bool = True


@dataclass
class GovernedProactiveSuggestion:
    id: str
    owner_id: str
    category: GovernedSuggestionCategory
    title: str
    summary: str
    source_context: str
    reason_for_suggestion: str
    relevance_score: float
    freshness_label: str
    priority: str = "medium"
    required_permission: Optional[str] = None
    action_risk: SuggestionActionRisk = SuggestionActionRisk.LOW_INFORMATIONAL
    requires_confirmation: bool = True
    dismissed: bool = False
    snoozed_until_s: Optional[float] = None
    suppressed_reason: Optional[str] = None
    created_at_s: float = 0.0
    expires_at_s: float = 0.0


@dataclass
class GoalHabitRecord:
    id: str
    owner_id: str
    kind: GoalHabitKind
    title: str
    status: GoalHabitStatus = GoalHabitStatus.ACTIVE
    milestones: List[str] = field(default_factory=list)
    progress_note: str = ""
    linked_task_count: int = 0
    updated_at_s: float = 0.0


@dataclass
class MemoryEntryAdapter:
    id: str
    owner_id: str
    category: str
    content: str
    layer: str = "SEMANTIC"
    confirmed: bool = False
    timestamp_s: float = 0.0
    is_deleted: bool = False


@dataclass
class PersonalizedRecallResult:
    query: str
    ranked_memories: List[MemoryEntryAdapter]
    relevance_reasons: Dict[str, str]
    suppressed_duplicate_count: int = 0
    conflicts_detected: List[str] = field(default_factory=list)
    outdated_ids: List[str] = field(default_factory=list)
    semantic_embeddings_configured: bool = False
    layer_separation_note: str = (
        "Personal memories are kept strictly separate from public knowledge and model interpretations."
    )


@dataclass
class PersonalizationFeedbackEvent:
    id: str
    owner_id: str
    kind: PersonalizationFeedbackKind
    target_preference_id: Optional[str] = None
    target_suggestion_id: Optional[str] = None
    note: str = ""
    split: str = "production"
    outcome_summary: str = ""
    timestamp_s: float = 0.0


@dataclass
class PersonalizationEvalCaseResult:
    case_id: str
    split: str
    category: str
    passed: bool
    detail: str


@dataclass
class PersonalizationEvalReport:
    split: str
    total_cases: int
    passed_cases: int
    results: List[PersonalizationEvalCaseResult]
    honest_disclosure: str = (
        "Local deterministic fixture evaluation; not an external user-study or model accuracy benchmark."
    )


@dataclass
class PersonalizationDiagnosticsSnapshot:
    owner_id_hash: str = "none"
    duplicate_memory_store_created: bool = False
    active_preferences_count: int = 0
    confirmed_preferences_count: int = 0
    inferred_preferences_count: int = 0
    outdated_preferences_count: int = 0
    sensitive_blocked_count: int = 0
    active_suggestions_count: int = 0
    suppressed_suggestions_count: int = 0
    dismissed_suggestions_count: int = 0
    snoozed_suggestions_count: int = 0
    tracked_goals_count: int = 0
    feedback_events_count: int = 0
    background_ai_jobs_enabled: bool = False
    external_calendar_connected: bool = False
    external_email_connected: bool = False
    location_access_used: bool = False
    semantic_embeddings_configured: bool = False
    private_conversation_training_enabled: bool = False
    model_weights_modified: bool = False
    last_failure_redacted: Optional[str] = None
    extended_capabilities_count: int = 0
    dev_eval_passed: int = 0
    dev_eval_total: int = 0
    held_out_eval_passed: int = 0
    held_out_eval_total: int = 0
    capabilities: List[CapabilityRegistryEntry] = field(default_factory=list)
