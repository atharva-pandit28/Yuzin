from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import Any


class EmotionCategory(str, Enum):
    NEUTRAL = "neutral"
    EXCITED_POSITIVE = "excited_positive"
    SAD_DISAPPOINTED = "sad_disappointed"
    FRUSTRATED_ANNOYED = "frustrated_annoyed"
    ANXIOUS_STRESSED = "anxious_stressed"
    TIRED_DRAINED = "tired_drained"
    CONFUSED_OVERWHELMED = "confused_overwhelmed"
    PLAYFUL_BANTER = "playful_banter"
    DISTRESS_CRISIS = "distress_crisis"


class EmotionAssessmentState(str, Enum):
    NEUTRAL = "neutral"
    POSSIBLE_EMOTION = "possible_emotion"
    CLEAR_EMOTION = "clear_emotion"
    MULTIPLE_SIGNALS = "multiple_signals"
    UNCERTAIN = "uncertain"
    INSUFFICIENT_CONTEXT = "insufficient_context"
    USER_CORRECTED = "user_corrected"


class ConversationIntent(str, Enum):
    INFORMATIONAL = "informational"
    CODING_DEBUGGING = "coding_debugging"
    CONVERSATIONAL_CHAT = "conversational_chat"
    EMOTIONAL_SUPPORT = "emotional_support"
    TASK_EXECUTION = "task_execution"
    CORRECTION = "correction"
    CLARIFICATION_FOLLOWUP = "clarification_followup"
    RESEARCH = "research"
    MIXED = "mixed"


class TopicTransition(str, Enum):
    NEW_TOPIC = "new_topic"
    CONTINUATION = "continuation"
    ORDINAL_OR_ANAPHORA = "ordinal_or_anaphora"
    USER_CORRECTION = "user_correction"
    TOPIC_RETURN = "topic_return"
    CLARIFICATION = "clarification"


class ConversationTone(str, Enum):
    DIRECT_ANALYTICAL = "direct_analytical"
    WARM_SUPPORTIVE = "warm_supportive"
    CALM_DEESCALATING = "calm_deescalating"
    CONCISE_PRACTICAL = "concise_practical"
    PLAYFUL_CONVERSATIONAL = "playful_conversational"
    GROUNDED_SAFE = "grounded_safe"
    BALANCED_NATURAL = "balanced_natural"


@dataclass(frozen=True)
class EmotionalSignal:
    category: EmotionCategory
    evidence_type: str  # lexical_cue | punctuation_emphasis | repetition | negation | distress
    matched_cue: str
    weight: float
    from_context: bool = False

    def to_dict(self) -> dict[str, Any]:
        return {
            "category": self.category.value,
            "evidence_type": self.evidence_type,
            "matched_cue": self.matched_cue,
            "weight": round(self.weight, 3),
            "from_context": self.from_context,
        }


@dataclass(frozen=True)
class EmotionAnalysisResult:
    primary_emotion: EmotionCategory
    secondary_emotion: EmotionCategory | None
    assessment_state: EmotionAssessmentState
    confidence: float
    signals: tuple[EmotionalSignal, ...] = ()
    is_distress: bool = False
    corrected_by_user: bool = False
    correction_note: str | None = None
    caution_note: str = ""

    def to_dict(self) -> dict[str, Any]:
        return {
            "primary_emotion": self.primary_emotion.value,
            "secondary_emotion": self.secondary_emotion.value if self.secondary_emotion else None,
            "assessment_state": self.assessment_state.value,
            "confidence": round(self.confidence, 3),
            "signal_count": len(self.signals),
            "signals": [s.to_dict() for s in self.signals],
            "is_distress": self.is_distress,
            "corrected_by_user": self.corrected_by_user,
            "correction_note": self.correction_note,
            "caution_note": self.caution_note,
        }


