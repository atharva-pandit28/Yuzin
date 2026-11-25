# Yuzin Phase 24 — AI Training Lab Cloud Architecture & Setup Guide

> **Deployment Honesty Notice:** This document defines Yuzin's modular, provider-independent cloud architecture for AI Training Lab (Phase 24). **No cloud GPU workers, Cloud Run orchestrators, GCS buckets, or Cloud SQL instances have been deployed yet.** The Android application operates locally with Room metadata persistence and truthful `NOT_CONFIGURED` / `WORKER_NOT_CONFIGURED` / `DISCONNECTED` diagnostics until you provision the cloud resources below.

---

## 1. Strategic Principles

- **Cloud-First Training, Lightweight Android Client:** Zero large model weights, GGUF/Safetensors binaries, or native C++/CUDA training libraries are ever bundled in the Android APK.
- **Open-Weight Model Ecosystem:** Targets open-weight families (e.g., Llama 3.1, Qwen 2.5, Mistral, Gemma 2) using PEFT (`LoRA`, `QLoRA`), `SFT`, and future `CONTINUED_PRETRAINING` on cloud GPUs, alongside Firebase AI Logic (`gemini-3.8-flash` / `gemini-3.5-flash-lite`) for general live inference.
- **Balanced Budget Governance:** Training execution is **disabled by default**, requires explicit per-job user confirmation, enforces monthly and per-job spend caps, and uses spot/preemptible GPU instances when a worker is attached.
- **Provider-Independent Abstraction:** The Android app interacts strictly through modular interfaces (`TrainingCloudBackendClient`, `ObjectStorageProvider`, `TrainingWorkerProvider`, `EvaluationRunner`, `AdaptiveModelOrchestrator`).

---

## 2. Layered System Architecture

```text
+-------------------------------------------------------------------------+
| Android Client (com.aistudio.yuzin.kmzrt)                               |
|  - TrainingLabScreen (Guest Read-Only / Owner / Lab Admin RBAC)         |
|  - Local Room Cache (AppDatabase v14: datasets, models, jobs, audit)    |
|  - SafeDiagnostics (8 Training Lab Checks, redacted export)             |
|  - Google Sign-In (CredentialManager + Firebase Auth ID Token)          |
+--------------------------+-------------------------------+--------------+
                           | HTTPS (Bearer Firebase ID Token)
                           v                               | Signed HTTPS PUT/GET
+--------------------------+--------------+                v
| Orchestrator Control API                |     +-------------------------+
| (Recommended: Cloud Run stateless HTTPS |---->| Cloud Object Storage    |
|  service; upgradeable to GKE later)     |     | (GCS Bucket:            |
|  - Verifies Firebase Auth + App Check   |     |  yuzin-lab-artifacts)   |
|  - Enforces RBAC & budget limits        |     |  - datasets/raw/        |
|  - Issues time-limited V4 Signed URLs   |     |  - datasets/processed/  |
|  - Records immutable audit trail        |     |  - models/adapters/     |
+--------------------------+--------------+     |  - evals/reports/       |
                           |                    +------------+------------+
            +--------------+--------------+                  ^
            |                             |                  |
            v                             v                  |
+-----------+-------------+   +-----------+-----------+      |
| Metadata Store          |   | Async Job Queue       |      |
| - Phase 24: Firestore   |   | Cloud Tasks / PubSub  |      |
|   (/users/{uid}/...)    |   | - Idempotent retries  |      |
| - Phase 25+: Cloud SQL  |   | - Timeout enforcement |      |
|   Postgres + pgvector   |   +-----------+-----------+      |
+-------------------------+               |                  |
                                          v                  |
                              +-----------+-----------+      |
                              | Cloud GPU Worker Pool |------+
                              | (Scale-to-Zero Spot)  |
                              | Cloud Run GPU (L4) or |
                              | Vertex AI / Modal /   |
                              | RunPod Serverless     |
                              +-----------------------+
```

---

## 3. Infrastructure Trade-off Evaluation (Balanced Budget)

| Component | Recommended (Phase 24–25) | Alternative | Rationale |
| :--- | :--- | :--- | :--- |
| **Control API** | **Cloud Run (stateless)** | GKE Autopilot / Standard | Zero idle cost, fast deployments, built-in HTTPS + IAM. Migrate to GKE only for persistent multi-node clusters. |
| **Object Storage** | **Google Cloud Storage (GCS)** with V4 Signed URLs | S3-compatible R2 / MinIO | Native GCP IAM integration, lifecycle rules (auto-archive old checkpoints), short-lived signed upload/download URLs without embedding keys in APK. |
| **Metadata Store** | **Firestore** (Phase 24 user-scoped) + **Cloud SQL Postgres + `pgvector`** (Phase 25 corpus/KG) | Firestore-only | Firestore gives instant Android offline/auth rules parity; Cloud SQL + `pgvector` handles high-throughput relational joins, billing ledgers, and vector RAG at Phase 25. |
| **Job Queue** | **Cloud Tasks** (HTTP dispatch to worker) + **Pub/Sub** (telemetry/log events) | Redis / Celery | Managed serverless retries, rate limiting, and dead-letter queues with near-zero cost at low volume. |
| **GPU Workers** | **Scale-to-zero Spot L4 (24GB) / A10G / Cloud Run GPU** or Vertex Custom Jobs | Always-on VM / A100 cluster | QLoRA 4-bit fine-tuning of 7B–9B open-weight models fits comfortably on 1x L4 24GB (~$0.55–$0.85/hr spot) and scales strictly to 0 when idle. |
| **Secrets & Logs** | **GCP Secret Manager** + **Cloud Logging** | `.env` on VM | Strict separation: HF read tokens, webhook secrets, and service account keys live ONLY in Secret Manager, never in Android `BuildConfig` or Firestore. |

