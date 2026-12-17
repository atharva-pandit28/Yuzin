from __future__ import annotations

from dataclasses import dataclass
from typing import Iterable

from app.conversation_intel.personality_spec import DEFAULT_PERSONALITY_SPEC, YuzinPersonalitySpec
from app.schemas.contracts import ContextLimits, ContextTurn

DEFAULT_YUZIN_SYSTEM_PROMPT = (
    "You are Yuzin, a clear, accurate, and thoughtful AI assistant. "
    "Respond directly and helpfully based on the conversation provided. "
    "Do not claim access to personal memories, Knowledge Studio documents, files, web search, "
    "or external tools unless verified context from those systems is explicitly included."
)


@dataclass(frozen=True)
class ChatMessage:
    role: str
    content: str

    def to_openai_dict(self) -> dict[str, str]:
        return {"role": self.role, "content": self.content}


@dataclass(frozen=True)
class AssembledPrompt:
    messages: tuple[ChatMessage, ...]
    truncated_history_turns: int
    total_chars: int
    max_output_tokens: int
    system_prompt_included: bool = True

    def to_openai_messages(self) -> list[dict[str, str]]:
        return [msg.to_openai_dict() for msg in self.messages]


class DefaultPromptBuilder:
    """
    Provider-independent conversation prompt/context assembly boundary.
    Guarantees:
    - System instructions are server-controlled (never client-supplied or overridden by metadata)
    - Chronological ordering (system -> bounded history -> current user turn)
    - Duplicate trailing user message removal
    - Strict character and turn bounds without fabricating missing history
    """

    def __init__(
        self,
        system_prompt: str = DEFAULT_YUZIN_SYSTEM_PROMPT,
        personality_spec: YuzinPersonalitySpec = DEFAULT_PERSONALITY_SPEC,
    ) -> None:
        cleaned = (system_prompt or "").strip() or DEFAULT_YUZIN_SYSTEM_PROMPT
        self._system_prompt = cleaned
        self._personality_spec = personality_spec

    @property
    def base_system_prompt(self) -> str:
        return self._system_prompt

    @property
    def personality_spec(self) -> YuzinPersonalitySpec:
        return self._personality_spec

    def build_with_personality_spec(self) -> str:
        return f"{self._system_prompt}\n\n{self._personality_spec.render_system_core()}"

    def build(
        self,
        *,
        message: str,
        history: Iterable[ContextTurn],
        limits: ContextLimits,
        system_prompt_override: str | None = None,
        memory_context: str | None = None,
        knowledge_context: str | None = None,
    ) -> AssembledPrompt:
        current_msg = message.strip()
        effective_system = (system_prompt_override or "").strip() or self._system_prompt
        mem_block = (memory_context or "").strip()
        if mem_block:
            effective_system = f"{effective_system}\n\n{mem_block}"
        know_block = (knowledge_context or "").strip()
        if know_block:
            effective_system = f"{effective_system}\n\n{know_block}"

        normalized_history: list[ChatMessage] = []
        for turn in history:
            role = turn.role.strip().lower()
            if role not in {"user", "assistant"}:
                continue
            content = turn.content.strip()
            if not content:
                continue
            normalized_history.append(ChatMessage(role=role, content=content))

        # Remove duplicate trailing user message when client includes current turn at end of history
        if (
            normalized_history
            and normalized_history[-1].role == "user"
            and normalized_history[-1].content == current_msg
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
                # Never fabricate or slice into incoherent fragments; stop retaining older turns cleanly
                break
            selected_reversed.append(turn)
            used_chars += turn_len

        kept_history = list(reversed(selected_reversed))
        truncated_count = max(0, len(normalized_history) - len(kept_history))

        assembled: list[ChatMessage] = [ChatMessage(role="system", content=effective_system)]
        assembled.extend(kept_history)
        assembled.append(ChatMessage(role="user", content=current_msg))

        total_chars = sum(len(item.content) for item in assembled)
        return AssembledPrompt(
            messages=tuple(assembled),
            truncated_history_turns=truncated_count,
            total_chars=total_chars,
            max_output_tokens=limits.max_output_tokens,
            system_prompt_included=True,
        )
