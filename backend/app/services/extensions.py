from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any, Protocol


@dataclass(frozen=True)
class ExtensionContext:
    owner_uid: str
    conversation_id: str
    request_id: str
    user_message: str
    metadata: dict[str, str] = field(default_factory=dict)


class KnowledgeRetrieverHook(Protocol):
    def retrieve_context(self, ctx: ExtensionContext) -> list[dict[str, Any]]:
        ...


class MemoryRetrieverHook(Protocol):
    def retrieve_memories(self, ctx: ExtensionContext) -> list[dict[str, Any]]:
        ...


class WebResearchHook(Protocol):
    def search_if_needed(self, ctx: ExtensionContext) -> list[dict[str, Any]]:
        ...


class ToolExecutorHook(Protocol):
    def available_tools(self, ctx: ExtensionContext) -> list[dict[str, Any]]:
        ...


class EvaluationHook(Protocol):
    def record_turn_for_eval(self, ctx: ExtensionContext, response_text: str) -> None:
        ...


class TeacherCouncilHook(Protocol):
    def review_response(self, ctx: ExtensionContext, response_text: str) -> dict[str, Any] | None:
        ...


@dataclass(frozen=True)
class ReservedExtensionHooks:
    """
    Phase 29 empty hook bundle reserving clean attachment points for Phases 30-34
    (Knowledge retrieval, personal memory, web research, tool execution, evaluation,
    and Teacher Council) without implementing or executing any of them yet.
    """

    knowledge: KnowledgeRetrieverHook | None = None
    memory: MemoryRetrieverHook | None = None
    research: WebResearchHook | None = None
    tools: ToolExecutorHook | None = None
    evaluation: EvaluationHook | None = None
    teacher_council: TeacherCouncilHook | None = None

    def declared_status(self) -> dict[str, bool]:
        return {
            "knowledge_retrieval_hook": self.knowledge is not None,
            "memory_retrieval_hook": self.memory is not None,
            "web_research_hook": self.research is not None,
            "tool_execution_hook": self.tools is not None,
            "evaluation_hook": self.evaluation is not None,
            "teacher_council_hook": self.teacher_council is not None,
        }
