from __future__ import annotations

import os
import signal
import sys

from app.agent.engine import AgentOrchestrationEngine
from app.api.dispatcher import RequestDispatcher
from app.api.fastapi_app import create_fastapi_app
from app.api.http_server import LocalBackendHttpServer
from app.core.config import BackendSettings
from app.conversation_intel.engine import ConversationIntelligenceEngine
from app.evaluation.engine import EvaluationEngine
from app.evaluation.history import EvaluationHistoryRepository
from app.evaluation.models import EvaluationPolicyConfig
from app.evaluation.policy import EvaluationPolicyManager
from app.knowledge.engine import KnowledgeEngine
from app.memory.engine import EngineBackedMemoryRetrieverHook, MemoryEngine
from app.middleware.cors import CorsPolicy
from app.middleware.rate_limit import SlidingWindowRateLimiter
from app.observability.logger import StructuredLogger
from app.providers.base import AiProviderAdapter
from app.providers.registry import ProviderCapabilityRegistry, build_default_provider_registry
from app.research.orchestrator import ResearchIntelligenceEngine
from app.security.app_check import AppCheckVerifier, FirebaseAdminAppCheckVerifier
from app.security.firebase_auth import FirebaseAdminIdTokenVerifier, IdTokenVerifier
from app.security.ownership import ConversationOwnershipStore
from app.services.extensions import ReservedExtensionHooks
from app.services.orchestrator import ConversationOrchestrator
from app.services.usage_control import ModelPricingRate, UsageAndQuotaController
from app.model_adaptation.engine import ModelAdaptationEngine
from app.teacher_council.engine import TeacherCouncilEngine
from app.storage.eval_stores import InMemoryEvaluationStore
from app.storage.firestore_store import build_firestore_storage_bundle
from app.storage.interfaces import SecurityStorageBundle
from app.storage.knowledge_stores import InMemoryKnowledgeStore
from app.storage.memory_store import build_in_memory_storage_bundle
from app.storage.memory_stores import InMemoryMemoryStore
from app.storage.sqlite_store import build_sqlite_storage_bundle


def build_storage_bundle(cfg: BackendSettings) -> SecurityStorageBundle:
    if cfg.storage_backend == "firestore":
        return build_firestore_storage_bundle(
            project_id=cfg.firebase_project_id,
            database_id=cfg.firestore_database_id,
            timeout_seconds=cfg.storage_timeout_seconds,
        )
    if cfg.storage_backend == "sqlite":
        return build_sqlite_storage_bundle(
            db_path=cfg.sqlite_db_path,
            timeout_seconds=cfg.storage_timeout_seconds,
        )
    return build_in_memory_storage_bundle()


