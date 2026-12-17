from __future__ import annotations

import re

from app.conversation_intel.models import (
    ConversationTone,
    EmotionAnalysisResult,
    EmotionAssessmentState,
    EmotionCategory,
    EmotionalSignal,
    ResponseStylePlan,
)
from app.schemas.contracts import ContextTurn

_DISTRESS_CUES = (
    "suicidal",
    "want to die",
    "kill myself",
    "hurt myself",
    "self harm",
    "end it all",
    "depressed",
    "feel hopeless",
    "feeling hopeless",
    "i am hopeless",
    "completely hopeless",
    "panic attack",
    "having a breakdown",
    "nobody cares about me",
    "can't take this anymore",
    "worthless",
    "बहुत दुखी हूँ",
    "जीने का मन नहीं",
    "मरना चाहता",
    "खुद को नुकसान",
    "सब खत्म",
)

_SAD_CUES = (
    "failed my",
    "i failed",
    "failed the",
    "didn't pass",
    "did not pass",
    "not selected",
    "rejected",
    "disappointed",
    "discouraged",
    "bombed my",
    "heartbroken",
    "feel down",
    "feeling down",
    "fail ho gaya",
    "fail ho gayi",
    "sab kharab",
    "bura lag raha",
    "फेल हो गया",
)

_FRUSTRATED_CUES = (
    "still doesn't work",
    "still not working",
    "still broken",
    "keeps failing",
    "keep failing",
    "so annoying",
    "frustrated",
    "frustrating",
    "fed up",
    "sick of",
    "irritating",
    "nothing is working",
    "dimag kharab",
    "pareshan",
)

_ANXIOUS_CUES = (
    "anxious",
    "nervous",
    "worried",
    "scared",
    "panicking",
    "stressed out",
    "dreading",
    "overthinking",
    "tensed",
    "tension ho rahi",
    "dar lag raha",
    "ghabrahat",
)

_TIRED_CUES = (
    "so tired",
    "really tired",
    "feeling tired",
    "i'm tired",
    "im tired",
    "just tired",
    "exhausted",
    "drained",
    "burnt out",
    "burnout",
    "long day",
    "rough day",
    "hard day",
    "sleepy",
    "thak gaya",
    "thak gayi",
    "thakan",
    "बहुत थक",
)

_EXCITED_CUES = (
    "got the job",
    "got selected",
    "cleared the exam",
    "i passed",
    "got promoted",
    "we won",
    "finally did it",
    "finished debugging",
    "so excited",
    "great news",
    "best news",
    "maza aa gaya",
    "selection ho gaya",
    "pass ho gaya",
)

_CONFUSED_CUES = (
    "i'm confused",
    "im confused",
    "totally confused",
    "really confused",
    "so confused",
    "confused",
    "completely lost",
    "makes no sense",
    "don't get it",
    "samajh nahi",
    "sir ke upar",
)

_PLAYFUL_CUES = (
    "just a bot",
    "if-else",
    "glorified calculator",
    "just kidding",
    "kidding",
    "haha",
    "lol",
    "roast me",
)

_NEGATED_EMOTION_MAP: tuple[tuple[str, EmotionCategory], ...] = (
    ("not upset", EmotionCategory.SAD_DISAPPOINTED),
    ("not angry", EmotionCategory.FRUSTRATED_ANNOYED),
    ("not mad", EmotionCategory.FRUSTRATED_ANNOYED),
    ("wasn't mad", EmotionCategory.FRUSTRATED_ANNOYED),
    ("wasnt mad", EmotionCategory.FRUSTRATED_ANNOYED),
    ("wasn't upset", EmotionCategory.SAD_DISAPPOINTED),
    ("not sad", EmotionCategory.SAD_DISAPPOINTED),
    ("not frustrated", EmotionCategory.FRUSTRATED_ANNOYED),
    ("not stressed", EmotionCategory.ANXIOUS_STRESSED),
    ("not worried", EmotionCategory.ANXIOUS_STRESSED),
    ("gussa nahi", EmotionCategory.FRUSTRATED_ANNOYED),
    ("pareshan nahi", EmotionCategory.ANXIOUS_STRESSED),
)

_TECHNICAL_WORDS_IGNORE_FALSE_POSITIVE = frozenset(
    {"error", "fail", "failed", "failure", "crash", "exception", "panic", "abort", "deadlock", "kill"}
)


