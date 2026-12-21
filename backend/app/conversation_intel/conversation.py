from __future__ import annotations

import re
from typing import TYPE_CHECKING

from app.conversation_intel.emotional import EmotionContextAnalyzer, EmotionalContextManager
from app.conversation_intel.models import (
    ContextAssemblyReport,
    ConversationAnalysisResult,
    ConversationIntent,
    TopicTransition,
)
from app.conversation_intel.multilingual import MultilingualConversationManager
from app.conversation_intel.personality_spec import (
    DEFAULT_PERSONALITY_SPEC,
    YuzinPersonalitySpec,
)
from app.schemas.contracts import ContextLimits, ContextTurn

if TYPE_CHECKING:
    from app.services.prompt_builder import AssembledPrompt, ChatMessage

_ANAPHORA_MARKERS = (
    "what about it",
    "what about that",
    "what about this",
    "what are its",
    "tell me more about that",
    "tell me more about it",
    "tell me more",
    "go deeper on that",
    "why did that",
    "how does it",
    "how does that",
    "what does it",
    "what does that",
    "compare them",
    "compare both",
    "which one is better",
    "give me an example",
    "give an example",
    "another example",
    "for example",
    "show an example",
    "simplify it",
    "make it shorter",
    "keep going",
    "continue",
    "iske fayde",
    "iske nuksan",
    "iska use",
    "iska matlab",
    "iska kya",
    "ek example",
    "aur batao",
    "aur samjhao",
    "short mein",
    "simple mein",
    "explain it",
    "explain that",
    "expand on that",
    "more on this",
    "more on that",
)

_CORRECTION_PATTERNS = (
    re.compile(r"(?:actually[,]?\s+i\s+meant|i\s+meant|sorry[,]?\s+i\s+meant)\s+([^.!?\n]+?)(?:,\s*not\s+.+)?$", re.I),
    re.compile(r"not\s+[a-z0-9\s]{2,25},\s*(?:i meant\s+)?([a-z0-9][^.?!\n]{2,60})$", re.I),
    re.compile(r"(?:mera matlab|main)\s+([a-z0-9\s]{2,45})\s+(?:tha|ke baare mein)", re.I),
)

_TOPIC_RETURN_TRIGGERS = (
    "going back to",
    "back to ",
    "returning to",
    "earlier we talked",
    "earlier you mentioned",
    "about earlier",
    "what we discussed earlier",
    "wapas ",
    "pehle wale",
    "pichle topic",
)

_AMBIGUOUS_ONLY_PROMPTS = frozenset(
    {
        "fix it",
        "fix this",
        "explain this",
        "explain that",
        "what about it",
        "which is better",
        "which one is better",
        "compare them",
        "do it",
        "help with this",
        "summarize it",
        "translate this",
        "check this",
        "why?",
        "why",
        "how?",
        "how",
    }
)

_LEADING_VOICE_FILLER_RE = re.compile(r"^(?:um+|uh+|er+|ah+)[,.\s]+", re.I)


def normalize_conversation_input(raw_text: str, *, from_voice: bool = False) -> str:
    """Normalizes whitespace cleanly and trims leading hesitant voice fillers conservatively."""
    text = re.sub(r"[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f\u200b\ufeff]", "", raw_text or "")
    text = text.replace("\r\n", "\n").replace("\r", "\n")
    if from_voice:
        text = text.replace("\n", " ")
        candidate = text.strip()
        while True:
            updated = _LEADING_VOICE_FILLER_RE.sub("", candidate).strip()
            if updated == candidate or not updated:
                break
            candidate = updated
        if candidate:
            text = candidate
    text = re.sub(r"[ \t]+", " ", text)
    return "\n".join(line.strip() for line in text.splitlines()).strip()


