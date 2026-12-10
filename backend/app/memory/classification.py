from __future__ import annotations

import re

from app.memory.models import (
    MemoryCertainty,
    MemoryRetentionPolicy,
    MemorySettings,
    MemoryType,
)


class MemoryClassificationService:
    """Classifies conversational memories into type, certainty, retention policy, and approval requirement."""

    _PROCEDURAL_CUES = (
        "always ",
        "never ",
        "prefer ",
        "step-by-step",
        "step by step",
        "use kotlin",
        "use python",
        "use compose",
        "use dark mode",
        "avoid ",
        "when writing code",
        "formatting",
        "bullet points",
        "checklist",
        "remember my workflow",
    )

    _SHORT_TERM_CUES = (
        "this week",
        "next week",
        "tomorrow",
        "today",
        "right now",
        "temporarily",
        "for this sprint",
        "tonight",
        "visiting ",
        "trip next",
    )

    _EPISODIC_CUES = (
        "yesterday",
        "last week",
        "last month",
        "graduated",
        "passed my",
        "launched",
        "completed ",
        "started a new job",
        "interviewed",
        "milestone",
    )

    _INTERACTION_CUES = (
        "hinglish",
        "hindi",
        "english",
        "concise",
        "short answers",
        "detailed answers",
        "directness",
        "roast",
        "speak in",
        "reply in",
        "tone",
    )

    def classify_type(self, content: str, explicit_category: str | None = None) -> tuple[MemoryType, str]:
        lower = content.lower()
        cat_clean = (explicit_category or "").strip()

        if any(cue in lower for cue in self._SHORT_TERM_CUES):
            return MemoryType.SHORT_TERM, cat_clean or "Short-Term Context"
        if any(cue in lower for cue in self._INTERACTION_CUES) or cat_clean.lower() in {
            "communication style",
            "language",
            "style",
        }:
            return MemoryType.INTERACTION, cat_clean or "Communication Style"
        if any(cue in lower for cue in self._PROCEDURAL_CUES) or cat_clean.lower() in {
            "procedural",
            "workflow",
            "rule",
        }:
            return MemoryType.PROCEDURAL, cat_clean or "Procedural Preference"
        if any(cue in lower for cue in self._EPISODIC_CUES) or cat_clean.lower() in {"milestone", "event"}:
            return MemoryType.EPISODIC, cat_clean or "Milestone"
        if any(
            k in lower
            for k in (
                "build ",
                "building ",
                "working on ",
                "project",
                "goal is",
                "developing ",
                "app called",
                "android app",
                "using ",
            )
        ) or cat_clean.lower() in {"project", "goal"}:
            return MemoryType.PROJECT, cat_clean or "Project"
        if cat_clean:
            return MemoryType.parse(cat_clean), cat_clean
        return MemoryType.SEMANTIC, "Fact"

    def resolve_retention(
        self,
        memory_type: MemoryType,
        certainty: MemoryCertainty,
        settings: MemorySettings,
        content: str,
    ) -> MemoryRetentionPolicy:
        lower = content.lower()
        if memory_type == MemoryType.SHORT_TERM or any(c in lower for c in self._SHORT_TERM_CUES):
            return MemoryRetentionPolicy.TRANSIENT_7D
        if certainty == MemoryCertainty.INFERRED:
            return MemoryRetentionPolicy.SHORT_30D
        if memory_type in {MemoryType.PROCEDURAL, MemoryType.PROJECT, MemoryType.INTERACTION}:
            return (
                MemoryRetentionPolicy.PERSISTENT
                if settings.default_retention_policy == MemoryRetentionPolicy.PERSISTENT
                else settings.default_retention_policy
            )
        return settings.default_retention_policy

    def requires_approval(
        self,
        *,
        certainty: MemoryCertainty,
        memory_type: MemoryType,
        settings: MemorySettings,
        user_explicitly_commanded: bool,
    ) -> bool:
        if certainty == MemoryCertainty.INFERRED:
            # Inferred info must NEVER silently become confirmed permanent fact
            return True
        if memory_type == MemoryType.SHORT_TERM:
            # Short-term or temporary observations stay candidate / pending unless explicitly saved
            return not user_explicitly_commanded
        if user_explicitly_commanded:
            return False
        if certainty == MemoryCertainty.EXPLICIT_STATED and settings.auto_save_explicit:
            return False
        return True

    def derive_topic_key(self, content: str, memory_type: MemoryType) -> str:
        lower = content.lower()
        if any(lang in lower for lang in ("hinglish", "hindi", "english")):
            return "pref:language"
        if any(v in lower for v in ("short", "concise", "brief", "detailed", "in-depth")):
            return "pref:verbosity"
        if any(loc in lower for loc in ("live in", "moved to", "based in", "from ")):
            return "fact:location"
        if any(diet in lower for diet in ("vegetarian", "vegan", "don't eat meat", "diet")):
            return "fact:diet"
        if any(st in lower for st in ("flutter", "kotlin", "compose", "react", "vue", "swift", "python", "rust")):
            return "project:tech_stack"
        if any(editor in lower for editor in ("dark mode", "light mode", "vim", "neovim", "vscode")):
            return "procedural:tooling"
        words = [
            w
            for w in re.findall(r"[a-z0-9]+", lower)
            if w not in {"i", "am", "im", "the", "a", "an", "to", "in", "my", "is", "are", "for", "and", "user"}
        ]
        head = "_".join(words[:6]) if words else "general"
        return f"{memory_type.value.lower()}:{head}"