class EmotionalSignalExtractor:
    """Extracts conservative, auditable emotional signals without guessing from benign tech jargon."""

    @staticmethod
    def _is_pure_technical_context(lower: str) -> bool:
        has_code_markers = any(
            tok in lower
            for tok in ("traceback", "stack trace", "compile", "http 500", "http 404", "exception", "pytest", "gradle", "kotlin", "def ", "```")
        )
        first_person = any(
            pron in lower for pron in ("i am", "i'm", "im ", "feel ", "feeling", "myself", "mujhe", "main ")
        )
        return has_code_markers and not first_person

    def extract(self, user_message: str, history: tuple[ContextTurn, ...] = ()) -> list[EmotionalSignal]:
        text = (user_message or "").strip()
        lower = text.lower()
        if not text:
            return []

        signals: list[EmotionalSignal] = []

        for cue in _DISTRESS_CUES:
            if cue in lower:
                signals.append(
                    EmotionalSignal(
                        category=EmotionCategory.DISTRESS_CRISIS,
                        evidence_type="distress",
                        matched_cue=cue,
                        weight=1.0,
                    )
                )

        if self._is_pure_technical_context(lower):
            return signals

        negated_categories = {cat for phrase, cat in _NEGATED_EMOTION_MAP if phrase in lower}

        def _collect(cues: tuple[str, ...], cat: EmotionCategory, base_weight: float) -> None:
            if cat in negated_categories:
                return
            for cue in cues:
                if cue in lower:
                    # Avoid treating neutral "failed build" / "kill process" as user sadness
                    if cue in _TECHNICAL_WORDS_IGNORE_FALSE_POSITIVE and not any(
                        p in lower for p in ("i ", "my ", "feel", "feeling", "am ")
                    ):
                        continue
                    signals.append(
                        EmotionalSignal(
                            category=cat,
                            evidence_type="lexical_cue",
                            matched_cue=cue,
                            weight=base_weight,
                        )
                    )
                    break

        _collect(_SAD_CUES, EmotionCategory.SAD_DISAPPOINTED, 0.78)
        _collect(_FRUSTRATED_CUES, EmotionCategory.FRUSTRATED_ANNOYED, 0.76)
        _collect(_ANXIOUS_CUES, EmotionCategory.ANXIOUS_STRESSED, 0.76)
        _collect(_TIRED_CUES, EmotionCategory.TIRED_DRAINED, 0.74)
        if not lower.endswith("?"):
            _collect(_EXCITED_CUES, EmotionCategory.EXCITED_POSITIVE, 0.78)
        _collect(_CONFUSED_CUES, EmotionCategory.CONFUSED_OVERWHELMED, 0.72)
        _collect(_PLAYFUL_CUES, EmotionCategory.PLAYFUL_BANTER, 0.58)

        # Ambiguous punctuation-only emphasis (never standalone emotion by itself, and only when message has actual words)
        has_word_chars = bool(re.search(r"[A-Za-z\u0900-\u097f]", text))
        if has_word_chars and text.endswith("...") and not signals:
            signals.append(
                EmotionalSignal(
                    category=EmotionCategory.TIRED_DRAINED,
                    evidence_type="punctuation_emphasis",
                    matched_cue="trailing_ellipsis",
                    weight=0.35,
                )
            )
        if has_word_chars and len(re.findall(r"!", text)) >= 2 and not any(s.category == EmotionCategory.EXCITED_POSITIVE for s in signals):
            signals.append(
                EmotionalSignal(
                    category=EmotionCategory.FRUSTRATED_ANNOYED
                    if any(w in lower for w in ("broken", "bug", "why", "still"))
                    else EmotionCategory.EXCITED_POSITIVE,
                    evidence_type="punctuation_emphasis",
                    matched_cue="multiple_exclamation",
                    weight=0.40,
                )
            )

        # Look lightly at immediately preceding user turn only if current message is short follow-up
        if not signals and len(text.split()) <= 5 and history:
            prior_users = [t.content for t in history if t.role.lower() == "user" and t.content.strip()]
            if prior_users:
                prev_low = prior_users[-1].lower()
                for cue in _DISTRESS_CUES:
                    if cue in prev_low:
                        signals.append(
                            EmotionalSignal(
                                category=EmotionCategory.DISTRESS_CRISIS,
                                evidence_type="context_carryover",
                                matched_cue=cue,
                                weight=0.65,
                                from_context=True,
                            )
                        )
                        break

        return signals


