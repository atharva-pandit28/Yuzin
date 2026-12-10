from __future__ import annotations

import math
import time
from typing import Callable, Protocol, Sequence

from app.knowledge.models import EmbeddingBatchResult, EmbeddingStatus


class EmbeddingProviderInterface(Protocol):
    @property
    def provider_id(self) -> str:
        ...

    @property
    def model_id(self) -> str | None:
        ...

    @property
    def dimension(self) -> int | None:
        ...

    def status(self) -> tuple[EmbeddingStatus, str]:
        ...

    def embed_texts(self, texts: Sequence[str], *, batch_size: int = 16) -> EmbeddingBatchResult:
        ...


class UnconfiguredEmbeddingProvider:
    """
    Truthful default embedding provider when no embedding model/endpoint is configured.
    Note: Groq provides LLM text generation and does NOT provide an embedding endpoint
    in Phase 32; therefore backend retrieval honestly defaults to KEYWORD_ONLY.
    """

    def __init__(self, reason: str | None = None) -> None:
        self._reason = reason or (
            "No embedding provider is configured (Groq supplies text generation only; "
            "retrieval runs truthfully in KEYWORD_ONLY mode)."
        )

    @property
    def provider_id(self) -> str:
        return "none"

    @property
    def model_id(self) -> str | None:
        return None

    @property
    def dimension(self) -> int | None:
        return None

    def status(self) -> tuple[EmbeddingStatus, str]:
        return EmbeddingStatus.NOT_CONFIGURED, self._reason

    def embed_texts(self, texts: Sequence[str], *, batch_size: int = 16) -> EmbeddingBatchResult:
        _ = batch_size
        return EmbeddingBatchResult(
            vectors=tuple(None for _ in texts),
            status=EmbeddingStatus.NOT_CONFIGURED,
            provider_id=self.provider_id,
            model_id=None,
            dimension=None,
            reason=self._reason,
            latency_ms=0,
        )


def _validate_vector(raw: Sequence[float], expected_dim: int) -> tuple[float, ...]:
    if len(raw) != expected_dim:
        raise ValueError(f"Embedding dimension mismatch: expected {expected_dim}, got {len(raw)}.")
    cleaned: list[float] = []
    norm_sq = 0.0
    for val in raw:
        f = float(val)
        if not math.isfinite(f):
            raise ValueError("Non-finite value (NaN/Inf) in embedding vector.")
        cleaned.append(f)
        norm_sq += f * f
    if norm_sq <= 0.0:
        raise ValueError("Zero-norm embedding vector rejected.")
    norm = math.sqrt(norm_sq)
    return tuple(v / norm for v in cleaned)


class CallableEmbeddingProvider:
    """
    Bounded, retry-aware adapter wrapping an injected real or test embedding callable.
    Validates finite values, exact vector dimension, L2 normalization, and truthful availability.
    """

    def __init__(
        self,
        *,
        provider_id: str,
        model_id: str,
        dimension: int,
        embed_fn: Callable[[list[str]], list[list[float] | tuple[float, ...]]],
        max_retries: int = 2,
    ) -> None:
        self._provider_id = provider_id.strip() or "custom_embedder"
        self._model_id = model_id.strip() or "unknown-embedding-model"
        self._dimension = max(1, int(dimension))
        self._embed_fn = embed_fn
        self._max_retries = max(0, int(max_retries))
        self._last_status = EmbeddingStatus.AVAILABLE
        self._last_reason = f"{self._provider_id}:{self._model_id} ready ({self._dimension}d)."

    @property
    def provider_id(self) -> str:
        return self._provider_id

    @property
    def model_id(self) -> str | None:
        return self._model_id

    @property
    def dimension(self) -> int | None:
        return self._dimension

    def status(self) -> tuple[EmbeddingStatus, str]:
        return self._last_status, self._last_reason

    def embed_texts(self, texts: Sequence[str], *, batch_size: int = 16) -> EmbeddingBatchResult:
        items = list(texts)
        if not items:
            return EmbeddingBatchResult(
                vectors=(),
                status=self._last_status,
                provider_id=self._provider_id,
                model_id=self._model_id,
                dimension=self._dimension,
                reason=self._last_reason,
                latency_ms=0,
            )

        started = time.monotonic()
        safe_batch = max(1, min(int(batch_size), 64))
        vectors_out: list[tuple[float, ...]] = []
        last_exc: Exception | None = None

        for offset in range(0, len(items), safe_batch):
            batch = items[offset : offset + safe_batch]
            batch_vecs: list[tuple[float, ...]] | None = None
            for attempt in range(self._max_retries + 1):
                try:
                    raw_batch = self._embed_fn(batch)
                    if len(raw_batch) != len(batch):
                        raise ValueError(f"Expected {len(batch)} vectors, got {len(raw_batch)}.")
                    batch_vecs = [_validate_vector(vec, self._dimension) for vec in raw_batch]
                    break
                except (TimeoutError, ConnectionError) as exc:
                    last_exc = exc
                    if attempt >= self._max_retries:
                        self._last_status = EmbeddingStatus.TEMPORARILY_UNAVAILABLE
                        self._last_reason = f"Embedding provider temporarily unavailable: {type(exc).__name__}"
                except Exception as exc:
                    last_exc = exc
                    self._last_status = EmbeddingStatus.FAILED
                    self._last_reason = f"Embedding generation failed: {type(exc).__name__}"
                    break
            if batch_vecs is None:
                elapsed_ms = int((time.monotonic() - started) * 1000)
                return EmbeddingBatchResult(
                    vectors=tuple(None for _ in items),
                    status=self._last_status,
                    provider_id=self._provider_id,
                    model_id=self._model_id,
                    dimension=self._dimension,
                    reason=f"{self._last_reason} ({last_exc})",
                    latency_ms=elapsed_ms,
                )
            vectors_out.extend(batch_vecs)

        self._last_status = EmbeddingStatus.AVAILABLE
        self._last_reason = f"{self._provider_id}:{self._model_id} operational ({self._dimension}d)."
        elapsed_ms = int((time.monotonic() - started) * 1000)
        return EmbeddingBatchResult(
            vectors=tuple(vectors_out),
            status=EmbeddingStatus.AVAILABLE,
            provider_id=self._provider_id,
            model_id=self._model_id,
            dimension=self._dimension,
            reason=self._last_reason,
            latency_ms=elapsed_ms,
        )
