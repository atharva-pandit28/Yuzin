package com.example.ui.screens.studio

import com.example.BuildConfig
import com.example.data.model.AuthState
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.training.TrainingLabCheckStatus
import com.example.domain.training.TrainingLabUiState
import com.example.domain.training.TrainingRole
import com.example.domain.training.behaviour.BehaviourTrainingUiState
import com.example.domain.training.behaviour.TrainingReadinessStatus
import com.example.util.DiagnosticCheckStatus
import com.example.util.SafeDiagnosticsSnapshot
import java.util.Locale

enum class StudioSection(val id: String, val label: String, val tag: String) {
    OVERVIEW("overview", "Overview", "studio_nav_overview"),
    KNOWLEDGE("knowledge", "Knowledge", "studio_nav_knowledge"),
    TRAINING("training", "Training", "studio_nav_training"),
    EVALUATION("evaluation", "Evaluations", "studio_nav_evaluation"),
    DIAGNOSTICS("diagnostics", "Diagnostics", "studio_nav_diagnostics")
}

enum class StudioHealthState(val label: String) {
    HEALTHY("Healthy"),
    DEGRADED("Degraded"),
    UNAVAILABLE("Unavailable"),
    UNKNOWN("Unknown")
}

data class StudioActivityItem(
    val id: String,
    val source: String,
    val title: String,
    val detail: String,
    val timestampMillis: Long,
    val state: StudioHealthState
)

data class StudioOverviewSummary(
    val knowledgeState: StudioHealthState,
    val knowledgeBadge: String,
    val knowledgeSummary: String,
    val trainingState: StudioHealthState,
    val trainingBadge: String,
    val trainingSummary: String,
    val diagnosticsState: StudioHealthState,
    val diagnosticsBadge: String,
    val diagnosticsSummary: String,
    val recentActivities: List<StudioActivityItem>
)

data class DiagnosticCategoryModel(
    val id: String,
    val title: String,
    val state: StudioHealthState,
    val summary: String,
    val details: List<String>,
    val guidance: String? = null
)

data class TeacherCouncilProviderSpec(
    val id: String,
    val displayName: String,
    val roleSummary: String,
    val statusLabel: String = "Not configured",
    val governanceRules: List<String>
)

data class FutureIntelligenceReadinessItem(
    val id: String,
    val title: String,
    val targetMilestone: String,
    val stateLabel: String,
    val architectureNote: String
)

object AdvancedStudioCatalog {
    val teacherCouncilSpecs: List<TeacherCouncilProviderSpec> = listOf(
        TeacherCouncilProviderSpec(
            id = "teacher_openai",
            displayName = "OpenAI Teacher Integration",
            roleSummary = "Future candidate critique, reasoning verification & synthetic preference pair generation.",
            statusLabel = "Not configured",
            governanceRules = listOf(
                "Requires explicit human approval before storing curated examples",
                "Strict blind evaluation against baseline without self-grading bias",
                "Monthly API spend caps enforced; zero silent weight auto-deploy"
            )
        ),
        TeacherCouncilProviderSpec(
            id = "teacher_claude",
            displayName = "Claude Teacher Integration",
            roleSummary = "Future safety boundary review, multilingual nuance calibration & long-context audit.",
            statusLabel = "Not configured",
            governanceRules = listOf(
                "PII redaction required prior to any future teacher invocation",
                "Blind A/B preference scoring with explicit owner opt-in gate",
                "Model promotion remains human-gated inside Training Lab"
            )
        )
    )

    val upcomingReadinessItems: List<FutureIntelligenceReadinessItem> = listOf(
        FutureIntelligenceReadinessItem(
            id = "knowledge_engine",
            title = "Knowledge Engine",
            targetMilestone = "Phase 28.9+",
            stateLabel = "Architectural Readiness",
            architectureNote = "Builds atop Knowledge Studio's approved chunks, RRF pipeline, and embedding health abstractions."
        ),
        FutureIntelligenceReadinessItem(
            id = "emotional_intelligence",
            title = "Emotional Intelligence",
            targetMilestone = "Upcoming",
            stateLabel = "Informational Only",
            architectureNote = "Future empathy calibration; separated cleanly from RAG retrieval and clinical claims."
        ),
        FutureIntelligenceReadinessItem(
            id = "memory_intelligence",
            title = "Memory Intelligence",
            targetMilestone = "Upcoming",
            stateLabel = "Informational Only",
            architectureNote = "Future owner-scoped autobiographical salience & forgetting curves anchored on Room v16."
        )
    )
}

