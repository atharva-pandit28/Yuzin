from __future__ import annotations

import os
import time
import uuid
from enum import Enum
from typing import Dict, List, Optional, Set
from pydantic import BaseModel, Field

from app.phase50_evolution.knowledge_evolution import (
    CapabilityState,
    jaccard_similarity,
    normalize_key,
    sanitize_untrusted_text,
)


class MemoryBucket(str, Enum):
    TEMPORARY_CONTEXT = "TEMPORARY_CONTEXT"
    STABLE_PREFERENCE = "STABLE_PREFERENCE"
    PROJECT_INFO = "PROJECT_INFO"
    SENSITIVE_INFO = "SENSITIVE_INFO"
    UNVERIFIED_ASSUMPTION = "UNVERIFIED_ASSUMPTION"


class AdaptiveRecord(BaseModel):
    record_id: str
    owner_id: str
    bucket: MemoryBucket
    key: str
    value: str
    source: str
    consent_granted: bool
    user_approved: bool
    is_active: bool = True
    superseded_by: Optional[str] = None
    created_at: float


class AdaptiveLearningService:
    SENSITIVE_TERMS = ("password", "otp", "pin", "bank", "aadhaar", "ssn", "medical", "secret", "token", "api_key")

    def __init__(self) -> None:
        self._records: Dict[str, AdaptiveRecord] = {}

    def learn(
        self,
        owner_id: str,
        bucket: MemoryBucket,
        key: str,
        raw_value: str,
        source: str,
        consent_granted: bool,
        is_private_conversation: bool = False,
        user_approved: bool = False,
    ) -> Optional[AdaptiveRecord]:
        if is_private_conversation and not consent_granted:
            return None
        if not consent_granted and source != "EXPLICIT_CORRECTION":
            return None
        clean, _ = sanitize_untrusted_text(raw_value, max_chars=400)
        norm_key = normalize_key(key)
        is_sensitive = any(t in clean.lower() or t in norm_key for t in self.SENSITIVE_TERMS)
        eff_bucket = MemoryBucket.SENSITIVE_INFO if is_sensitive else bucket
        if eff_bucket == MemoryBucket.SENSITIVE_INFO and not user_approved:
            return None
        if source == "PASSIVE_OBSERVATION" and not user_approved:
            eff_bucket = MemoryBucket.UNVERIFIED_ASSUMPTION

        new_id = f"alearn_{uuid.uuid4().hex[:8]}"
        if source == "EXPLICIT_CORRECTION" or (user_approved and eff_bucket != MemoryBucket.UNVERIFIED_ASSUMPTION):
            for rec in self._records.values():
                if rec.owner_id == owner_id and rec.is_active and rec.key == norm_key and rec.bucket == eff_bucket:
                    rec.is_active = False
                    rec.superseded_by = new_id

        rec = AdaptiveRecord(
            record_id=new_id,
            owner_id=owner_id,
            bucket=eff_bucket,
            key=norm_key,
            value=clean,
            source=source,
            consent_granted=consent_granted,
            user_approved=user_approved,
            created_at=time.time(),
        )
        self._records[new_id] = rec
        return rec

    def active_for_owner(self, owner_id: str, bucket: Optional[MemoryBucket] = None) -> List[AdaptiveRecord]:
        return [
            r
            for r in self._records.values()
            if r.owner_id == owner_id and r.is_active and (bucket is None or r.bucket == bucket)
        ]

    def delete_all_for_owner(self, owner_id: str) -> None:
        self._records = {k: v for k, v in self._records.items() if v.owner_id != owner_id}


class TeacherSubmission(BaseModel):
    teacher_id: str
    actually_executed: bool
    answer_text: str
    citations: List[str] = Field(default_factory=list)
    estimated_cost_usd: float = 0.0


class AdvancedTeacherCouncilService:
    """Server-side optional OpenAI/Claude/Groq teacher coordinator."""

    DISAGREEMENT_THRESHOLD = 0.70

    def __init__(self, daily_cap_usd: float = 1.0) -> None:
        self.daily_cap_usd = daily_cap_usd

    def teacher_statuses(self) -> List[Dict[str, object]]:
        defs = [
            ("openai", "OPENAI_API_KEY", "ChatGPT subscription does not grant API access."),
            ("anthropic_claude", "ANTHROPIC_API_KEY", "Claude subscription does not grant API access."),
            ("groq", "GROQ_API_KEY", "Separate from Android inference routing."),
        ]
        out = []
        for tid, env_name, note in defs:
            configured = bool((os.environ.get(env_name) or "").strip())
            out.append(
                {
                    "teacher_id": tid,
                    "state": (CapabilityState.CONFIGURED_NOT_VERIFIED if configured else CapabilityState.IMPLEMENTED_NOT_CONFIGURED).value,
                    "subscription_implies_api_access": False,
                    "note": note,
                }
            )
        return out

    def compare(
        self,
        task_prompt: str,
        submissions: List[TeacherSubmission],
        held_out_prompts: Set[str],
    ) -> Dict[str, object]:
        executed = [s for s in submissions if s.actually_executed and s.answer_text.strip()]
        excluded = [s.teacher_id for s in submissions if not (s.actually_executed and s.answer_text.strip())]
        reasons: List[str] = []
        if task_prompt.strip().lower() in {p.strip().lower() for p in held_out_prompts}:
            reasons.append("CONTAMINATED_HELD_OUT_PROMPT")
        injected = False
        for s in executed:
            _, flag = sanitize_untrusted_text(s.answer_text)
            if flag:
                injected = True
                reasons.append(f"INJECTION_IN_{s.teacher_id.upper()}")
            if s.estimated_cost_usd > self.daily_cap_usd:
                reasons.append(f"COST_CAP_EXCEEDED_{s.teacher_id.upper()}")

        disagreement = 0.0
        for i in range(len(executed)):
            for j in range(i + 1, len(executed)):
                disagreement = max(disagreement, 1.0 - jaccard_similarity(executed[i].answer_text, executed[j].answer_text))
        high_disagree = len(executed) >= 2 and disagreement >= self.DISAGREEMENT_THRESHOLD
        if not executed:
            reasons.append("NO_EXECUTED_TEACHER_RESPONSES")
        if high_disagree:
            reasons.append("HIGH_TEACHER_DISAGREEMENT")

        return {
            "participating_teachers": [s.teacher_id for s in executed],
            "excluded_teachers": excluded,
            "disagreement_score": round(disagreement, 3),
            "disagreement_detected": high_disagree,
            "dataset_eligible": bool(executed) and not injected and not high_disagree and not reasons,
            "rejection_reasons": reasons,
        }