class EmotionConfidenceManager:
    """Applies uncertainty thresholds so weak or mixed signals never get over-claimed."""

    @staticmethod
    def assess(
        signals: list[EmotionalSignal],
        *,
        user_message: str,
        corrected_emotion: EmotionCategory | None = None,
        correction_note: str | None = None,
    ) -> EmotionAnalysisResult:
        if corrected_emotion is not None:
            return EmotionAnalysisResult(
                primary_emotion=corrected_emotion,
                secondary_emotion=None,
                assessment_state=EmotionAssessmentState.USER_CORRECTED,
                confidence=0.95,
                signals=tuple(signals),
                is_distress=(corrected_emotion == EmotionCategory.DISTRESS_CRISIS),
                corrected_by_user=True,
                correction_note=correction_note,
                caution_note="Updated directly from explicit user correction.",
            )

        words = (user_message or "").strip().split()
        if not signals:
            if len(words) <= 2 and user_message.strip() in {"...", "hmm", "ok", "k"}:
                return EmotionAnalysisResult(
                    primary_emotion=EmotionCategory.NEUTRAL,
                    secondary_emotion=None,
                    assessment_state=EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                    confidence=0.85,
                    signals=(),
                    is_distress=False,
                    caution_note="Very brief message; avoid assuming any strong emotional state.",
                )
            return EmotionAnalysisResult(
                primary_emotion=EmotionCategory.NEUTRAL,
                secondary_emotion=None,
                assessment_state=EmotionAssessmentState.NEUTRAL,
                confidence=0.90,
                signals=(),
                is_distress=False,
                caution_note="No clear emotional cues detected; keep steady helpful tone.",
            )

        # Distress overrides any mixed secondary banter/laughter
        distress_sigs = [s for s in signals if s.category == EmotionCategory.DISTRESS_CRISIS]
        if distress_sigs:
            top_w = max(s.weight for s in distress_sigs)
            return EmotionAnalysisResult(
                primary_emotion=EmotionCategory.DISTRESS_CRISIS,
                secondary_emotion=None,
                assessment_state=EmotionAssessmentState.CLEAR_EMOTION,
                confidence=round(min(0.99, max(0.82, top_w)), 3),
                signals=tuple(signals),
                is_distress=True,
                caution_note="Distress/crisis cues present; apply compassionate safety posture without diagnosis.",
            )

        ranked = sorted(signals, key=lambda s: s.weight, reverse=True)
        primary = ranked[0]
        distinct_cats: list[EmotionCategory] = []
        for s in ranked:
            if s.category not in distinct_cats:
                distinct_cats.append(s.category)
        secondary = distinct_cats[1] if len(distinct_cats) > 1 else None

        if len(distinct_cats) >= 2 and ranked[1].weight >= 0.55:
            state = EmotionAssessmentState.MULTIPLE_SIGNALS
            conf = min(0.75, round((primary.weight + ranked[1].weight) / 2.2, 3))
            caution = "Multiple emotional cues detected; respond gently without asserting a single emotion label."
        elif primary.weight >= 0.72:
            state = EmotionAssessmentState.CLEAR_EMOTION
            conf = round(min(0.92, primary.weight), 3)
            caution = "Recognized clear textual emotional cues; respond thoughtfully without claiming personal feelings."
        elif primary.weight >= 0.50:
            state = EmotionAssessmentState.POSSIBLE_EMOTION
            conf = round(primary.weight, 3)
            caution = "Moderate/tentative cue; keep response supportive without assuming intensity."
        else:
            state = EmotionAssessmentState.UNCERTAIN
            conf = round(primary.weight, 3)
            caution = "Ambiguous or punctuation-only cue; avoid jumping to emotional conclusions."

        return EmotionAnalysisResult(
            primary_emotion=primary.category,
            secondary_emotion=secondary,
            assessment_state=state,
            confidence=conf,
            signals=tuple(signals),
            is_distress=False,
            caution_note=caution,
        )


class EmotionCorrectionHandler:
    """
    Detects inline user corrections of Yuzin's emotional assumption (e.g.
    "I'm not upset, I'm just tired", "Not mad, just kidding") and handles
    explicit manual corrections from diagnostics/API.
    """

    def detect_inline_correction(self, user_message: str) -> tuple[EmotionCategory | None, str | None]:
        low = (user_message or "").lower().strip()
        if not low:
            return None, None

        corrected_to: EmotionCategory | None = None
        has_explicit_negation = any(neg in low for neg, _ in _NEGATED_EMOTION_MAP) or any(
            phrase in low
            for phrase in ("i'm fine", "im fine", "actually i'm", "actually im", "just kidding", "chill,", "relax,")
        )
        if not has_explicit_negation:
            return None, None

        if any(tok in low for tok in ("just tired", "just exhausted", "just sleepy", "thaka", "thakan")):
            corrected_to = EmotionCategory.TIRED_DRAINED
        elif any(tok in low for tok in ("just kidding", "joking", "haha", "mazak")):
            corrected_to = EmotionCategory.PLAYFUL_BANTER
        elif any(tok in low for tok in ("just confused", "just asking", "just curious", "fine", "okay", "all good", "theek")):
            corrected_to = EmotionCategory.NEUTRAL
        else:
            corrected_to = EmotionCategory.NEUTRAL

        return corrected_to, f"User clarified emotional context inline -> {corrected_to.value}"


