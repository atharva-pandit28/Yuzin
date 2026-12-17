from __future__ import annotations

from dataclasses import dataclass, field
import re
from typing import Any

from app.schemas.contracts import ContextTurn


_SECRET_REDACTION_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"\bgsk_[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bsk-[A-Za-z0-9_-]{8,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{16,}\b"),
    re.compile(r"Bearer\s+[A-Za-z0-9._-]{12,}", re.IGNORECASE),
)

_SENSITIVE_METADATA_KEYS: frozenset[str] = frozenset(
    {
        "api_key",
        "authorization",
        "bearer",
        "secret",
        "password",
        "token",
        "id_token",
        "app_check_token",
        "private_key",
        "groq_api_key",
        "openai_api_key",
    }
)


def estimate_tokens(text: str) -> int:
    clean = text or ""
    if not clean.strip():
        return 0
    return max(1, (len(clean) + 3) // 4)


def sanitize_context_text(text: str, max_chars: int = 2400) -> str:
    cleaned = text or ""
    for pat in _SECRET_REDACTION_PATTERNS:
        cleaned = pat.sub("[REDACTED_SECRET]", cleaned)
    cleaned = cleaned.strip()
    if len(cleaned) > max_chars:
        return cleaned[: max(0, max_chars - 3)].rstrip() + "..."
    return cleaned


@dataclass(frozen=True)
class KnowledgePassageInput:
    doc_title: str
    content: str
    section: str = ""
    citation_id: str = ""
    relevance_score: float = 0.0


@dataclass(frozen=True)
class MemorySnippetInput:
    memory_id: str
    category: str
    content: str
    relevance_score: float = 0.0
    pinned: bool = False
    is_sensitive: bool = False


@dataclass(frozen=True)
class ConversationIntelInput:
    emotion_label: str = "neutral"
    recommended_tone: str = "warm_balanced"
    language: str = "English"
    active_topic: str | None = None
    clarification_needed: bool = False


@dataclass(frozen=True)
class AgentContinuityInput:
    active_task_summary: str | None = None
    pending_confirmation_summary: str | None = None
    completed_steps_count: int = 0


@dataclass(frozen=True)
class ContextContinuityBundle:
    system_instructions: str
    prioritized_memories: tuple[str, ...]
    grounded_knowledge: tuple[str, ...]
    knowledge_provenance: tuple[str, ...]
    conversation_summary: str
    recent_history: tuple[ContextTurn, ...]
    user_message: str
    estimated_total_tokens: int
    token_budget: int
    truncated_history_count: int
    omitted_memory_count: int
    omitted_knowledge_count: int
    redacted_private_fields: int

    def adapt_for_provider(self, provider_id: str) -> dict[str, Any]:
        """Produces provider-independent normalized message list usable across Gemini, Groq, OpenAI, or Local."""
        pid = (provider_id or "gemini").strip().lower()
        system_sections: list[str] = []
        if self.system_instructions:
            system_sections.append(self.system_instructions)
        if self.conversation_summary:
            system_sections.append(f"[Earlier Conversation Summary]\n{self.conversation_summary}")
        if self.prioritized_memories:
            system_sections.append("[Relevant Approved Memories]\n" + "\n".join(f"- {m}" for m in self.prioritized_memories))
        if self.grounded_knowledge:
            system_sections.append("[Grounded Knowledge Passages]\n" + "\n".join(self.grounded_knowledge))

        combined_system = "\n\n".join(system_sections).strip()
        messages: list[dict[str, str]] = []
        if combined_system:
            messages.append({"role": "system", "content": combined_system})
        for turn in self.recent_history:
            messages.append({"role": turn.role, "content": turn.content})
        messages.append({"role": "user", "content": self.user_message})

        return {
            "provider_id": pid,
            "system_instruction": combined_system,
            "messages": messages,
            "history_turns_count": len(self.recent_history),
            "memory_count": len(self.prioritized_memories),
            "knowledge_count": len(self.grounded_knowledge),
            "estimated_total_tokens": self.estimated_total_tokens,
            "token_budget": self.token_budget,
        }


class ProviderContextContinuityBuilder:
    """
    Phase 36 provider-independent context integration engine.
    Unifies Knowledge (Phase 32), Memory (Phase 33), Conversation/Emotion (Phase 34),
    and Agent state (Phase 35) into a bounded, prioritized, privacy-safe bundle without
    losing conversation continuity when switching or comparing providers.
    """

    def build(
        self,
        *,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn] = (),
        memories: tuple[MemorySnippetInput, ...] | list[MemorySnippetInput] = (),
        knowledge_passages: tuple[KnowledgePassageInput, ...] | list[KnowledgePassageInput] = (),
        conversation_intel: ConversationIntelInput | None = None,
        agent_continuity: AgentContinuityInput | None = None,
        base_persona_instructions: str = "You are Yuzin, a helpful, honest, emotionally considerate AI companion.",
        context_metadata: dict[str, str] | None = None,
        token_budget: int = 4_096,
    ) -> ContextContinuityBundle:
        redacted_count = 0
        safe_metadata_lines: list[str] = []
        for k, v in (context_metadata or {}).items():
            kl = k.strip().lower()
            if kl in _SENSITIVE_METADATA_KEYS or any(bad in kl for bad in ("secret", "token", "password", "key")):
                redacted_count += 1
                continue
            safe_val = sanitize_context_text(v, max_chars=160)
            if safe_val != v.strip():
                redacted_count += 1
            safe_metadata_lines.append(f"{k.strip()}: {safe_val}")

        safe_user_msg = sanitize_context_text(user_message, max_chars=4_000)
        if safe_user_msg != user_message.strip():
            redacted_count += 1

        sys_parts = [sanitize_context_text(base_persona_instructions, max_chars=1_200)]
        if conversation_intel is not None:
            sys_parts.append(
                f"Conversation calibration: language={conversation_intel.language}, "
                f"tone={conversation_intel.recommended_tone}, affect={conversation_intel.emotion_label}"
                + (f", topic={conversation_intel.active_topic}" if conversation_intel.active_topic else "")
                + "."
            )
        if agent_continuity is not None and agent_continuity.active_task_summary:
            agent_note = f"Agent orchestration status: {sanitize_context_text(agent_continuity.active_task_summary, 280)}"
            if agent_continuity.pending_confirmation_summary:
                agent_note += f" (Awaiting human confirmation: {sanitize_context_text(agent_continuity.pending_confirmation_summary, 200)})"
            sys_parts.append(agent_note)
        if safe_metadata_lines:
            sys_parts.append("Context hints: " + "; ".join(safe_metadata_lines))

        system_instructions = "\n".join(sys_parts)
        used_tokens = estimate_tokens(system_instructions) + estimate_tokens(safe_user_msg)
        remaining_tokens = max(0, token_budget - used_tokens)

        # 1. Allocate up to 25% of remaining budget to high-relevance memories (pinned first)
        mem_budget = int(remaining_tokens * 0.25)
        mem_used = 0
        kept_memories: list[str] = []
        omitted_memories = 0
        sorted_mems = sorted(
            memories,
            key=lambda m: (m.pinned, m.relevance_score),
            reverse=True,
        )
        for mem in sorted_mems:
            if mem.is_sensitive:
                redacted_count += 1
                omitted_memories += 1
                continue
            line = f"[{mem.category}] {sanitize_context_text(mem.content, 240)}"
            t = estimate_tokens(line) + 4
            if mem_used + t <= mem_budget:
                kept_memories.append(line)
                mem_used += t
            else:
                omitted_memories += 1
        remaining_tokens = max(0, remaining_tokens - mem_used)

        # 2. Allocate up to 35% of remaining budget to provenance-tagged Knowledge passages
        know_budget = int(remaining_tokens * 0.35)
        know_used = 0
        kept_knowledge: list[str] = []
        provenance: list[str] = []
        omitted_knowledge = 0
        sorted_know = sorted(knowledge_passages, key=lambda k: k.relevance_score, reverse=True)
        for kp in sorted_know:
            cite = kp.citation_id or kp.doc_title
            sec = f" > {kp.section}" if kp.section else ""
            formatted = f"[Source: {kp.doc_title}{sec}] {sanitize_context_text(kp.content, 500)}"
            t = estimate_tokens(formatted) + 6
            if know_used + t <= know_budget:
                kept_knowledge.append(formatted)
                provenance.append(f"{cite}:{kp.doc_title}")
                know_used += t
            else:
                omitted_knowledge += 1
        remaining_tokens = max(0, remaining_tokens - know_used)

        # 3. Preserve newest history turns and deterministically summarize overflow turns
        cleaned_history = [
            ContextTurn(
                role=t.role,
                content=sanitize_context_text(t.content, 2_000),
                timestamp_ms=t.timestamp_ms,
            )
            for t in history
            if t.content and t.content.strip()
        ]
        # Avoid duplicating final user turn if already appended
        if cleaned_history and cleaned_history[-1].role == "user" and cleaned_history[-1].content == safe_user_msg:
            cleaned_history = cleaned_history[:-1]

        kept_rev: list[ContextTurn] = []
        overflow_turns: list[ContextTurn] = []
        history_used = 0
        summary_reserve = min(140, max(48, remaining_tokens // 4)) if len(cleaned_history) > 4 else 0
        history_budget = max(0, remaining_tokens - summary_reserve)

        for turn in reversed(cleaned_history):
            t = estimate_tokens(turn.content) + 6
            if history_used + t <= history_budget and len(kept_rev) < 16:
                kept_rev.append(turn)
                history_used += t
            else:
                overflow_turns.append(turn)
        kept_history = tuple(reversed(kept_rev))
        overflow_turns.reverse()

        summary_text = ""
        if overflow_turns:
            summary_snippets = [
                f"{t.role}: {sanitize_context_text(t.content, 72)}"
                for t in overflow_turns[-4:]
            ]
            summary_text = f"({len(overflow_turns)} earlier turn(s) compressed) " + " | ".join(summary_snippets)
            summary_text = sanitize_context_text(summary_text, max_chars=max(120, summary_reserve * 4))

        total_tokens = (
            used_tokens
            + mem_used
            + know_used
            + history_used
            + estimate_tokens(summary_text)
        )

        return ContextContinuityBundle(
            system_instructions=system_instructions,
            prioritized_memories=tuple(kept_memories),
            grounded_knowledge=tuple(kept_knowledge),
            knowledge_provenance=tuple(provenance),
            conversation_summary=summary_text,
            recent_history=kept_history,
            user_message=safe_user_msg,
            estimated_total_tokens=total_tokens,
            token_budget=token_budget,
            truncated_history_count=len(overflow_turns),
            omitted_memory_count=omitted_memories,
            omitted_knowledge_count=omitted_knowledge,
            redacted_private_fields=redacted_count,
        )