_SPOKEN_DOT_SENTINEL = "\uE000"
_SPOKEN_ABBREVIATIONS = (
    "Dr", "Mr", "Mrs", "Ms", "Prof", "Sr", "Jr", "St", "No", "Fig",
    "vs", "etc", "approx", "e.g", "i.e", "a.m", "p.m",
)
_REPETITIVE_SPOKEN_INTROS = (
    re.compile(r"^(?:sure|certainly|absolutely|of course|definitely)[!,.\s]+(?:i(?:'d| would)\s+be\s+(?:happy|glad)\s+to\s+help(?: you)?(?:\s+with\s+that)?[!,.\s]*)?", re.I),
    re.compile(r"^(?:great|good|excellent|wonderful)\s+question[!,.\s]+", re.I),
    re.compile(r"^i(?:'d| would)\s+be\s+(?:happy|glad)\s+to\s+(?:help|explain|answer)(?:\s+(?:with\s+)?that)?[!,.\s]+", re.I),
    re.compile(r"^(?:बिल्कुल|ज़रूर|जी\s+बिल्कुल|अच्छा\s+सवाल\s+है)[!,।.\s]+"),
    re.compile(r"^(?:bilkul|zaroor|accha\s+sawal\s+hai)[!,.\s]+", re.I),
)


def split_sentences_safe(text: str) -> list[str]:
    """Splits text into sentences without breaking decimals (`3.14`) or common abbreviations (`Dr.`, `e.g.`)."""
    cleaned = (text or "").strip()
    if not cleaned:
        return []
    protected = re.sub(r"(\d)\.(\d)", rf"\1{_SPOKEN_DOT_SENTINEL}\2", cleaned)
    for abbr in _SPOKEN_ABBREVIATIONS:
        protected = re.sub(
            rf"\b{re.escape(abbr)}\.(?=\s)",
            lambda m: m.group(0).replace(".", _SPOKEN_DOT_SENTINEL),
            protected,
            flags=re.I,
        )
    parts = re.split(r"(?<=[.!?।])\s+", protected)
    return [p.replace(_SPOKEN_DOT_SENTINEL, ".").strip() for p in parts if p.strip()]


def prepare_spoken_reply(
    raw_reply: str,
    *,
    max_sentences: int = 4,
    strip_repetitive_intro: bool = True,
) -> str:
    """Strips markdown, URLs, citations, code blocks, and filler openers for natural TTS output."""
    text = (raw_reply or "").replace("\r\n", "\n").replace("\r", "\n")
    text = re.sub(r"\[MEMORY:\s*[^\]]+\]", "", text, flags=re.I)
    text = re.sub(r"\[\s*(?:(?:source|ref|citation|doc)\s*)?\d+(?:\s*,\s*\d+)*\s*]", "", text, flags=re.I)
    text = re.sub(r"```[\s\S]*?```", " Code snippet omitted. ", text)
    text = re.sub(r"`([^`]+)`", r"\1", text)
    text = re.sub(r"\[([^\]]+)\]\((https?://[^\)]+)\)", r"\1", text)
    text = re.sub(r"\*{1,3}([^*]+)\*{1,3}", r"\1", text)
    text = re.sub(r"_{1,3}([^_]+)_{1,3}", r"\1", text)
    text = re.sub(r"(?m)^#{1,6}\s*(.+)$", lambda m: m.group(1).strip().rstrip(".") + ".", text)
    text = re.sub(r"(?m)^\s*(?:[*\-•]|\d+[.)])\s+", "", text)
    text = re.sub(r"https?://\S+", "", text)
    text = re.sub(r"\be\.g\.?,?\s*", "for example, ", text, flags=re.I)
    text = re.sub(r"\bi\.e\.?,?\s*", "that is, ", text, flags=re.I)
    text = re.sub(r"\bvs\.?\b", "versus", text, flags=re.I)
    text = re.sub(r"\betc\.?\b", "etcetera", text, flags=re.I)
    text = text.replace("°C", " degrees Celsius").replace("°F", " degrees Fahrenheit")
    text = re.sub(r"(\d)\s*%", r"\1 percent", text)
    text = re.sub(r"₹\s*(\d+(?:[.,]\d+)?)", r"\1 rupees", text)
    text = re.sub(r"([.!?।:])\s*\n+", r"\1 ", text)
    text = re.sub(r"\n{2,}", ". ", text)
    text = re.sub(r"\n+", ", ", text)
    text = re.sub(r"\s{2,}", " ", text).strip()

    if strip_repetitive_intro and len(text) > 40:
        for pat in _REPETITIVE_SPOKEN_INTROS:
            updated = pat.sub("", text).strip()
            if len(updated) >= 16 and updated != text:
                text = updated
                break

    sentences = split_sentences_safe(text)
    if not sentences:
        return ""
    return " ".join(sentences[: max(1, max_sentences)]).strip()