object AdvancedStudioMapper {

    fun formatBytesCompact(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return "%.1f KB".format(Locale.US, kb)
        val mb = kb / 1024.0
        return "%.2f MB".format(Locale.US, mb)
    }

    fun summarizeOverview(
        knowledgeUiState: KnowledgeStudioUiState,
        trainingUiState: TrainingLabUiState,
        behaviourUiState: BehaviourTrainingUiState,
        diagnostics: SafeDiagnosticsSnapshot,
        latestDiagnostic: AiDiagnostic?,
        isNetworkOnline: Boolean
    ): StudioOverviewSummary {
        val kStats = knowledgeUiState.stats
        val embStatus = knowledgeUiState.intelligence.embeddingStatus
        val kState = when {
            kStats.failedQueueJobs > 0 -> StudioHealthState.DEGRADED
            embStatus == EmbeddingProviderStatus.AVAILABLE_VERIFIED -> StudioHealthState.HEALTHY
            embStatus == EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> StudioHealthState.DEGRADED
            else -> StudioHealthState.UNAVAILABLE
        }
        val embShort = when (embStatus) {
            EmbeddingProviderStatus.AVAILABLE_VERIFIED -> "Verified"
            EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> "Not configured"
            EmbeddingProviderStatus.UNAVAILABLE -> "Unavailable"
        }
        val kBadge = if (kStats.totalDocuments == 0) {
            "0 Docs"
        } else {
            "${kStats.approvedDocuments}/${kStats.totalDocuments} Approved"
        }
        val kSummary = "${kStats.approvedDocuments}/${kStats.totalDocuments} approved docs • ${kStats.publishedChunks} published chunks • Embeddings: $embShort"

        val infraHealth = trainingUiState.overview.infraHealth
        val tState = when (infraHealth) {
            TrainingLabCheckStatus.CONNECTED -> StudioHealthState.HEALTHY
            TrainingLabCheckStatus.NOT_CONFIGURED, TrainingLabCheckStatus.DEGRADED -> StudioHealthState.DEGRADED
            TrainingLabCheckStatus.DISCONNECTED,
            TrainingLabCheckStatus.UNAUTHORIZED,
            TrainingLabCheckStatus.ERROR -> StudioHealthState.UNAVAILABLE
        }
        val tBadge = when {
            infraHealth == TrainingLabCheckStatus.CONNECTED -> "Worker Ready"
            behaviourUiState.healthReport.fineTuningExecutionStatus == TrainingReadinessStatus.TRAINING_PROVIDER_NOT_CONFIGURED -> "Not Configured"
            else -> infraHealth.displayLabel
        }
        val tSummary = "${trainingUiState.overview.datasetCount} datasets • ${behaviourUiState.examples.size} behaviour examples • ${trainingUiState.models.size} models • Worker: ${infraHealth.displayLabel}"

        val actionRequiredCount = diagnostics.checks.count { it.status == DiagnosticCheckStatus.ACTION_REQUIRED }
        val warningCount = diagnostics.checks.count { it.status == DiagnosticCheckStatus.WARNING }
        val dState = when {
            actionRequiredCount > 0 -> StudioHealthState.UNAVAILABLE
            latestDiagnostic != null && !latestDiagnostic.isLiveVerified && latestDiagnostic.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE ->
                StudioHealthState.UNAVAILABLE
            warningCount > 0 || !isNetworkOnline -> StudioHealthState.DEGRADED
            latestDiagnostic?.isLiveVerified == true -> StudioHealthState.HEALTHY
            else -> StudioHealthState.HEALTHY
        }
        val dBadge = when {
            latestDiagnostic?.isLiveVerified == true -> "Connected"
            actionRequiredCount > 0 -> "$actionRequiredCount Action Needed"
            warningCount > 0 -> "$warningCount Warnings"
            !isNetworkOnline -> "Offline"
            else -> "Ready"
        }
        val dSummary = "${diagnostics.checks.size} checks (${actionRequiredCount} critical, $warningCount warnings) • Auth=${diagnostics.authMode}"

        val recent = buildRecentActivities(
            knowledgeUiState = knowledgeUiState,
            trainingUiState = trainingUiState,
            diagnostics = diagnostics,
            latestDiagnostic = latestDiagnostic
        )

        return StudioOverviewSummary(
            knowledgeState = kState,
            knowledgeBadge = kBadge,
            knowledgeSummary = kSummary,
            trainingState = tState,
            trainingBadge = tBadge,
            trainingSummary = tSummary,
            diagnosticsState = dState,
            diagnosticsBadge = dBadge,
            diagnosticsSummary = dSummary,
            recentActivities = recent
        )
    }