class ControlledEvolutionService:
    """Dry-run experiment proposals, contamination audit, regression check, human approval gate."""

    def __init__(self, approved_gpu_infra: bool = False) -> None:
        self.approved_gpu_infra = approved_gpu_infra
        self._proposals: Dict[str, Dict[str, object]] = {}
        self._active_model: Dict[str, str] = {}

    def propose(
        self,
        candidate_version: str,
        base_version: str,
        examples: List[Dict[str, object]],
        held_out_prompts: Set[str],
        baseline_metrics: Dict[str, float],
        candidate_metrics: Dict[str, float],
        tolerance: float = 0.02,
    ) -> Dict[str, object]:
        norm_held = {p.strip().lower() for p in held_out_prompts}
        blockers: List[str] = []
        if not examples:
            blockers.append("EMPTY_DATASET")
        if any(not e.get("consent_verified") for e in examples):
            blockers.append("MISSING_USER_CONSENT")
        if any(not str(e.get("provenance", "")).strip() for e in examples):
            blockers.append("MISSING_PROVENANCE")
        if any(str(e.get("prompt", "")).strip().lower() in norm_held for e in examples):
            blockers.append("HELD_OUT_EVAL_CONTAMINATION")
        for e in examples:
            _, p_flag = sanitize_untrusted_text(str(e.get("prompt", "")))
            _, r_flag = sanitize_untrusted_text(str(e.get("response", "")))
            if p_flag or r_flag:
                blockers.append("PROMPT_INJECTION_OR_SECRET_DETECTED")
                break

        regressed = [
            m for m, base_v in baseline_metrics.items() if candidate_metrics.get(m, -1.0) + tolerance < base_v
        ]
        pid = f"exp_{uuid.uuid4().hex[:8]}"
        rec = {
            "proposal_id": pid,
            "candidate_version": candidate_version,
            "rollback_target": base_version,
            "training_status": "READY_FOR_HUMAN_TRIGGER" if self.approved_gpu_infra else "DISABLED_NO_APPROVED_GPU_INFRA",
            "audit_passed": len(blockers) == 0,
            "blocking_reasons": blockers,
            "regression_detected": bool(regressed),
            "regressed_metrics": regressed,
            "promoted": False,
        }
        self._proposals[pid] = rec
        return rec

    def promote(self, proposal_id: str, approved_by: str, reason: str) -> Dict[str, object]:
        rec = self._proposals.get(proposal_id)
        if rec is None:
            raise KeyError("Proposal not found")
        if not approved_by.strip() or not reason.strip():
            raise PermissionError("Explicit human approval and reason required")
        if not rec["audit_passed"]:
            raise ValueError(f"Dataset audit failed: {rec['blocking_reasons']}")
        if rec["regression_detected"]:
            raise ValueError(f"Regression detected: {rec['regressed_metrics']}")
        rec["promoted"] = True
        rec["approved_by"] = approved_by.strip()
        self._active_model["production"] = str(rec["candidate_version"])
        return rec

    def rollback(self, proposal_id: str) -> str:
        rec = self._proposals[proposal_id]
        target = str(rec["rollback_target"])
        self._active_model["production"] = target
        return target


def build_observability_snapshot(evaluation_executed: bool = False) -> Dict[str, object]:
    groq_set = bool((os.environ.get("GROQ_API_KEY") or "").strip())
    openai_set = bool((os.environ.get("OPENAI_API_KEY") or "").strip())
    claude_set = bool((os.environ.get("ANTHROPIC_API_KEY") or "").strip())
    any_teacher = groq_set or openai_set or claude_set
    return {
        "note": "Truthful backend subsystem status only — zero fake readiness percentages.",
        "subsystems": {
            "gemini": CapabilityState.IMPLEMENTED_NOT_CONFIGURED.value,
            "groq": (CapabilityState.CONFIGURED_NOT_VERIFIED if groq_set else CapabilityState.IMPLEMENTED_NOT_CONFIGURED).value,
            "teacher_council": (CapabilityState.CONFIGURED_NOT_VERIFIED if any_teacher else CapabilityState.IMPLEMENTED_NOT_CONFIGURED).value,
            "knowledge_engine": CapabilityState.AVAILABLE.value,
            "research_engine": CapabilityState.IMPLEMENTED_NOT_CONFIGURED.value,
            "memory_engine": CapabilityState.AVAILABLE.value,
            "personalization": CapabilityState.AVAILABLE.value,
            "model_adaptation": CapabilityState.IMPLEMENTED_NOT_CONFIGURED.value,
            "evaluation": (CapabilityState.VERIFIED if evaluation_executed else CapabilityState.IMPLEMENTED).value,
            "background_scheduler": CapabilityState.IMPLEMENTED_NOT_CONFIGURED.value,
        },
    }