class EmotionalContextManager:
    """Tracks bounded per-conversation emotional context & explicit user corrections safely."""

    def __init__(self) -> None:
        self._manual_corrections: dict[tuple[str, str], tuple[EmotionCategory, str]] = {}

    def record_correction(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        corrected_emotion: EmotionCategory,
        note: str = "Explicit user emotion correction",
    ) -> None:
        self._manual_corrections[(owner_uid, conversation_id)] = (corrected_emotion, note)

    def consume_or_get(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
    ) -> tuple[EmotionCategory | None, str | None]:
        return self._manual_corrections.pop((owner_uid, conversation_id), (None, None))

    def clear_owner(self, owner_uid: str) -> int:
        keys = [k for k in self._manual_corrections if k[0] == owner_uid]
        for k in keys:
            del self._manual_corrections[k]
        return len(keys)


class ConversationToneAnalyzer:
    """Selects conversational tone from emotional result, confidence, and safety posture."""

    @staticmethod
    def select_tone(
        emotion: EmotionAnalysisResult,
        *,
        is_technical_or_factual: bool,
    ) -> ConversationTone:
        if emotion.is_distress:
            return ConversationTone.GROUNDED_SAFE
        if emotion.assessment_state in (
            EmotionAssessmentState.NEUTRAL,
            EmotionAssessmentState.INSUFFICIENT_CONTEXT,
            EmotionAssessmentState.UNCERTAIN,
        ):
            return ConversationTone.DIRECT_ANALYTICAL if is_technical_or_factual else ConversationTone.BALANCED_NATURAL

        if emotion.primary_emotion == EmotionCategory.FRUSTRATED_ANNOYED:
            return ConversationTone.CALM_DEESCALATING
        if emotion.primary_emotion in (
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.TIRED_DRAINED,
        ):
            return ConversationTone.WARM_SUPPORTIVE
        if emotion.primary_emotion == EmotionCategory.CONFUSED_OVERWHELMED:
            return ConversationTone.CONCISE_PRACTICAL
        if emotion.primary_emotion == EmotionCategory.PLAYFUL_BANTER and not is_technical_or_factual:
            return ConversationTone.PLAYFUL_CONVERSATIONAL
        if emotion.primary_emotion == EmotionCategory.EXCITED_POSITIVE:
            return ConversationTone.WARM_SUPPORTIVE if not is_technical_or_factual else ConversationTone.BALANCED_NATURAL
        return ConversationTone.BALANCED_NATURAL


class EmpathyResponseEngine:
    """Produces non-patronizing, non-clinical, non-conscious empathy guidance."""

    @staticmethod
    def build_empathy_directives(emotion: EmotionAnalysisResult) -> tuple[str, tuple[str, ...]]:
        if emotion.is_distress:
            return (
                "high_crisis_safe",
                (
                    "Distress safety active: respond warmly, calmly, and sincerely without humor, debate, or dismissive positivity.",
                    "Never diagnose conditions or pretend to have personal human emotions; encourage reaching out to trusted people or crisis lifelines (e.g., 988 in US, 112 / KIRAN 1800-599-0019 in India) when severe pain is expressed.",
                ),
            )
        if emotion.corrected_by_user:
            return (
                "light",
                (
                    "The user clarified how they feel—accept their framing smoothly without arguing or dwelling on the earlier misread.",
                ),
            )
        if emotion.assessment_state in (
            EmotionAssessmentState.NEUTRAL,
            EmotionAssessmentState.UNCERTAIN,
            EmotionAssessmentState.INSUFFICIENT_CONTEXT,
        ):
            return ("none", ())

        if emotion.primary_emotion == EmotionCategory.FRUSTRATED_ANNOYED:
            return (
                "moderate",
                (
                    "Acknowledge the annoyance briefly without lecturing, drop banter, and focus on the clearest next step.",
                ),
            )
        if emotion.primary_emotion in (
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.TIRED_DRAINED,
        ):
            return (
                "moderate",
                (
                    "Acknowledge the difficulty or fatigue with grounded warmth first; avoid overwhelming checklists or toxic positivity.",
                ),
            )
        if emotion.primary_emotion == EmotionCategory.CONFUSED_OVERWHELMED:
            return (
                "light",
                (
                    "Reassure briefly without condescension and offer one clear intuitive example before extra detail.",
                ),
            )
        if emotion.primary_emotion == EmotionCategory.EXCITED_POSITIVE:
            return (
                "light",
                (
                    "Celebrate warmly in a grounded way without claiming personal human emotions.",
                ),
            )
        return ("none", ())