    fun buildRecentActivities(
        knowledgeUiState: KnowledgeStudioUiState,
        trainingUiState: TrainingLabUiState,
        diagnostics: SafeDiagnosticsSnapshot,
        latestDiagnostic: AiDiagnostic?
    ): List<StudioActivityItem> {
        val items = mutableListOf<StudioActivityItem>()

        knowledgeUiState.jobs.take(2).forEach { job ->
            val st = when (job.status.name) {
                "COMPLETED" -> StudioHealthState.HEALTHY
                "FAILED" -> StudioHealthState.UNAVAILABLE
                "CANCELLED" -> StudioHealthState.DEGRADED
                else -> StudioHealthState.DEGRADED
            }
            items.add(
                StudioActivityItem(
                    id = "kb_job_${job.jobId}",
                    source = "Knowledge Studio",
                    title = "Ingestion: ${job.fileName}",
                    detail = "${job.status.label} • Stage ${job.currentStage.order}/12 (${job.currentStage.label})",
                    timestampMillis = job.updatedAt,
                    state = st
                )
            )
        }

        trainingUiState.jobs.take(2).forEach { job ->
            val st = when (job.status.name) {
                "COMPLETED" -> StudioHealthState.HEALTHY
                "FAILED", "WORKER_NOT_CONFIGURED", "CANCELLED" -> StudioHealthState.DEGRADED
                else -> StudioHealthState.DEGRADED
            }
            items.add(
                StudioActivityItem(
                    id = "tr_job_${job.jobId}",
                    source = "Training Lab",
                    title = "Experiment: ${job.jobName}",
                    detail = "${job.status.label} • ${job.baseModelId}@${job.baseModelVersion}",
                    timestampMillis = job.updatedAt,
                    state = st
                )
            )
        }

        trainingUiState.auditEvents.take(2).forEach { ev ->
            items.add(
                StudioActivityItem(
                    id = "audit_${ev.eventId}",
                    source = "Governance",
                    title = "${ev.action} (${ev.targetType})",
                    detail = "${ev.outcome.name}: ${ev.reason}",
                    timestampMillis = ev.timestampMillis,
                    state = if (ev.outcome.name == "ALLOWED") StudioHealthState.HEALTHY else StudioHealthState.DEGRADED
                )
            )
        }

        if (latestDiagnostic != null && latestDiagnostic.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE) {
            items.add(
                StudioActivityItem(
                    id = "diag_probe_${latestDiagnostic.timestampMs}",
                    source = "Diagnostics",
                    title = latestDiagnostic.categoryDisplayName(),
                    detail = latestDiagnostic.userFriendlyReason(),
                    timestampMillis = latestDiagnostic.timestampMs,
                    state = if (latestDiagnostic.isLiveVerified) StudioHealthState.HEALTHY else StudioHealthState.UNAVAILABLE
                )
            )
        } else if (diagnostics.lastErrorCategory != "NONE" && diagnostics.lastErrorTimestampMillis != null) {
            items.add(
                StudioActivityItem(
                    id = "diag_err_${diagnostics.lastErrorTimestampMillis}",
                    source = "Diagnostics",
                    title = "Last Error Category",
                    detail = diagnostics.lastErrorCategory,
                    timestampMillis = diagnostics.lastErrorTimestampMillis,
                    state = StudioHealthState.DEGRADED
                )
            )
        }

        return items.sortedByDescending { it.timestampMillis }.take(5)
    }