def build_dispatcher(
    settings: BackendSettings | None = None,
    token_verifier: IdTokenVerifier | None = None,
    app_check_verifier: AppCheckVerifier | None = None,
    ownership_store: ConversationOwnershipStore | None = None,
    adapters: list[AiProviderAdapter] | None = None,
    pricing_rates: dict[tuple[str, str], ModelPricingRate] | None = None,
    logger: StructuredLogger | None = None,
    hooks: ReservedExtensionHooks | None = None,
    storage: SecurityStorageBundle | None = None,
) -> RequestDispatcher:
    cfg = settings or BackendSettings.from_env()
    extra_secrets = tuple(
        s for s in (cfg.groq_api_key, cfg.openai_api_key, cfg.anthropic_api_key) if s
    )
    log = logger or StructuredLogger(
        cfg.service_name,
        extra_secrets=extra_secrets,
        log_private_content=cfg.log_private_content,
    )
    auth_verifier = token_verifier or FirebaseAdminIdTokenVerifier(
        project_id=cfg.firebase_project_id,
        check_revoked=cfg.firebase_auth_check_revoked,
    )
    app_check = app_check_verifier or FirebaseAdminAppCheckVerifier(
        enforcement_mode=cfg.app_check_enforcement,
    )
    registry = build_default_provider_registry(cfg)
    if adapters:
        for idx, adapter in enumerate(adapters):
            registry.register_adapter(
                adapter,
                make_default=(idx == 0 and adapter.is_configured()[0]),
            )

    storage_bundle = storage or build_storage_bundle(cfg)
    effective_ownership = ownership_store or storage_bundle.ownership_store
    usage = UsageAndQuotaController(
        settings=cfg,
        pricing_rates=pricing_rates,
        store=storage_bundle.usage_quota_store,
    )
    memory_store = storage_bundle.memory_store or InMemoryMemoryStore()
    memory_engine = MemoryEngine(store=memory_store)
    effective_hooks = hooks or ReservedExtensionHooks(
        memory=EngineBackedMemoryRetrieverHook(memory_engine)
    )
    knowledge_store = storage_bundle.knowledge_store or InMemoryKnowledgeStore()
    knowledge_engine = KnowledgeEngine(store=knowledge_store)
    conversation_intel = ConversationIntelligenceEngine(
        memory_engine=memory_engine,
        knowledge_engine=knowledge_engine,
        hooks=effective_hooks,
    )
    research_engine = ResearchIntelligenceEngine(
        knowledge_engine=knowledge_engine,
        conversation_intel_engine=conversation_intel,
    )
    agent_engine = AgentOrchestrationEngine(
        knowledge_engine=knowledge_engine,
        memory_engine=memory_engine,
        conversation_intel_engine=conversation_intel,
        research_engine=research_engine,
    )
    teacher_council_engine = TeacherCouncilEngine(
        settings=cfg,
        provider_registry=registry,
        research_engine=research_engine,
    )
    if hooks is None:
        effective_hooks = ReservedExtensionHooks(
            memory=effective_hooks.memory,
            teacher_council=teacher_council_engine,
        )
    orchestrator = ConversationOrchestrator(
        settings=cfg,
        registry=registry,
        ownership_store=effective_ownership,  # type: ignore[arg-type]
        usage_controller=usage,
        logger=log,
        hooks=effective_hooks,
        conversation_intel=conversation_intel,
    )
    rate_limiter = SlidingWindowRateLimiter(
        user_limit=cfg.user_rate_limit_requests,
        user_window_seconds=cfg.user_rate_limit_window_seconds,
        ip_limit=cfg.ip_rate_limit_requests,
        ip_window_seconds=cfg.ip_rate_limit_window_seconds,
        store=storage_bundle.rate_limit_store,
    )
    fallback_eval_store = (
        None
        if (storage_bundle.eval_history_store is not None and storage_bundle.eval_policy_store is not None)
        else InMemoryEvaluationStore()
    )
    eval_history_store = storage_bundle.eval_history_store or fallback_eval_store
    eval_policy_store = storage_bundle.eval_policy_store or fallback_eval_store
    eval_engine = EvaluationEngine(
        settings=cfg,
        provider_registry=registry,
        history_repo=EvaluationHistoryRepository(eval_history_store),
        policy_manager=EvaluationPolicyManager(
            config=EvaluationPolicyConfig(
                allow_live_provider_calls=cfg.eval_allow_live_provider_calls,
                max_cases_per_run=cfg.eval_max_cases_per_run,
                max_requests_per_eval_run=cfg.eval_max_requests_per_run,
            ),
            store=eval_policy_store,
        ),
        usage_controller=usage,
    )
    model_adaptation_engine = ModelAdaptationEngine(
        settings=cfg,
        teacher_council_engine=teacher_council_engine,
        eval_registry=eval_engine.dataset_registry,
        eval_scoring=eval_engine.scoring_engine,
    )
    cors_policy = CorsPolicy(cfg)
    return RequestDispatcher(
        settings=cfg,
        token_verifier=auth_verifier,
        app_check_verifier=app_check,
        registry=registry,
        orchestrator=orchestrator,
        usage_controller=usage,
        rate_limiter=rate_limiter,
        cors_policy=cors_policy,
        logger=log,
        hooks=effective_hooks,
        storage=storage_bundle,
        evaluation_engine=eval_engine,
        knowledge_engine=knowledge_engine,
        memory_engine=memory_engine,
        conversation_intel_engine=conversation_intel,
        agent_engine=agent_engine,
        research_engine=research_engine,
        teacher_council_engine=teacher_council_engine,
        model_adaptation_engine=model_adaptation_engine,
    )


def _create_asgi_app_if_available():
    try:
        import fastapi  # type: ignore  # noqa: F401
    except ImportError:
        return None
    dispatcher = build_dispatcher()
    return create_fastapi_app(dispatcher)


app = _create_asgi_app_if_available()


def main(argv: list[str] | None = None) -> int:
    _ = argv
    cfg = BackendSettings.from_env(os.environ)
    dispatcher = build_dispatcher(settings=cfg)
    server = LocalBackendHttpServer(dispatcher, host=cfg.host, port=cfg.port)

    def _handle_sig(_signum: int, _frame: object) -> None:
        server.stop()
        sys.exit(0)

    signal.signal(signal.SIGINT, _handle_sig)
    signal.signal(signal.SIGTERM, _handle_sig)
    dispatcher.logger.log(
        "INFO",
        "backend.starting",
        "startup",
        host=cfg.host,
        port=cfg.port,
        environment=cfg.environment,
        app_check_mode=cfg.app_check_enforcement,
        storage_backend=cfg.storage_backend,
    )
    try:
        server.serve_forever()
    finally:
        server.stop()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