@dataclass(frozen=True)
class MultilingualDetection:
    effective_language: str  # English | Hindi | Hinglish
    detected_script: str  # latin | devanagari | mixed
    explicit_switch_requested: str | None = None
    preserved_technical_terms: tuple[str, ...] = ()
    spoken_locale_tag: str = "en-IN"
    confidence: float = 0.85

    def to_dict(self) -> dict[str, Any]:
        return {
            "effective_language": self.effective_language,
            "detected_script": self.detected_script,
            "explicit_switch_requested": self.explicit_switch_requested,
            "preserved_technical_terms": list(self.preserved_technical_terms),
            "spoken_locale_tag": self.spoken_locale_tag,
            "confidence": round(self.confidence, 3),
        }


@dataclass(frozen=True)
class ResponseStylePlan:
    recommended_tone: ConversationTone
    empathy_level: str  # none | light | moderate | high_crisis_safe
    pacing: str  # concise | balanced | gentle_step_by_step
    humor_allowed: bool
    debate_allowed: bool
    spoken_optimized: bool
    max_suggested_sentences: int | None
    directives: tuple[str, ...] = ()

    def to_dict(self) -> dict[str, Any]:
        return {
            "recommended_tone": self.recommended_tone.value,
            "empathy_level": self.empathy_level,
            "pacing": self.pacing,
            "humor_allowed": self.humor_allowed,
            "debate_allowed": self.debate_allowed,
            "spoken_optimized": self.spoken_optimized,
            "max_suggested_sentences": self.max_suggested_sentences,
            "directives": list(self.directives),
        }


@dataclass(frozen=True)
class ConversationAnalysisResult:
    intent: ConversationIntent
    transition: TopicTransition
    active_topic: str | None
    resolved_referent: str | None
    ordinal_index: int | None
    correction_override: str | None
    prior_topic_anchor: str | None
    needs_clarification: bool
    clarification_question: str | None
    extractive_older_summary: str | None
    emotion: EmotionAnalysisResult
    language: MultilingualDetection
    style_plan: ResponseStylePlan
    normalized_input: str

    def to_dict(self) -> dict[str, Any]:
        return {
            "intent": self.intent.value,
            "transition": self.transition.value,
            "active_topic": self.active_topic,
            "resolved_referent": self.resolved_referent,
            "ordinal_index": self.ordinal_index,
            "correction_override": self.correction_override,
            "prior_topic_anchor": self.prior_topic_anchor,
            "needs_clarification": self.needs_clarification,
            "clarification_question": self.clarification_question,
            "has_older_summary": bool(self.extractive_older_summary),
            "emotion": self.emotion.to_dict(),
            "language": self.language.to_dict(),
            "style_plan": self.style_plan.to_dict(),
        }


@dataclass(frozen=True)
class ContextAssemblyReport:
    system_chars: int
    current_user_chars: int
    recent_turns_kept: int
    recent_turns_dropped: int
    memory_items_included: int
    knowledge_chunks_included: int
    summary_included: bool
    total_chars: int
    max_total_chars: int
    memory_budget_chars: int
    knowledge_budget_chars: int
    degraded_subsystems: tuple[str, ...] = ()
    priority_order: tuple[str, ...] = (
        "system_safety_personality",
        "current_user_turn",
        "recent_conversation_turns",
        "relevant_long_term_memories",
        "retrieved_knowledge_grounding",
        "extractive_older_summary",
    )

    def to_dict(self) -> dict[str, Any]:
        return {
            "system_chars": self.system_chars,
            "current_user_chars": self.current_user_chars,
            "recent_turns_kept": self.recent_turns_kept,
            "recent_turns_dropped": self.recent_turns_dropped,
            "memory_items_included": self.memory_items_included,
            "knowledge_chunks_included": self.knowledge_chunks_included,
            "summary_included": self.summary_included,
            "total_chars": self.total_chars,
            "max_total_chars": self.max_total_chars,
            "memory_budget_chars": self.memory_budget_chars,
            "knowledge_budget_chars": self.knowledge_budget_chars,
            "degraded_subsystems": list(self.degraded_subsystems),
            "priority_order": list(self.priority_order),
        }
