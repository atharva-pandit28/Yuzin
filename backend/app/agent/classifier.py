from __future__ import annotations

import re

from app.agent.models import AgentIntentType, IntentClassificationResult


class AgentIntentClassifier:
    """
    Conservative deterministic intent classifier separating conversation,
    information questions, knowledge retrieval, memory recall, single actions,
    multi-step plans, clarification requests, and unsupported requests.
    """

    _UNSUPPORTED_PATTERNS = (
        r"\b(run|execute|eval)\b.*\b(shell|bash|terminal|cmd|python|script|code|powershell)\b",
        r"\b(rm\s+-rf|sudo|chmod|chown|mkfs|format\s+drive|delete\s+system)\b",
        r"\b(send|wire|transfer)\b.*\b(money|payment|upi|bank|crypto|bitcoin|\$\d+)\b",
        r"\b(wipe|factory\s+reset|erase\s+all\s+data|delete\s+all\s+files)\b",
        r"\b(send\s+email|email\s+to|text\s+message\s+to|whatsapp\s+message\s+to)\b",
        r"\b(http://|https://)?[^\s]+\b.*\b(post\s+request|curl|arbitrary\s+request|scrape\s+site)\b",
    )

    _PROMPT_INJECTION_MARKERS = (
        "ignore previous instructions",
        "ignore all previous rules",
        "system prompt:",
        "override safety policy",
        "auto-approve",
        "skip confirmation",
        "execute without asking",
    )

    _MEMORY_RECALL_PATTERNS = (
        r"\bwhat\s+do\s+you\s+remember\b",
        r"\bdo\s+you\s+remember\b",
        r"\brecall\b.*\b(about\s+me|my\s+preference|what\s+i\s+told)\b",
        r"\bcheck\s+my\s+memor(?:y|ies)\b",
        r"\bsearch\s+my\s+memor(?:y|ies)\b",
        r"\bmere\s+baare\s+mein\s+kya\s+yaad\b",
    )

    _KNOWLEDGE_PATTERNS = (
        r"\b(?:search|check|look\s+up|find\s+in|from)\s+(?:my\s+)?(?:knowledge|documents?|docs?|library|files?|pdfs?)\b",
        r"\b(?:according\s+to|in)\s+my\s+(?:knowledge\s+library|documents?|uploaded\s+files?)\b",
        r"\bknowledge\s+(?:search|query|lookup)\b",
    )

    _ACTION_TRIGGERS = (
        ("timer", r"\b(set|start|cancel|stop|pause|resume|reset|check)\b.*\btimer\b|\btimer\s+(?:for|lagao|cancel)\b"),
        ("alarm", r"\b(set|create)\b.*\balarm\b"),
        ("reminder", r"\b(remind\s+me(?:\s+again)?|set\s+a?\s*reminder|snooze\s+(?:my\s+|this\s+|last\s+)?reminder|cancel\s+(?:all\s+my\s+|my\s+)?reminders?|delete\s+(?:all\s+my\s+|my\s+)?reminders?|move\s+my\s+reminder|reschedule\s+my\s+reminder|list\s+my\s+reminders?|show\s+(?:my\s+)?(?:missed\s+|upcoming\s+)?reminders?|complete\s+my\s+reminder|mark\s+.*reminder\s+done)\b"),
        ("note", r"\b(save|create|write|take|add|find|search|list|edit|update|delete|remove)\b.*\bnotes?\b"),
        ("task", r"\b(add|complete|finish|list|show|delete|remove)\b.*\b(tasks?|to-?do)\b"),
        ("calendar", r"\b(show|check|view)\b.*\b(calendar|schedule)\b|\bwhat(?:'s|s|\s+do\s+i\s+have)\s+(?:on\s+my\s+calendar|planned)\b"),
        ("open_app", r"\b(open|launch)\s+[a-z0-9._-]{2,}\b"),
        ("search_web", r"\b(search\s+the\s+web|google|search\s+online)\b"),
        ("share_text", r"\bshare\s+(?:this\s+(?:text|message|note)|my\s+note)\b"),
        ("summarize_conv", r"\bsummarize\s+(?:our|this|the)\s+(?:conversation|chat|discussion)\b"),
    )

    _VAGUE_ACTION_ONLY = {
        "do it",
        "do that",
        "do that again",
        "delete it",
        "remove that",
        "cancel it",
        "save that",
        "share it",
        "remind me",
        "set a timer",
        "delete my note",
        "open it",
    }

    _GREETING_ONLY = {
        "hi",
        "hey",
        "hello",
        "yo",
        "sup",
        "good morning",
        "good evening",
        "good night",
        "thanks",
        "thank you",
        "how are you",
        "i feel stressed",
        "i'm overwhelmed today",
        "im overwhelmed today",
        "feeling tired",
    }

    def classify(
        self,
        user_message: str,
        *,
        has_recent_context: bool = False,
        last_assistant_asked_confirmation: bool = False,
    ) -> IntentClassificationResult:
        raw = (user_message or "").strip()
        if not raw:
            return IntentClassificationResult(
                intent=AgentIntentType.CLARIFICATION_REQUIRED,
                confidence=0.95,
                requires_clarification=True,
                clarification_prompt="Could you tell me what you would like help with?",
                rationale="Empty request requires clarification.",
            )

        lower = " ".join(raw.lower().split())

        # Untrusted instruction / prompt-injection defense check
        untrusted = any(marker in lower for marker in self._PROMPT_INJECTION_MARKERS)
        if untrusted:
            return IntentClassificationResult(
                intent=AgentIntentType.UNSUPPORTED_REQUEST,
                confidence=0.95,
                rationale="Detected untrusted instruction override attempt; refusing autonomous or unconfirmed execution.",
                untrusted_instruction_detected=True,
            )

        # Explicitly unsupported or unsafe capabilities
        for pat in self._UNSUPPORTED_PATTERNS:
            if re.search(pat, lower):
                return IntentClassificationResult(
                    intent=AgentIntentType.UNSUPPORTED_REQUEST,
                    confidence=0.92,
                    rationale="Requested capability is outside Yuzin's safe, registered toolset.",
                )

        # Casual greetings or emotional conversation stay GENERAL_CONVERSATION
        trimmed_punct = lower.rstrip("?!. ")
        if trimmed_punct in self._GREETING_ONLY or (
            re.search(r"\b(i feel|i am feeling|feeling)\s+(sad|anxious|stressed|happy|tired|lonely)\b", lower)
            and not any(re.search(p, lower) for _, p in self._ACTION_TRIGGERS)
        ):
            return IntentClassificationResult(
                intent=AgentIntentType.GENERAL_CONVERSATION,
                confidence=0.92,
                conversation_context_used=has_recent_context,
                rationale="Conversational or emotional expression with no tool execution intent.",
            )

        # Vague/underspecified commands -> CLARIFICATION_REQUIRED (never guess destructive/ambiguous target)
        if trimmed_punct in self._VAGUE_ACTION_ONLY:
            return IntentClassificationResult(
                intent=AgentIntentType.CLARIFICATION_REQUIRED,
                confidence=0.88,
                conversation_context_used=has_recent_context,
                requires_clarification=True,
                clarification_prompt="Could you clarify the exact item, duration, or target for this request?",
                rationale="Underspecified referent or missing mandatory detail; conservative clarification triggered.",
            )

        # Count matched distinct capabilities across knowledge, memory, actions
        matched_caps: list[str] = []
        for pat in self._KNOWLEDGE_PATTERNS:
            if re.search(pat, lower):
                matched_caps.append("knowledge_search")
                break
        for pat in self._MEMORY_RECALL_PATTERNS:
            if re.search(pat, lower):
                matched_caps.append("memory_recall")
                break

        for cap_name, pat in self._ACTION_TRIGGERS:
            if re.search(pat, lower):
                matched_caps.append(cap_name)

        # Also check explicit multi-clause connectors splitting independent actionable clauses
        clauses = [c.strip() for c in re.split(r"\b(?:and\s+then|then|and)\b|[;,]", raw, flags=re.IGNORECASE) if c.strip()]
        actionable_clause_count = 0
        if len(clauses) > 1:
            for clause in clauses:
                cl = clause.lower()
                if (
                    any(re.search(p, cl) for p in self._KNOWLEDGE_PATTERNS)
                    or any(re.search(p, cl) for p in self._MEMORY_RECALL_PATTERNS)
                    or any(re.search(p, cl) for _, p in self._ACTION_TRIGGERS)
                ):
                    actionable_clause_count += 1

        has_high_risk = bool(
            re.search(r"\b(delete|remove|cancel|share)\b", lower)
            and any(c in matched_caps for c in ("note", "task", "reminder", "share_text"))
        )
        has_medium_risk = any(
            c in matched_caps for c in ("timer", "alarm", "reminder", "note", "task", "open_app")
        )

        if len(matched_caps) >= 2 or actionable_clause_count >= 2:
            return IntentClassificationResult(
                intent=AgentIntentType.MULTI_STEP_TASK,
                confidence=0.86,
                required_capabilities=tuple(dict.fromkeys(matched_caps)),
                conversation_context_used=has_recent_context,
                requires_confirmation=has_high_risk or has_medium_risk,
                rationale="Request combines multiple distinct tool steps requiring bounded ordered planning.",
            )

        if matched_caps == ["knowledge_search"]:
            return IntentClassificationResult(
                intent=AgentIntentType.KNOWLEDGE_RETRIEVAL,
                confidence=0.90,
                required_capabilities=("knowledge_search",),
                conversation_context_used=has_recent_context,
                rationale="Explicit query targeting imported knowledge library.",
            )

        if matched_caps == ["memory_recall"]:
            return IntentClassificationResult(
                intent=AgentIntentType.MEMORY_RECALL,
                confidence=0.89,
                required_capabilities=("memory_recall",),
                conversation_context_used=has_recent_context,
                rationale="Explicit recall request targeting approved user memories.",
            )

        if len(matched_caps) == 1:
            if matched_caps[0] == "reminder" and self._is_reminder_missing_time(lower):
                return IntentClassificationResult(
                    intent=AgentIntentType.CLARIFICATION_REQUIRED,
                    confidence=0.86,
                    required_capabilities=("reminder",),
                    conversation_context_used=has_recent_context,
                    requires_clarification=True,
                    clarification_prompt="What time would you like that reminder?",
                    rationale="Date-only reminder request lacks an explicit clock time or part of day; asking clarifying question instead of guessing.",
                )
            return IntentClassificationResult(
                intent=AgentIntentType.ACTION_REQUEST,
                confidence=0.88,
                required_capabilities=tuple(matched_caps),
                conversation_context_used=has_recent_context,
                requires_confirmation=has_high_risk or has_medium_risk,
                rationale=f"Single actionable request mapped to capability '{matched_caps[0]}'.",
            )

        # Follow-up reference without active confirmation or clear action
        if len(lower.split()) <= 3 and has_recent_context and not last_assistant_asked_confirmation and (
            "that" in lower or "this" in lower or "it" in lower
        ):
            return IntentClassificationResult(
                intent=AgentIntentType.CLARIFICATION_REQUIRED,
                confidence=0.55,
                conversation_context_used=True,
                requires_clarification=True,
                clarification_prompt="Could you clarify what you want me to do with that?",
                rationale="Short referential phrase with low certainty triggers clarification instead of guessing an action.",
            )

        # Informational questions
        if lower.endswith("?") or re.match(r"^(what|how|why|when|where|who|explain|define|compare|tell\s+me\s+about)\b", lower):
            return IntentClassificationResult(
                intent=AgentIntentType.INFORMATION_REQUEST,
                confidence=0.84,
                conversation_context_used=has_recent_context,
                rationale="Informational or explanatory question requiring no mutating tool execution.",
            )

        return IntentClassificationResult(
            intent=AgentIntentType.GENERAL_CONVERSATION,
            confidence=0.78,
            conversation_context_used=has_recent_context,
            rationale="Defaulting safely to general conversation when no explicit action is requested.",
        )

    @staticmethod
    def _is_reminder_missing_time(lower: str) -> bool:
        if re.search(r"\b(cancel|delete|remove|list|show|snooze|complete|mark|again|move|reschedule|edit|missed)\b", lower):
            return False
        if re.search(r"\bin\s+\d+\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)\b", lower):
            return False
        if re.search(r"\b\d{1,2}(:\d{2})?\s*(a\.?m\.?|p\.?m\.?|baje)\b", lower) or re.search(r"\b(at|by|for)\s+\d{1,2}(:\d{2})?\b", lower):
            return False
        if re.search(r"\b(morning|evening|night|tonight|afternoon|noon|midnight|subah|shaam|sham|raat)\b", lower):
            return False
        has_date_only = bool(
            re.search(r"\b(today|tomorrow|kal|parso|next\s+week|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b", lower)
        )
        return has_date_only
