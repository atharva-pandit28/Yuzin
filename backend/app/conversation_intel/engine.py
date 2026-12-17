from __future__ import annotations

from dataclasses import dataclass
from typing import TYPE_CHECKING, Any

from app.conversation_intel.conversation import (
    ContextPriorityAssembler,
    ConversationIntelligenceAnalyzer,
)
from app.conversation_intel.emotional import EmotionContextAnalyzer, EmotionalContextManager
from app.conversation_intel.models import (
    ContextAssemblyReport,
    ConversationAnalysisResult,
    EmotionCategory,
)
from app.conversation_intel.multilingual import MultilingualConversationManager
from app.conversation_intel.personality_spec import (
    DEFAULT_PERSONALITY_SPEC,
    YuzinPersonalitySpec,
)
from app.schemas.contracts import ContextLimits, ContextTurn

if TYPE_CHECKING:
    from app.services.prompt_builder import AssembledPrompt


@dataclass(frozen=True)
class TurnIntelligenceBundle:
    analysis: ConversationAnalysisResult
    assembled_prompt: AssembledPrompt
    context_report: ContextAssemblyReport

    def to_diagnostics_dict(self) -> dict[str, Any]:
        # Strictly privacy-safe telemetry (never exposes raw prompt text, transcripts, or secrets)
        return {
            "personality_spec_version": DEFAULT_PERSONALITY_SPEC.version,
            "analysis": self.analysis.to_dict(),
            "context_report": self.context_report.to_dict(),
        }