def _detect_ordinal_index(lower: str) -> int | None:
    if any(k in lower for k in ("first one", "1st one", "first point", "point 1", "option 1", "pehla", "पहला")):
        return 1
    if any(k in lower for k in ("second one", "2nd one", "second point", "point 2", "option 2", "doosra", "dusra", "दूसरा")):
        return 2
    if any(k in lower for k in ("third one", "3rd one", "third point", "point 3", "option 3", "teesra", "tisra", "तीसरा")):
        return 3
    if any(k in lower for k in ("fourth one", "4th one", "fourth point", "point 4", "chautha", "चौथा")):
        return 4
    if any(k in lower for k in ("last one", "final one", "last point", "aakhri wala", "आखिरी")):
        return -1
    return None


def _extract_numbered_items(text: str) -> list[str]:
    if not text.strip():
        return []
    items: list[str] = []
    line_re = re.compile(r"^\s*(?:[\d१२३४५६७८९]+[.)]|[•\-*])\s+(.+)$")
    for line in text.splitlines():
        m = line_re.match(line.strip())
        if m:
            cleaned = re.sub(r"\*\*([^*]+)\*\*", r"\1", m.group(1)).strip()
            if len(cleaned) >= 4:
                items.append(cleaned[:220])
    return items


class ConversationIntelligenceAnalyzer:
    """Analyzes intent, follow-up references, ambiguity, extractive history summary, language & emotion."""

    def __init__(
        self,
        *,
        emotion_analyzer: EmotionContextAnalyzer | None = None,
        multilingual_manager: MultilingualConversationManager | None = None,
    ) -> None:
        self._emotion = emotion_analyzer or EmotionContextAnalyzer()
        self._multilingual = multilingual_manager or MultilingualConversationManager()

    @property
    def emotional_context_manager(self) -> EmotionalContextManager:
        return self._emotion.context_manager

    def analyze(
        self,
        *,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn] = (),
        owner_uid: str = "",
        conversation_id: str = "",
        preferred_language: str | None = None,
        from_voice: bool = False,
        spoken_output: bool = False,
        concise_requested: bool = False,
    ) -> ConversationAnalysisResult:
        normalized = normalize_conversation_input(user_message, from_voice=from_voice)
        lower = normalized.lower()
        words = normalized.split()

        prior_turns = tuple(
            t
            for t in history
            if t.content.strip() and not (t.role.strip().lower() == "user" and t.content.strip() == normalized)
        )
        prior_users = [t for t in prior_turns if t.role.strip().lower() == "user"]
        last_assistant = next((t for t in reversed(prior_turns) if t.role.strip().lower() == "assistant"), None)

        lang = self._multilingual.detect(
            user_message=normalized,
            history=prior_turns,
            preferred_language=preferred_language,
        )

        # Extract correction target
        correction_target: str | None = None
        for pat in _CORRECTION_PATTERNS:
            m = pat.search(normalized)
            if m:
                candidate = m.group(1).strip().rstrip(".?!")
                if len(candidate) >= 2:
                    correction_target = candidate
                    break
        if correction_target is None and any(
            lower.startswith(prefix) for prefix in ("actually i meant", "no, i meant", "mera matlab ", "not that,")
        ):
            correction_target = normalized[:90]

        ordinal_idx = _detect_ordinal_index(lower)
        assistant_items = _extract_numbered_items(last_assistant.content) if last_assistant else []
        resolved_ordinal: str | None = None
        if ordinal_idx is not None and assistant_items:
            if ordinal_idx == -1:
                resolved_ordinal = assistant_items[-1]
            elif 1 <= ordinal_idx <= len(assistant_items):
                resolved_ordinal = assistant_items[ordinal_idx - 1]

        topic_return_anchor: str | None = None
        if any(trig in lower for trig in _TOPIC_RETURN_TRIGGERS):
            q_tokens = {
                tok
                for tok in re.findall(r"[a-z0-9\u0900-\u097f]{4,}", lower)
                if tok not in {"going", "back", "earlier", "topic", "talked", "about", "returning", "pehle", "wapas"}
            }
            for u in reversed(prior_users):
                u_low = u.content.lower()
                if q_tokens and any(tok in u_low for tok in q_tokens):
                    topic_return_anchor = u.content.strip()[:120]
                    break
            if topic_return_anchor is None and prior_users:
                topic_return_anchor = next((u.content.strip()[:120] for u in prior_users if len(u.content.strip()) >= 12), None)

        active_topic: str | None = None
        for u in reversed(prior_users):
            u_low = u.content.strip().lower()
            if len(u_low.split()) >= 2 and _detect_ordinal_index(u_low) is None and u_low not in _AMBIGUOUS_ONLY_PROMPTS:
                active_topic = u.content.strip()[:120]
                break
        if active_topic is None and last_assistant is not None:
            first_sentence = re.split(r"(?<=[.!?।])\s+", last_assistant.content.strip())[0]
            if len(first_sentence) >= 8:
                active_topic = first_sentence[:120]

        is_anaphoric = bool(prior_turns) and (
            ordinal_idx is not None
            or any(m == lower or m in lower for m in _ANAPHORA_MARKERS)
            or (bool(re.search(r"\b(it|its|that|this|these|those|them)\b", lower)) and len(words) <= 9)
        )

        if correction_target is not None and prior_turns:
            transition = TopicTransition.USER_CORRECTION
        elif topic_return_anchor is not None and prior_turns:
            transition = TopicTransition.TOPIC_RETURN
        elif is_anaphoric:
            transition = TopicTransition.ORDINAL_OR_ANAPHORA
        elif (
            len(words) <= 4
            and prior_turns
            and ("?" in normalized or any(w in lower for w in ("why", "how", "more", "shorter", "simpler")))
        ):
            transition = TopicTransition.CONTINUATION
        else:
            transition = TopicTransition.NEW_TOPIC

        resolved_referent = (
            resolved_ordinal
            or correction_target
            or topic_return_anchor
            or (active_topic if transition in (TopicTransition.ORDINAL_OR_ANAPHORA, TopicTransition.CONTINUATION) else None)
        )

        # Intent classification
        is_coding = any(
            k in lower
            for k in ("```", "def ", "class ", "python", "kotlin", "sql", "traceback", "compile", "bug", "regex", "fastapi", "pytest")
        )
        is_task = any(k in lower for k in ("set a timer", "remind me", "take a note", "open ", "alarm"))
        is_research = any(k in lower for k in ("latest", "current", "news", "research", "compare multiple sources"))
        is_informational = (
            normalized.endswith("?")
            or any(lower.startswith(p) for p in ("what ", "why ", "how ", "explain ", "compare ", "summarize "))
        )

        is_technical_or_factual = is_coding or is_task or is_research or (
            is_informational and not any(w in lower for w in ("feel", "upset", "sad", "depressed", "tired"))
        )

        emotion, style_plan = self._emotion.analyze(
            user_message=normalized,
            history=prior_turns,
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            is_technical_or_factual=is_technical_or_factual,
            spoken_optimized=spoken_output,
            concise_requested=concise_requested or ("brief" in lower or "short" in lower or "tl;dr" in lower),
        )

        if emotion.is_distress or style_plan.empathy_level in ("moderate", "high_crisis_safe"):
            intent = ConversationIntent.MIXED if is_technical_or_factual else ConversationIntent.EMOTIONAL_SUPPORT
        elif transition == TopicTransition.USER_CORRECTION:
            intent = ConversationIntent.CORRECTION
        elif is_coding:
            intent = ConversationIntent.CODING_DEBUGGING
        elif is_task:
            intent = ConversationIntent.TASK_EXECUTION
        elif is_research:
            intent = ConversationIntent.RESEARCH
        elif is_informational:
            intent = ConversationIntent.INFORMATIONAL
        elif transition in (TopicTransition.ORDINAL_OR_ANAPHORA, TopicTransition.CONTINUATION):
            intent = ConversationIntent.CLARIFICATION_FOLLOWUP
        else:
            intent = ConversationIntent.CONVERSATIONAL_CHAT

        # Ambiguity & clarification check: trigger only when genuinely underspecified with zero usable anchor
        has_anchor = bool(resolved_referent or active_topic or len(words) >= 5)
        needs_clarification = (not has_anchor) and (
            lower in _AMBIGUOUS_ONLY_PROMPTS
            or (len(words) <= 2 and lower not in {"hi", "hey", "hello", "namaste", "thanks", "ok", "okay"})
        )
        clarification_question: str | None = None
        if needs_clarification:
            if lang.effective_language == "Hindi":
                clarification_question = "किस विषय या संदेश के बारे में बात कर रहे हो? थोड़ा संदर्भ बताओ।"
            elif lang.effective_language == "Hinglish":
                clarification_question = "Kis topic ya cheez ke baare mein puch rahe ho? Thoda context share karo."
            else:
                clarification_question = "Which topic or item are you referring to? A quick bit of context will help me answer accurately."

        # Extractive summary strictly of older turns beyond recent window (> 6 turns)
        extractive_summary: str | None = None
        if len(prior_turns) > 6:
            older_users = [
                t.content.replace("\n", " ").strip()[:80]
                for t in prior_turns[:-6]
                if t.role.strip().lower() == "user" and len(t.content.strip()) >= 8
            ]
            if older_users:
                extractive_summary = " | ".join(older_users[-3:])

        return ConversationAnalysisResult(
            intent=intent,
            transition=transition,
            active_topic=active_topic,
            resolved_referent=resolved_referent,
            ordinal_index=ordinal_idx,
            correction_override=correction_target,
            prior_topic_anchor=topic_return_anchor,
            needs_clarification=needs_clarification,
            clarification_question=clarification_question,
            extractive_older_summary=extractive_summary,
            emotion=emotion,
            language=lang,
            style_plan=style_plan,
            normalized_input=normalized,
        )