---

## 4. Security & Privacy Architecture

1. **Authentication & RBAC:**
   - Every mutation verifies a valid Firebase Auth ID token (`request.auth.uid`).
   - Roles:
     - `GUEST_READ_ONLY`: Can inspect educational architecture, capabilities, and status definitions locally; **blocked from all mutations and cloud training calls**.
     - `USER_OWNER`: Can manage their own dataset metadata, request scoped uploads, and inspect their own jobs.
     - `LAB_ADMIN`: Authorized admin accounts (e.g., project owner) required to approve shared datasets, configure global worker endpoints, promote/deploy models, alter global budget caps, and enable billable training runs.
2. **Private Conversation Consent Gate:**
   - User chat logs and memories are **excluded from training datasets by default**.
   - Any dataset typed `CONVERSATION_OPTIN` must have `privateConversationOptInConfirmed == true` AND global `allowPrivateConversationTrainingOptIn == true`, plus PII/secret scrubbing before upload.
3. **Signed URL & Upload Hygiene:**
   - Upload validation enforces allowlisted formats (`PDF`, `DOCX`, `TXT`, `CSV`, `JSON`, `JSONL`, `MARKDOWN`), max file size (`50 MB` client cap), sanitized filenames, and SHA-256 checksum verification.
   - Signed URLs are strictly short-lived (`<= 15 min`), HTTPS-only, and scrubbed from diagnostic reports (`?Signature=...`, tokens, emails, UIDs redacted).
4. **Firestore Security Rules Parity:**
   - Training collections live strictly under `/users/{userId}/training_*` with `isOwner(userId)`, server timestamp validation, schema allowlists (`hasOnly` / `hasAll`), and immutable ownership fields.

---

## 5. Phase 25 & Phase 26 Forward Compatibility

- **Phase 25 (Knowledge Ingestion, RAG & Knowledge Graph):**
  - `DatasetIngestionPreparer` prepares chunking/provenance manifests (`KnowledgeCorpusManifest`) linked directly to `UniversalKnowledgeEngine.KnowledgeDomain` (20 domains) and `SemanticKnowledgeRetriever`.
  - `KnowledgeLabBridge` provides real overlap/deduplication checks against existing curated offline knowledge entries and deterministic retrieval benchmarking.
- **Phase 26 (Fine-Tuning, Evaluation & Multi-Provider Orchestration):**
  - `AdaptiveModelOrchestrator` integrates with `AiTaskClassifier` and `ModelConfigRegistry` so future deployed open-weight endpoints (`vLLM` / `Cloud Run GPU` / `Together` / `Firebase AI Logic`) can share capability descriptors, cost/latency SLAs, fallback chains, and conversation context envelopes without rebuilding the chat engine.

---

## 6. Manual Cloud Provisioning Steps (Required Before Live Cloud Execution)

To transition from Phase 24 local foundation to live cloud training:

1. **Enable GCP APIs** in project `gen-lang-client-0148336519`:
   ```bash
   gcloud services enable run.googleapis.com storage.googleapis.com \
     cloudtasks.googleapis.com pubsub.googleapis.com \
     secretmanager.googleapis.com logging.googleapis.com
   ```
2. **Provision Artifact Storage Bucket** (private, uniform bucket-level access, no public read):
   ```bash
   gsutil mb -l us-central1 -b on gs://yuzin-lab-artifacts-gen-lang-client-0148336519
   ```
3. **Deploy Control API (Cloud Run)** implementing:
   - `GET /health`
   - `POST /v1/uploads/signed-url` (validates Firebase ID token + App Check + size/mime)
   - `POST /v1/jobs` (enforces budget policy, enqueues Cloud Task)
   - `POST /v1/jobs/{jobId}/cancel`
   - `GET /v1/jobs/{jobId}`
4. **Deploy GPU Worker Image** (Hugging Face `transformers` + `peft` + `bitsandbytes` + `trl`) on Cloud Run GPU (L4) or Vertex AI Custom Job, triggered solely by authenticated Cloud Tasks service account.
5. **Deploy Updated Firestore Rules** (`firebase deploy --only firestore:rules`) for `/users/{userId}/training_*` subcollections.
6. **Configure Android App Endpoints**: Enter the deployed Cloud Run Orchestrator HTTPS URL inside the Training Lab Settings/Cloud Infra dialog (never commit production worker URLs or private keys into source code).