class ConversationIntelligenceEngine:
    """
    Phase 34 central conversation & emotional intelligence orchestrator.
    - Integrates cautiously calibrated emotional & tone adaptation
    - Handles multilingual English / Hindi / Hinglish + voice spacing normalization
    - Safely coordinates MemoryEngine (Phase 33) + KnowledgeEngine (Phase 32) under separate boundaries
    - Gracefully degrades if Memory or Knowledge retrieval throws or is disabled
    - Never logs private conversation content in diagnostics snapshots
    """

    def __init__(
        self,
        *,
        spec: YuzinPersonalitySpec = DEFAULT_PERSONALITY_SPEC,
        memory_engine: Any = None,
        knowledge_engine: Any = None,
        hooks: Any = None,
    ) -> None:
        self._spec = spec
        self._memory_engine = memory_engine
        self._knowledge_engine = knowledge_engine
        self._hooks = hooks
        self._context_manager = EmotionalContextManager()
        self._emotion_analyzer = EmotionContextAnalyzer(context_manager=self._context_manager)
        self._multilingual = MultilingualConversationManager()
        self._analyzer = ConversationIntelligenceAnalyzer(
            emotion_analyzer=self._emotion_analyzer,
            multilingual_manager=self._multilingual,
        )
        self._assembler = ContextPriorityAssembler(spec=spec)
        self._last_turn_by_owner: dict[str, dict[str, Any]] = {}

    @property
    def personality_spec(self) -> YuzinPersonalitySpec:
        return self._spec

    def analyze_only(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn] = (),
        preferred_language: str | None = None,
        from_voice: bool = False,
        spoken_output: bool = False,
        concise_requested: bool = False,
    ) -> ConversationAnalysisResult:
        return self._analyzer.analyze(
            user_message=user_message,
            history=history,
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            preferred_language=preferred_language,
            from_voice=from_voice,
            spoken_output=spoken_output,
            concise_requested=concise_requested,
        )

    def record_user_emotion_correction(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        corrected_emotion: EmotionCategory,
        note: str = "Explicit user correction via diagnostics or chat",
    ) -> dict[str, Any]:
        self._context_manager.record_correction(
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            corrected_emotion=corrected_emotion,
            note=note,
        )
        return {
            "recorded": True,
            "owner_uid": owner_uid,
            "conversation_id": conversation_id,
            "corrected_emotion": corrected_emotion.value,
            "note": note,
        }

    def prepare_turn(
        self,
        *,
        owner_uid: str,
        conversation_id: str,
        request_id: str,
        base_system_prompt: str,
        user_message: str,
        history: tuple[ContextTurn, ...] | list[ContextTurn],
        limits: ContextLimits,
        context_metadata: dict[str, str] | None = None,
        ext_ctx: Any = None,
    ) -> TurnIntelligenceBundle:
        meta = context_metadata or {}
        from_voice = str(meta.get("input_channel", "")).lower() == "voice"
        spoken_output = str(meta.get("spoken_output", "")).lower() == "true" or from_voice
        concise_requested = str(meta.get("pacing", "")).lower() == "concise"
        preferred_lang = meta.get("preferred_language")

        analysis = self._analyzer.analyze(
            user_message=user_message,
            history=history,
            owner_uid=owner_uid,
            conversation_id=conversation_id,
            preferred_language=preferred_lang,
            from_voice=from_voice,
            spoken_output=spoken_output,
            concise_requested=concise_requested,
        )

        retrieval_query = (
            f"{analysis.resolved_referent} {analysis.normalized_input}".strip()
            if analysis.resolved_referent and analysis.resolved_referent.lower() not in analysis.normalized_input.lower()
            else analysis.normalized_input
        )

        degraded: list[str] = []

        # Priority 4: Safe Memory Retrieval (hook or MemoryEngine)
        memory_context = ""
        memory_count = 0
        try:
            if self._hooks is not None and getattr(self._hooks, "memory", None) is not None and ext_ctx is not None:
                mem_items = self._hooks.memory.retrieve_memories(ext_ctx)
                if mem_items and isinstance(mem_items[0], dict):
                    memory_context = str(mem_items[0].get("context_text") or "")
                    memory_count = int(
                        mem_items[0].get("included_count")
                        or mem_items[0].get("selected_count")
                        or (1 if memory_context else 0)
                    )
            elif self._memory_engine is not None:
                res, bundle = self._memory_engine.retrieve_memories(
                    owner_uid=owner_uid,
                    query=retrieval_query,
                    top_k=5,
                )
                _ = res
                memory_context = getattr(bundle, "context_text", "") or ""
                memory_count = int(
                    getattr(bundle, "included_count", 0)
                    or len(getattr(bundle, "included_memory_ids", ()))
                )
        except Exception:
            degraded.append("memory_retrieval_fallback")
            memory_context = ""
            memory_count = 0

        # Priority 5: Safe Knowledge Retrieval (strictly separate from Memory)
        knowledge_context = ""
        knowledge_count = 0
        try:
            if self._hooks is not None and getattr(self._hooks, "knowledge", None) is not None and ext_ctx is not None:
                k_items = self._hooks.knowledge.retrieve_context(ext_ctx)
                if k_items and isinstance(k_items[0], dict):
                    knowledge_context = str(k_items[0].get("context_text") or "")
                    knowledge_count = int(
                        k_items[0].get("included_count")
                        or k_items[0].get("selected_count")
                        or (1 if knowledge_context else 0)
                    )
            elif self._knowledge_engine is not None and not analysis.emotion.is_distress:
                search_res = self._knowledge_engine.search(
                    owner_uid=owner_uid,
                    query=retrieval_query,
                    top_k=3,
                )
                hits = getattr(search_res, "passages", None) or getattr(search_res, "results", ())
                if hits:
                    lines = []
                    for h in hits[:3]:
                        chunk = getattr(h, "chunk", None)
                        citation = getattr(h, "citation", None)
                        title = (
                            getattr(chunk, "doc_title", None)
                            or getattr(citation, "doc_title", None)
                            or getattr(h, "document_title", "Document")
                        )
                        snippet = (
                            getattr(chunk, "content", None)
                            or getattr(citation, "excerpt", None)
                            or getattr(h, "snippet", getattr(h, "content", ""))
                        )
                        lines.append(f"- [Source: {title}] {str(snippet).strip()[:320]}")
                    knowledge_context = "\n".join(lines)
                    knowledge_count = len(lines)
        except Exception:
            degraded.append("knowledge_retrieval_fallback")
            knowledge_context = ""
            knowledge_count = 0

        assembled, report = self._assembler.assemble(
            base_system_prompt=base_system_prompt,
            user_message=analysis.normalized_input,
            history=history,
            limits=limits,
            analysis=analysis,
            memory_context=memory_context,
            knowledge_context=knowledge_context,
            memory_count=memory_count,
            knowledge_count=knowledge_count,
            degraded_subsystems=tuple(degraded),
        )

        bundle = TurnIntelligenceBundle(
            analysis=analysis,
            assembled_prompt=assembled,
            context_report=report,
        )
        self._last_turn_by_owner[owner_uid] = {
            "request_id": request_id,
            "conversation_id": conversation_id,
            **bundle.to_diagnostics_dict(),
        }
        return bundle

    def get_diagnostics(self, owner_uid: str) -> dict[str, Any]:
        last = self._last_turn_by_owner.get(owner_uid)
        return {
            "contract_version": "v1",
            "personality_spec_version": self._spec.version,
            "memory_hook_attached": self._memory_engine is not None or (self._hooks is not None and getattr(self._hooks, "memory", None) is not None),
            "knowledge_hook_attached": self._knowledge_engine is not None or (self._hooks is not None and getattr(self._hooks, "knowledge", None) is not None),
            "status": "active" if last is not None else "empty_no_turns_yet",
            "last_turn": last,
            "privacy_guarantee": "No raw user prompts, transcripts, or secrets stored in diagnostics.",
        }

    def clear_owner_state(self, owner_uid: str) -> int:
        removed = 1 if self._last_turn_by_owner.pop(owner_uid, None) is not None else 0
        removed += self._context_manager.clear_owner(owner_uid)
        return removed