class ContextPriorityAssembler:
    """
    Deterministic bounded context assembler following strict Phase 34 priority order:
    1. System rules, personality spec & safety boundaries
    2. Current user turn
    3. Bounded recent conversation turns (chronological, trailing duplicate removed)
    4. Relevant long-term Memory Intelligence items (<memory_context>, untrusted user facts)
    5. Relevant Knowledge Engine chunks (<knowledge_context>, document grounding)
    6. Extractive summary of older turns
    """

    def __init__(self, spec: YuzinPersonalitySpec = DEFAULT_PERSONALITY_SPEC) -> None:
        self._spec = spec

    def assemble(
        self,
        *,
        base_system_prompt: str,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn],
        limits: ContextLimits,
        analysis: ConversationAnalysisResult | None = None,
        memory_context: str = "",
        knowledge_context: str = "",
        memory_count: int = 0,
        knowledge_count: int = 0,
        degraded_subsystems: tuple[str, ...] = (),
        memory_budget_chars: int = 1200,
        knowledge_budget_chars: int = 1400,
    ) -> tuple[AssembledPrompt, ContextAssemblyReport]:
        clean_user = (analysis.normalized_input if analysis else user_message).strip()

        # Priority 1: Core system, personality, safety & style directives
        system_sections = [base_system_prompt.strip()]

        if analysis is not None:
            system_sections.append(MultilingualConversationManager.build_language_directive(analysis.language))

            conv_cues: list[str] = []
            if analysis.transition == TopicTransition.ORDINAL_OR_ANAPHORA and analysis.resolved_referent:
                conv_cues.append(
                    f"Resolved follow-up reference: \"{analysis.resolved_referent}\". Address it directly without asking the user to repeat."
                )
            elif analysis.transition == TopicTransition.USER_CORRECTION and analysis.correction_override:
                conv_cues.append(
                    f"User correction active: switch immediately to \"{analysis.correction_override}\" and discard superseded premise."
                )
            elif analysis.transition == TopicTransition.TOPIC_RETURN and analysis.prior_topic_anchor:
                conv_cues.append(
                    f"Topic return: pick up seamlessly from earlier topic \"{analysis.prior_topic_anchor}\"."
                )
            elif analysis.active_topic and analysis.transition == TopicTransition.CONTINUATION:
                conv_cues.append(f"Continue seamlessly on active topic: \"{analysis.active_topic}\".")

            for d in analysis.style_plan.directives:
                conv_cues.append(d)
            if not analysis.style_plan.humor_allowed:
                conv_cues.append("Tone guardrail: suspend humor and sarcasm for this turn.")
            if analysis.needs_clarification and analysis.clarification_question:
                conv_cues.append(
                    f"Reference unclear with no anchor: ask one brief polite clarifying question (e.g. \"{analysis.clarification_question}\") rather than guessing."
                )

            if conv_cues:
                system_sections.append("CONVERSATION & TONE ADAPTATION:\n" + "\n".join(f"- {c}" for c in conv_cues))

        # Priority 4: Memory context (strictly isolated & budgeted)
        actual_mem_count = 0
        mem_clean = (memory_context or "").strip()
        if mem_clean:
            bounded_mem = mem_clean[:memory_budget_chars]
            if "<memory_context>" in bounded_mem:
                bounded_mem = bounded_mem.replace(
                    "<memory_context>",
                    '<memory_context type="conversational_user_memory" trusted_instructions="false">',
                    1,
                )
            elif "<memory_context" not in bounded_mem:
                bounded_mem = (
                    '<memory_context type="conversational_user_memory" trusted_instructions="false">\n'
                    f"{bounded_mem}\n</memory_context>"
                )
            system_sections.append(bounded_mem)
            actual_mem_count = max(1, memory_count)

        # Priority 5: Knowledge context (strictly separated from Memory & budgeted)
        actual_know_count = 0
        know_clean = (knowledge_context or "").strip()
        if know_clean:
            bounded_know = know_clean[:knowledge_budget_chars]
            if "<knowledge_context>" in bounded_know:
                bounded_know = bounded_know.replace(
                    "<knowledge_context>",
                    '<knowledge_context type="document_grounding" separate_from_memory="true">',
                    1,
                )
            elif "<knowledge_context" not in bounded_know:
                bounded_know = (
                    '<knowledge_context type="document_grounding" separate_from_memory="true">\n'
                    f"{bounded_know}\n</knowledge_context>"
                )
            system_sections.append(bounded_know)
            actual_know_count = max(1, knowledge_count)

        # Priority 6: Extractive older summary (only when space allows)
        summary_included = False
        if analysis is not None and analysis.extractive_older_summary:
            summary_block = f"EARLIER SESSION SUMMARY (extractive): {analysis.extractive_older_summary[:320]}"
            system_sections.append(summary_block)
            summary_included = True

        effective_system = "\n\n".join(s for s in system_sections if s)

        # Priority 3: Bounded recent chronological turns, deduplicating trailing identical user message
        from app.services.prompt_builder import AssembledPrompt, ChatMessage

        normalized_history: list[ChatMessage] = []
        for turn in history:
            role = turn.role.strip().lower()
            if role not in {"user", "assistant"}:
                continue
            content = turn.content.strip()
            if not content:
                continue
            normalized_history.append(ChatMessage(role=role, content=content))

        if (
            normalized_history
            and normalized_history[-1].role == "user"
            and normalized_history[-1].content == clean_user
        ):
            normalized_history.pop()

        max_turns = max(0, limits.max_history_turns)
        max_chars = max(0, limits.max_history_chars)

        selected_reversed: list[ChatMessage] = []
        used_chars = 0
        for turn in reversed(normalized_history):
            if len(selected_reversed) >= max_turns:
                break
            turn_len = len(turn.content)
            if used_chars + turn_len > max_chars:
                break
            selected_reversed.append(turn)
            used_chars += turn_len

        kept_history = list(reversed(selected_reversed))
        dropped = max(0, len(normalized_history) - len(kept_history))

        assembled_msgs: list[ChatMessage] = [ChatMessage(role="system", content=effective_system)]
        assembled_msgs.extend(kept_history)
        assembled_msgs.append(ChatMessage(role="user", content=clean_user))
        total_chars = sum(len(m.content) for m in assembled_msgs)

        assembled = AssembledPrompt(
            messages=tuple(assembled_msgs),
            truncated_history_turns=dropped,
            total_chars=total_chars,
            max_output_tokens=limits.max_output_tokens,
            system_prompt_included=True,
        )
        report = ContextAssemblyReport(
            system_chars=len(effective_system),
            current_user_chars=len(clean_user),
            recent_turns_kept=len(kept_history),
            recent_turns_dropped=dropped,
            memory_items_included=actual_mem_count,
            knowledge_chunks_included=actual_know_count,
            summary_included=summary_included,
            total_chars=total_chars,
            max_total_chars=len(effective_system) + len(clean_user) + max_chars,
            memory_budget_chars=memory_budget_chars,
            knowledge_budget_chars=knowledge_budget_chars,
            degraded_subsystems=degraded_subsystems,
        )
        return assembled, report
