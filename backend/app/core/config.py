from __future__ import annotations

from dataclasses import dataclass, field
import os
from typing import Mapping


def _parse_bool(raw: str | None, default: bool) -> bool:
    if raw is None or not raw.strip():
        return default
    return raw.strip().lower() in {"1", "true", "yes", "on"}


def _parse_int(raw: str | None, default: int, minimum: int = 1) -> int:
    if raw is None or not raw.strip():
        return default
    try:
        parsed = int(raw.strip())
    except ValueError:
        return default
    return max(parsed, minimum)


def _parse_float(raw: str | None, default: float, minimum: float = 0.05) -> float:
    if raw is None or not raw.strip():
        return default
    try:
        parsed = float(raw.strip())
    except ValueError:
        return default
    return max(parsed, minimum)


def _parse_csv(raw: str | None, default: tuple[str, ...]) -> tuple[str, ...]:
    if raw is None or not raw.strip():
        return default
    items = tuple(part.strip() for part in raw.split(",") if part.strip())
    return items or default


@dataclass(frozen=True)
class BackendSettings:
    environment: str = "development"
    service_name: str = "yuzin-intelligence-backend"
    api_version: str = "v1"
    host: str = "127.0.0.1"
    port: int = 8080

    # Firebase identity & security
    firebase_project_id: str = "gen-lang-client-0148336519"
    firebase_auth_check_revoked: bool = True
    app_check_enforcement: str = "required"  # required | optional | disabled
    require_https: bool = True
    trust_proxy_headers: bool = False

    # Persistent security state storage
    storage_backend: str = "memory"  # firestore | sqlite | memory
    sqlite_db_path: str = ""
    firestore_database_id: str = "ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779"
    storage_timeout_seconds: float = 5.0

    # Request & context guardrails
    max_request_body_bytes: int = 65_536
    max_message_chars: int = 8_000
    max_history_turns: int = 20
    max_history_turn_chars: int = 4_000
    max_history_total_chars: int = 24_000
    max_context_metadata_items: int = 16
    request_timeout_seconds: float = 30.0
    max_provider_retries: int = 1

    # Rate limits & abuse protection
    user_rate_limit_requests: int = 30
    user_rate_limit_window_seconds: int = 60
    ip_rate_limit_requests: int = 60
    ip_rate_limit_window_seconds: int = 60

    # Cost & quota limits
    daily_user_request_limit: int = 250
    monthly_user_request_limit: int = 5_000
    daily_user_token_limit: int = 120_000
    monthly_user_token_limit: int = 2_000_000

    # CORS allowlist (never wildcard on authenticated routes)
    cors_allowed_origins: tuple[str, ...] = field(
        default_factory=lambda: ("https://yuzin.app",)
    )

    # Observability
    log_private_content: bool = False

    # Phase 30: Groq inference provider configuration (server-side only; optional until enabled)
    groq_api_key: str = field(default="", repr=False)
    groq_enabled: bool = True
    groq_base_url: str = "https://api.groq.com/openai/v1"
    groq_default_model: str = "llama-3.3-70b-versatile"
    groq_allowed_models: tuple[str, ...] = field(
        default_factory=lambda: ("llama-3.3-70b-versatile", "llama-3.1-8b-instant")
    )
    groq_connect_timeout_seconds: float = 5.0
    groq_timeout_seconds: float = 25.0
    groq_max_retries: int = 1
    groq_retry_backoff_base_seconds: float = 0.25
    groq_retry_max_wait_seconds: float = 3.0
    groq_default_temperature: float = 0.7
    groq_default_max_output_tokens: int = 1024

    # Phase 31: Intelligence evaluation & provider reliability controls
    eval_allow_live_provider_calls: bool = False
    eval_max_cases_per_run: int = 27
    eval_max_requests_per_run: int = 30

    # Phase 38: Teacher Council & Continuous Learning configuration (server-side only)
    openai_api_key: str = field(default="", repr=False)
    openai_enabled: bool = True
    openai_base_url: str = "https://api.openai.com/v1"
    openai_default_model: str = "gpt-4o-mini"
    openai_allowed_models: tuple[str, ...] = field(
        default_factory=lambda: ("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o")
    )
    anthropic_api_key: str = field(default="", repr=False)
    anthropic_enabled: bool = True
    anthropic_base_url: str = "https://api.anthropic.com/v1"
    anthropic_default_model: str = "claude-3-5-sonnet-20241022"
    anthropic_allowed_models: tuple[str, ...] = field(
        default_factory=lambda: ("claude-3-5-sonnet-20241022", "claude-3-5-haiku-20241022")
    )
    teacher_timeout_seconds: float = 20.0
    teacher_max_output_tokens: int = 1024
    teacher_max_retries: int = 1
    teacher_daily_budget_usd: float = 1.50
    teacher_monthly_budget_usd: float = 25.0
    teacher_max_daily_requests: int = 20
    teacher_scheduler_enabled: bool = False
    teacher_scheduler_hour_utc: int = 2
    teacher_scheduler_minute_utc: int = 0
    teacher_scheduler_max_duration_seconds: float = 120.0
    teacher_scheduler_retry_limit: int = 1

    def groq_config_issues(self) -> list[str]:
        issues: list[str] = []
        base = self.groq_base_url.strip()
        if not base:
            issues.append("YUZIN_GROQ_BASE_URL must not be empty.")
        else:
            lowered = base.lower()
            is_https = lowered.startswith("https://")
            is_local_http = (
                self.environment != "production"
                and (lowered.startswith("http://127.0.0.1") or lowered.startswith("http://localhost"))
            )
            if not (is_https or is_local_http):
                issues.append("YUZIN_GROQ_BASE_URL must use HTTPS.")
        model = self.groq_default_model.strip()
        if not model:
            issues.append("YUZIN_GROQ_MODEL must not be empty.")
        elif self.groq_allowed_models and model not in self.groq_allowed_models:
            issues.append(
                f"YUZIN_GROQ_MODEL '{model}' must be listed in YUZIN_GROQ_ALLOWED_MODELS."
            )
        return issues

    def production_policy_issues(self) -> list[str]:
        """Returns concrete security policy violations when `environment == 'production'`."""
        if self.environment != "production":
            return []
        issues: list[str] = []
        if not self.firebase_project_id.strip():
            issues.append("YUZIN_FIREBASE_PROJECT_ID must be explicitly configured.")
        if not self.firebase_auth_check_revoked:
            issues.append("Production requires YUZIN_AUTH_CHECK_REVOKED=true.")
        if self.app_check_enforcement != "required":
            issues.append("Production requires YUZIN_APP_CHECK_ENFORCEMENT=required.")
        if not self.require_https:
            issues.append("Production requires YUZIN_REQUIRE_HTTPS=true.")
        if self.storage_backend != "firestore":
            issues.append(
                f"Production requires distributed persistent storage ('firestore'), got '{self.storage_backend}'."
            )
        if any(o.strip() == "*" for o in self.cors_allowed_origins):
            issues.append("Production forbids wildcard '*' in YUZIN_CORS_ALLOWED_ORIGINS.")
        return issues

    @classmethod
    def from_env(cls, env: Mapping[str, str] | None = None) -> "BackendSettings":
        source = env if env is not None else os.environ
        environment = (source.get("YUZIN_ENV") or "development").strip().lower()
        is_prod = environment == "production"
        default_app_check = "required" if is_prod else "optional"
        default_storage = "firestore" if is_prod else "memory"
        raw_storage = (source.get("YUZIN_STORAGE_BACKEND") or default_storage).strip().lower()
        storage_backend = raw_storage if raw_storage in {"firestore", "sqlite", "memory"} else default_storage

        default_groq_model = (
            source.get("YUZIN_GROQ_MODEL") or "llama-3.3-70b-versatile"
        ).strip()
        allowed_groq_models = _parse_csv(
            source.get("YUZIN_GROQ_ALLOWED_MODELS"),
            ("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
        )
        groq_temp = _parse_float(source.get("YUZIN_GROQ_TEMPERATURE"), 0.7, minimum=0.0)
        groq_temp = min(groq_temp, 2.0)

        return cls(
            environment=environment,
            service_name=(source.get("YUZIN_SERVICE_NAME") or "yuzin-intelligence-backend").strip(),
            api_version="v1",
            host=(source.get("YUZIN_HOST") or "127.0.0.1").strip(),
            port=_parse_int(source.get("YUZIN_PORT") or source.get("PORT"), 8080, minimum=1),
            firebase_project_id=(
                source.get("YUZIN_FIREBASE_PROJECT_ID") or "gen-lang-client-0148336519"
            ).strip(),
            firebase_auth_check_revoked=_parse_bool(
                source.get("YUZIN_AUTH_CHECK_REVOKED"), True
            ),
            app_check_enforcement=(
                source.get("YUZIN_APP_CHECK_ENFORCEMENT") or default_app_check
            ).strip().lower(),
            require_https=_parse_bool(source.get("YUZIN_REQUIRE_HTTPS"), is_prod),
            trust_proxy_headers=_parse_bool(source.get("YUZIN_TRUST_PROXY_HEADERS"), False),
            storage_backend=storage_backend,
            sqlite_db_path=(source.get("YUZIN_SQLITE_PATH") or "").strip(),
            firestore_database_id=(
                source.get("YUZIN_FIRESTORE_DATABASE_ID")
                or "ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779"
            ).strip(),
            storage_timeout_seconds=_parse_float(
                source.get("YUZIN_STORAGE_TIMEOUT_SECONDS"), 5.0, minimum=0.05
            ),
            max_request_body_bytes=_parse_int(
                source.get("YUZIN_MAX_BODY_BYTES"), 65_536, minimum=1024
            ),
            max_message_chars=_parse_int(
                source.get("YUZIN_MAX_MESSAGE_CHARS"), 8_000, minimum=1
            ),
            max_history_turns=_parse_int(
                source.get("YUZIN_MAX_HISTORY_TURNS"), 20, minimum=0
            ),
            max_history_turn_chars=_parse_int(
                source.get("YUZIN_MAX_HISTORY_TURN_CHARS"), 4_000, minimum=64
            ),
            max_history_total_chars=_parse_int(
                source.get("YUZIN_MAX_HISTORY_TOTAL_CHARS"), 24_000, minimum=256
            ),
            max_context_metadata_items=_parse_int(
                source.get("YUZIN_MAX_CONTEXT_METADATA_ITEMS"), 16, minimum=0
            ),
            request_timeout_seconds=_parse_float(
                source.get("YUZIN_REQUEST_TIMEOUT_SECONDS"), 30.0, minimum=0.05
            ),
            max_provider_retries=max(
                0, min(_parse_int(source.get("YUZIN_MAX_PROVIDER_RETRIES"), 1, minimum=0), 2)
            ),
            user_rate_limit_requests=_parse_int(
                source.get("YUZIN_USER_RATE_LIMIT_REQUESTS"), 30, minimum=1
            ),
            user_rate_limit_window_seconds=_parse_int(
                source.get("YUZIN_USER_RATE_LIMIT_WINDOW_SECONDS"), 60, minimum=1
            ),
            ip_rate_limit_requests=_parse_int(
                source.get("YUZIN_IP_RATE_LIMIT_REQUESTS"), 60, minimum=1
            ),
            ip_rate_limit_window_seconds=_parse_int(
                source.get("YUZIN_IP_RATE_LIMIT_WINDOW_SECONDS"), 60, minimum=1
            ),
            daily_user_request_limit=_parse_int(
                source.get("YUZIN_DAILY_USER_REQUEST_LIMIT"), 250, minimum=1
            ),
            monthly_user_request_limit=_parse_int(
                source.get("YUZIN_MONTHLY_USER_REQUEST_LIMIT"), 5_000, minimum=1
            ),
            daily_user_token_limit=_parse_int(
                source.get("YUZIN_DAILY_USER_TOKEN_LIMIT"), 120_000, minimum=100
            ),
            monthly_user_token_limit=_parse_int(
                source.get("YUZIN_MONTHLY_USER_TOKEN_LIMIT"), 2_000_000, minimum=100
            ),
            cors_allowed_origins=_parse_csv(
                source.get("YUZIN_CORS_ALLOWED_ORIGINS"),
                ("https://yuzin.app",),
            ),
            log_private_content=False,
            groq_api_key=(source.get("GROQ_API_KEY") or "").strip(),
            groq_enabled=_parse_bool(source.get("YUZIN_GROQ_ENABLED"), True),
            groq_base_url=(
                source.get("YUZIN_GROQ_BASE_URL") or "https://api.groq.com/openai/v1"
            ).strip().rstrip("/"),
            groq_default_model=default_groq_model,
            groq_allowed_models=allowed_groq_models,
            groq_connect_timeout_seconds=_parse_float(
                source.get("YUZIN_GROQ_CONNECT_TIMEOUT_SECONDS"), 5.0, minimum=0.05
            ),
            groq_timeout_seconds=_parse_float(
                source.get("YUZIN_GROQ_TIMEOUT_SECONDS"), 25.0, minimum=0.05
            ),
            groq_max_retries=max(
                0, min(_parse_int(source.get("YUZIN_GROQ_MAX_RETRIES"), 1, minimum=0), 2)
            ),
            groq_retry_backoff_base_seconds=_parse_float(
                source.get("YUZIN_GROQ_RETRY_BACKOFF_BASE_SECONDS"), 0.25, minimum=0.01
            ),
            groq_retry_max_wait_seconds=_parse_float(
                source.get("YUZIN_GROQ_RETRY_MAX_WAIT_SECONDS"), 3.0, minimum=0.05
            ),
            groq_default_temperature=groq_temp,
            groq_default_max_output_tokens=min(
                _parse_int(source.get("YUZIN_GROQ_MAX_OUTPUT_TOKENS"), 1024, minimum=32),
                32_768,
            ),
            eval_allow_live_provider_calls=_parse_bool(
                source.get("YUZIN_EVAL_ALLOW_LIVE_PROVIDER_CALLS"), False
            ),
            eval_max_cases_per_run=_parse_int(
                source.get("YUZIN_EVAL_MAX_CASES_PER_RUN"), 27, minimum=1
            ),
            eval_max_requests_per_run=_parse_int(
                source.get("YUZIN_EVAL_MAX_REQUESTS_PER_RUN"), 30, minimum=1
            ),
            openai_api_key=(source.get("OPENAI_API_KEY") or "").strip(),
            openai_enabled=_parse_bool(source.get("YUZIN_OPENAI_ENABLED"), True),
            openai_base_url=(
                source.get("YUZIN_OPENAI_BASE_URL") or "https://api.openai.com/v1"
            ).strip().rstrip("/"),
            openai_default_model=(
                source.get("YUZIN_OPENAI_MODEL") or "gpt-4o-mini"
            ).strip(),
            openai_allowed_models=_parse_csv(
                source.get("YUZIN_OPENAI_ALLOWED_MODELS"),
                ("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o"),
            ),
            anthropic_api_key=(source.get("ANTHROPIC_API_KEY") or "").strip(),
            anthropic_enabled=_parse_bool(source.get("YUZIN_ANTHROPIC_ENABLED"), True),
            anthropic_base_url=(
                source.get("YUZIN_ANTHROPIC_BASE_URL") or "https://api.anthropic.com/v1"
            ).strip().rstrip("/"),
            anthropic_default_model=(
                source.get("YUZIN_ANTHROPIC_MODEL") or "claude-3-5-sonnet-20241022"
            ).strip(),
            anthropic_allowed_models=_parse_csv(
                source.get("YUZIN_ANTHROPIC_ALLOWED_MODELS"),
                ("claude-3-5-sonnet-20241022", "claude-3-5-haiku-20241022"),
            ),
            teacher_timeout_seconds=_parse_float(
                source.get("YUZIN_TEACHER_TIMEOUT_SECONDS"), 20.0, minimum=0.1
            ),
            teacher_max_output_tokens=min(
                _parse_int(source.get("YUZIN_TEACHER_MAX_OUTPUT_TOKENS"), 1024, minimum=64),
                8_192,
            ),
            teacher_max_retries=max(
                0, min(_parse_int(source.get("YUZIN_TEACHER_MAX_RETRIES"), 1, minimum=0), 2)
            ),
            teacher_daily_budget_usd=_parse_float(
                source.get("YUZIN_TEACHER_DAILY_BUDGET_USD"), 1.50, minimum=0.0
            ),
            teacher_monthly_budget_usd=_parse_float(
                source.get("YUZIN_TEACHER_MONTHLY_BUDGET_USD"), 25.0, minimum=0.0
            ),
            teacher_max_daily_requests=_parse_int(
                source.get("YUZIN_TEACHER_MAX_DAILY_REQUESTS"), 20, minimum=0
            ),
            teacher_scheduler_enabled=_parse_bool(
                source.get("YUZIN_TEACHER_SCHEDULER_ENABLED"), False
            ),
            teacher_scheduler_hour_utc=max(
                0, min(_parse_int(source.get("YUZIN_TEACHER_SCHEDULER_HOUR_UTC"), 2, minimum=0), 23)
            ),
            teacher_scheduler_minute_utc=max(
                0, min(_parse_int(source.get("YUZIN_TEACHER_SCHEDULER_MINUTE_UTC"), 0, minimum=0), 59)
            ),
            teacher_scheduler_max_duration_seconds=_parse_float(
                source.get("YUZIN_TEACHER_SCHEDULER_MAX_DURATION_SECONDS"), 120.0, minimum=1.0
            ),
            teacher_scheduler_retry_limit=max(
                0, min(_parse_int(source.get("YUZIN_TEACHER_SCHEDULER_RETRY_LIMIT"), 1, minimum=0), 3)
            ),
        )