    fun buildDiagnosticCategories(
        diagnostics: SafeDiagnosticsSnapshot,
        knowledgeUiState: KnowledgeStudioUiState,
        trainingUiState: TrainingLabUiState,
        latestDiagnostic: AiDiagnostic?
    ): List<DiagnosticCategoryModel> {
        val permDeniedCount = listOf(
            diagnostics.recordAudioGranted,
            diagnostics.postNotificationsGranted && diagnostics.osNotificationsEnabled,
            diagnostics.canScheduleExactAlarms
        ).count { !it }

        return listOf(
            DiagnosticCategoryModel(
                id = "app_health",
                title = "App Health & Runtime",
                state = StudioHealthState.HEALTHY,
                summary = "v${diagnostics.appVersionName} (${diagnostics.appVersionCode}) • ${diagnostics.buildType}",
                details = listOf(
                    "Package: ${diagnostics.packageId}",
                    "Android ${diagnostics.androidRelease} (SDK ${diagnostics.androidSdkInt})",
                    "Network Online: ${diagnostics.isNetworkOnline}"
                )
            ),
            DiagnosticCategoryModel(
                id = "backend_providers",
                title = "Backend & AI Providers",
                state = when {
                    !diagnostics.firebaseInitialized -> StudioHealthState.UNAVAILABLE
                    latestDiagnostic != null && !latestDiagnostic.isLiveVerified && latestDiagnostic.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE ->
                        StudioHealthState.UNAVAILABLE
                    latestDiagnostic?.isLiveVerified == true -> StudioHealthState.HEALTHY
                    else -> StudioHealthState.DEGRADED
                },
                summary = "Firebase=${if (diagnostics.firebaseInitialized) "Ready" else "Deferred"} • AI=${diagnostics.aiConnectionStatus}",
                details = listOf(
                    "Last Model: ${diagnostics.aiLastModelUsed} (${diagnostics.aiLastTaskCategory})",
                    "Budget Mode: ${diagnostics.aiBudgetMode} • Today: ${diagnostics.aiTodayTokens} tok",
                    "GPU Training Worker: ${trainingUiState.overview.infraHealth.displayLabel}"
                ),
                guidance = latestDiagnostic?.actionableGuidance?.takeIf { it.isNotBlank() }
            ),
            DiagnosticCategoryModel(
                id = "auth_sync",
                title = "Auth & Cloud Sync",
                state = when {
                    diagnostics.syncConflictCount > 0 -> StudioHealthState.DEGRADED
                    diagnostics.authMode == "SIGNED_IN" -> StudioHealthState.HEALTHY
                    else -> StudioHealthState.DEGRADED
                },
                summary = "Auth=${diagnostics.authMode} • Sync=${diagnostics.syncState}",
                details = listOf(
                    "App Check: ${diagnostics.appCheckProvider} (${diagnostics.appCheckTokenSource})",
                    "Pending Sync Changes: ${diagnostics.pendingSyncChangesCount}",
                    "Sync Conflicts: ${diagnostics.syncConflictCount}"
                )
            ),
            DiagnosticCategoryModel(
                id = "knowledge_system",
                title = "Knowledge & RAG System",
                state = when (knowledgeUiState.intelligence.embeddingStatus) {
                    EmbeddingProviderStatus.AVAILABLE_VERIFIED -> StudioHealthState.HEALTHY
                    EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> StudioHealthState.DEGRADED
                    EmbeddingProviderStatus.UNAVAILABLE -> StudioHealthState.UNAVAILABLE
                },
                summary = "${knowledgeUiState.stats.approvedDocuments} approved docs • ${diagnostics.ragApprovedLibraryChunksCount} indexed chunks",
                details = listOf(
                    "Embeddings: ${knowledgeUiState.intelligence.embeddingStatus.label}",
                    "Top-K: ${knowledgeUiState.intelligence.retrievalConfig.topK} • Gaps: ${diagnostics.ragKnowledgeGapsCount}",
                    "Live Feed Scaffolds: ${knowledgeUiState.liveSources.size} (All NOT_CONNECTED by default)"
                )
            ),
            DiagnosticCategoryModel(
                id = "voice_audio",
                title = "Voice & Audio Pipeline",
                state = if (diagnostics.recognitionFailureCount > diagnostics.recognitionSuccessCount && diagnostics.recognitionAttemptCount > 0) {
                    StudioHealthState.DEGRADED
                } else {
                    StudioHealthState.HEALTHY
                },
                summary = "Pipeline=${diagnostics.voicePipelineState} • TTS=${diagnostics.ttsEngineMode}",
                details = listOf(
                    "STT Provider: ${diagnostics.recognitionProvider} (On-device=${diagnostics.onDeviceRecognitionAvailable})",
                    "Speech Locale: ${diagnostics.selectedRecognitionLanguage} • Wake=${diagnostics.wakeServiceStatus}",
                    "TTS Speaking: ${diagnostics.ttsSpeakingState} • Last Reminder Playback=${diagnostics.lastPlaybackOutcome}"
                )
            ),
            DiagnosticCategoryModel(
                id = "database_storage",
                title = "Database & Storage",
                state = StudioHealthState.HEALTHY,
                summary = "Room v16 Active • Owner-Isolated Storage",
                details = listOf(
                    "Knowledge Storage: ${formatBytesCompact(knowledgeUiState.stats.storedSourceBytes)} / ${formatBytesCompact(knowledgeUiState.stats.storageQuotaBytes)}",
                    "Training Metadata: ${formatBytesCompact(trainingUiState.overview.localMetadataBytes)} (Zero bundled weights)",
                    "Pending Reminders: ${diagnostics.pendingRemindersCount} (Missed: ${diagnostics.missedRemindersCount}) • Active Timers: ${diagnostics.activeTimersCount}"
                )
            ),
            DiagnosticCategoryModel(
                id = "permissions",
                title = "Device Permissions",
                state = if (permDeniedCount > 0) StudioHealthState.DEGRADED else StudioHealthState.HEALTHY,
                summary = if (permDeniedCount == 0) "Core Voice & Alert Permissions Granted" else "$permDeniedCount Core Permission(s) Missing",
                details = listOf(
                    "Microphone (RECORD_AUDIO): ${if (diagnostics.recordAudioGranted) "Granted" else "Not granted"}",
                    "Notifications: ${if (diagnostics.postNotificationsGranted && diagnostics.osNotificationsEnabled) "Enabled" else "Blocked"} • LockScreen=${if (diagnostics.hideSensitiveReminderOnLockScreen) "Hidden" else "Visible"}",
                    "Exact Alarms: ${if (diagnostics.canScheduleExactAlarms) "Allowed" else "Restricted"} • RecoveryJob=${if (diagnostics.recoveryJobScheduled) "Active" else "Off"}"
                )
            ),
            DiagnosticCategoryModel(
                id = "recent_errors",
                title = "Recent Errors & Probes",
                state = if (diagnostics.lastErrorCategory == "NONE") StudioHealthState.HEALTHY else StudioHealthState.DEGRADED,
                summary = "Last Category: ${diagnostics.lastErrorCategory}",
                details = listOf(
                    "Last Recognition Error: ${diagnostics.lastRecognitionErrorLabel}",
                    "Live Probe Code: ${latestDiagnostic?.code?.name ?: "NOT_RUN"}",
                    "PII Redaction: Active (zero prompts, UIDs, or secrets included)"
                ),
                guidance = if (BuildConfig.DEBUG) "Debug diagnostics stay redacted across clipboard export." else null
            )
        )
    }

    fun roleLabel(role: TrainingRole): String = when (role) {
        TrainingRole.GUEST_READ_ONLY -> "Guest"
        TrainingRole.USER_OWNER -> "Owner"
        TrainingRole.LAB_ADMIN -> "Admin"
    }
}