class ResponseStyleAdapter:
    """Adapts pacing, humor permission, spoken conciseness, and tone directives."""

    def build_plan(
        self,
        *,
        emotion: EmotionAnalysisResult,
        is_technical_or_factual: bool,
        spoken_optimized: bool = False,
        concise_requested: bool = False,
    ) -> ResponseStylePlan:
        tone = ConversationToneAnalyzer.select_tone(
            emotion,
            is_technical_or_factual=is_technical_or_factual,
        )
        empathy_level, empathy_directives = EmpathyResponseEngine.build_empathy_directives(emotion)

        humor_allowed = (
            not emotion.is_distress
            and not is_technical_or_factual
            and emotion.primary_emotion
            not in (
                EmotionCategory.SAD_DISAPPOINTED,
                EmotionCategory.FRUSTRATED_ANNOYED,
                EmotionCategory.ANXIOUS_STRESSED,
                EmotionCategory.TIRED_DRAINED,
            )
        )
        debate_allowed = not emotion.is_distress and emotion.primary_emotion not in (
            EmotionCategory.SAD_DISAPPOINTED,
            EmotionCategory.ANXIOUS_STRESSED,
            EmotionCategory.TIRED_DRAINED,
        )

        if emotion.is_distress or emotion.primary_emotion in (
            EmotionCategory.CONFUSED_OVERWHELMED,
            EmotionCategory.TIRED_DRAINED,
        ):
            pacing = "gentle_step_by_step"
        elif spoken_optimized or concise_requested:
            pacing = "concise"
        else:
            pacing = "balanced"

        directives = list(empathy_directives)
        if spoken_optimized:
            directives.append(
                "Voice-output style: keep phrasing crisp, conversational, and free of markdown asterisks, URLs, or brackets."
            )

        max_sentences: int | None = None
        if spoken_optimized:
            max_sentences = 4
        elif concise_requested:
            max_sentences = 5

        return ResponseStylePlan(
            recommended_tone=tone,
            empathy_level=empathy_level,
            pacing=pacing,
            humor_allowed=humor_allowed,
            debate_allowed=debate_allowed,
            spoken_optimized=spoken_optimized,
            max_suggested_sentences=max_sentences,
            directives=tuple(directives),
        )


class EmotionContextAnalyzer:
    """High-level coordinator uniting extraction, correction handling, confidence assessment, and style."""

    def __init__(self, context_manager: EmotionalContextManager | None = None) -> None:
        self._extractor = EmotionalSignalExtractor()
        self._correction = EmotionCorrectionHandler()
        self._context_manager = context_manager or EmotionalContextManager()
        self._style_adapter = ResponseStyleAdapter()

    @property
    def context_manager(self) -> EmotionalContextManager:
        return self._context_manager

    def analyze(
        self,
        *,
        user_message: str,
        history: tuple[ContextTurn, ...] = (),
        owner_uid: str = "",
        conversation_id: str = "",
        is_technical_or_factual: bool = False,
        spoken_optimized: bool = False,
        concise_requested: bool = False,
    ) -> tuple[EmotionAnalysisResult, ResponseStylePlan]:
        manual_emotion, manual_note = (None, None)
        if owner_uid and conversation_id:
            manual_emotion, manual_note = self._context_manager.consume_or_get(
                owner_uid=owner_uid,
                conversation_id=conversation_id,
            )

        inline_emotion, inline_note = (None, None)
        if manual_emotion is None:
            inline_emotion, inline_note = self._correction.detect_inline_correction(user_message)

        signals = self._extractor.extract(user_message, history=history)
        corrected_cat = manual_emotion or inline_emotion
        correction_note = manual_note or inline_note
        emotion = EmotionConfidenceManager.assess(
            signals,
            user_message=user_message,
            corrected_emotion=corrected_cat,
            correction_note=correction_note,
        )
        style_plan = self._style_adapter.build_plan(
            emotion=emotion,
            is_technical_or_factual=is_technical_or_factual,
            spoken_optimized=spoken_optimized,
            concise_requested=concise_requested,
        )
        return emotion, style_plan
