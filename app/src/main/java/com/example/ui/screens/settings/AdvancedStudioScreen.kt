package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiUsageSnapshot
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.studio.AdvancedStudioCatalog
import com.example.ui.screens.studio.AdvancedStudioMapper
import com.example.ui.screens.studio.StudioAdaptiveBody
import com.example.ui.screens.studio.StudioBoundaryBanner
import com.example.ui.screens.studio.StudioHealthBadge
import com.example.ui.screens.studio.StudioHealthState
import com.example.ui.screens.studio.StudioSection
import com.example.ui.screens.studio.StudioSectionSwitcherBar
import com.example.ui.screens.studio.StudioTopAppBar
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdvancedStudioScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onNavigateToTrainingLab: () -> Unit,
    onNavigateToKnowledgeStudio: () -> Unit = {},
    onNavigateToEvaluations: () -> Unit = {},
    onNavigateToMemories: () -> Unit = {},
    onNavigateToConversationIntel: () -> Unit = {},
    onNavigateToAgentIntel: () -> Unit = {},
    onNavigateToModelOrchestration: () -> Unit = {},
    onNavigateToResearchIntel: () -> Unit = {},
    onNavigateToTeacherCouncil: () -> Unit = {},
    onNavigateToModelAdaptation: () -> Unit = {},
    onSelectStudioSection: ((StudioSection) -> Unit)? = null
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsStateWithLifecycle()
    val safeDiagnostics by viewModel.safeDiagnostics.collectAsStateWithLifecycle()
    val aiUsage by viewModel.aiUsageSnapshot.collectAsStateWithLifecycle()
    val knowledgeState by viewModel.knowledgeStudioState.collectAsStateWithLifecycle()
    val trainingState by viewModel.trainingLabState.collectAsStateWithLifecycle()
    val behaviourState by viewModel.behaviourTrainingState.collectAsStateWithLifecycle()
    val evalState by viewModel.studioEvaluationState.collectAsStateWithLifecycle()
    val memoryStatus by viewModel.memoryIntelligenceStatus.collectAsStateWithLifecycle()
    val convIntelSnapshot by viewModel.conversationIntelDiagnostics.collectAsStateWithLifecycle()
    val agentDiagnostics by viewModel.agentDiagnostics.collectAsStateWithLifecycle()
    val modelOrchDiagnostics by viewModel.modelOrchestrationDiagnostics.collectAsStateWithLifecycle()
    val researchDiagnostics by viewModel.researchDiagnostics.collectAsStateWithLifecycle()
    val teacherCouncilDiagnostics by viewModel.teacherCouncilDiagnostics.collectAsStateWithLifecycle()
    val modelAdaptationDiagnostics by viewModel.modelAdaptationDiagnostics.collectAsStateWithLifecycle()
    val specializedDiagnostics by viewModel.specializedDiagnostics.collectAsStateWithLifecycle()
    val specializedEvalDev by viewModel.specializedEvalDev.collectAsStateWithLifecycle()
    val specializedEvalHeldOut by viewModel.specializedEvalHeldOut.collectAsStateWithLifecycle()
    val reasoningCodingDiagnostics by viewModel.reasoningCodingDiagnostics.collectAsStateWithLifecycle()
    val reasoningEvalDev by viewModel.reasoningEvalDev.collectAsStateWithLifecycle()
    val reasoningEvalHeldOut by viewModel.reasoningEvalHeldOut.collectAsStateWithLifecycle()
    val personalizationDiagnostics by viewModel.personalizationDiagnostics.collectAsStateWithLifecycle()
    val personalizationPrefs by viewModel.personalizationPreferences.collectAsStateWithLifecycle()
    val proactiveGovernancePrefs by viewModel.proactiveGovernancePrefs.collectAsStateWithLifecycle()
    val governedSuggestions by viewModel.governedSuggestions.collectAsStateWithLifecycle()
    val trackedGoals by viewModel.trackedGoalsAndCommitments.collectAsStateWithLifecycle()
    val personalizationEvalDev by viewModel.personalizationEvalDev.collectAsStateWithLifecycle()
    val personalizationEvalHeldOut by viewModel.personalizationEvalHeldOut.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshSafeDiagnostics()
        viewModel.refreshSpecializedIntelligence()
        viewModel.refreshReasoningCoding()
        viewModel.refreshPersonalization()
    }

    val summary = remember(
        knowledgeState,
        trainingState,
        behaviourState,
        safeDiagnostics,
        latestDiagnostic,
        isNetworkOnline
    ) {
        AdvancedStudioMapper.summarizeOverview(
            knowledgeUiState = knowledgeState,
            trainingUiState = trainingState,
            behaviourUiState = behaviourState,
            diagnostics = safeDiagnostics,
            latestDiagnostic = latestDiagnostic,
            isNetworkOnline = isNetworkOnline
        )
    }

    val handleSectionSelect: (StudioSection) -> Unit = { section ->
        if (onSelectStudioSection != null) {
            onSelectStudioSection(section)
        } else {
            when (section) {
                StudioSection.OVERVIEW -> Unit
                StudioSection.KNOWLEDGE -> onNavigateToKnowledgeStudio()
                StudioSection.TRAINING -> onNavigateToTrainingLab()
                StudioSection.EVALUATION -> onNavigateToEvaluations()
                StudioSection.DIAGNOSTICS -> onNavigateToDiagnostics()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Advanced Studio",
                subtitle = "Knowledge • Training Lab • Diagnostics",
                titleTestTag = "advanced_studio_screen_title",
                backTestTag = "advanced_studio_back_btn",
                backContentDescription = "Back to Settings",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { windowSize, horizontalPad ->
            StudioSectionSwitcherBar(
                activeSection = StudioSection.OVERVIEW,
                onSelectSection = handleSectionSelect
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                YuzinStatusBanner(
                    title = "Technical & Experimental Workspace",
                    message = "Everyday conversation and companion preferences stay in Settings. Studio manages local RAG knowledge, training curation, diagnostics, and token caps.",
                    severity = YuzinBannerSeverity.INFO
                )

                StudioBoundaryBanner(
                    title = "Retrieval vs. Model Training Separation",
                    body = "Knowledge Studio grounds Yuzin replies via local Hybrid RAG without changing weights. Training Lab curates datasets, behaviour examples, and cloud fine-tuning governance."
                )

                YuzinSectionHeader(
                    title = "Studio Workspaces",
                    subtitle = "Live state from local Room v16 registries and on-device diagnostics"
                )

                StudioWorkspacesGrid(
                    windowSize = windowSize,
                    summary = summary,
                    evalBadge = evalState.overallState.label,
                    evalSummary = evalState.statusDetail,
                    onOpenKnowledge = onNavigateToKnowledgeStudio,
                    onOpenTraining = onNavigateToTrainingLab,
                    onOpenEvaluations = onNavigateToEvaluations,
                    onOpenDiagnostics = onNavigateToDiagnostics
                )

                StudioWorkspaceEntryCard(
                    title = "Memory Intelligence",
                    subtitle = "${memoryStatus.activeCount} active • ${memoryStatus.pendingApprovalCount} pending • ${memoryStatus.openConflictCount} conflicts",
                    description = "Consent-gated conversational recall (${memoryStatus.retrievalMode.label}), conflict resolution & retention policies. Separate from Knowledge Studio and Training Lab.",
                    icon = Icons.Rounded.AutoAwesome,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    healthState = when (memoryStatus.engineState) {
                        com.example.domain.memory.MemoryEngineState.DISABLED -> StudioHealthState.DEGRADED
                        com.example.domain.memory.MemoryEngineState.FAILED,
                        com.example.domain.memory.MemoryEngineState.UNAVAILABLE -> StudioHealthState.UNAVAILABLE
                        com.example.domain.memory.MemoryEngineState.ACTIVE -> StudioHealthState.HEALTHY
                        else -> StudioHealthState.UNKNOWN
                    },
                    badgeLabel = memoryStatus.engineState.label,
                    testTag = "studio_entry_memory_intelligence",
                    onClick = onNavigateToMemories
                )

                StudioWorkspaceEntryCard(
                    title = "Conversation & Emotion Intel",
                    subtitle = if (convIntelSnapshot.status == "active") {
                        "${convIntelSnapshot.lastEmotion.displayLabel} • ${convIntelSnapshot.lastEffectiveLanguage} • ${convIntelSnapshot.lastRecommendedTone.displayLabel}"
                    } else {
                        "Spec v${convIntelSnapshot.specVersion} • Calibration & Tone Adaptation"
                    },
                    description = "Cautious emotional signal recognition, inline/manual corrections, multilingual Hindi/Hinglish calibration, voice spacing & context budget isolation.",
                    icon = Icons.Rounded.AutoAwesome,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    healthState = if (convIntelSnapshot.lastTelemetry.degradedSubsystems.isNotEmpty()) {
                        StudioHealthState.DEGRADED
                    } else if (convIntelSnapshot.status == "active") {
                        StudioHealthState.HEALTHY
                    } else {
                        StudioHealthState.UNKNOWN
                    },
                    badgeLabel = if (convIntelSnapshot.status == "active") convIntelSnapshot.lastAssessmentState.displayLabel else "Ready",
                    testTag = "studio_entry_conversation_intelligence",
                    onClick = onNavigateToConversationIntel
                )

                StudioWorkspaceEntryCard(
                    title = "Agent & Action Orchestration",
                    subtitle = "${agentDiagnostics.availableToolsCount}/${agentDiagnostics.registeredToolsCount} tools • ${agentDiagnostics.pendingConfirmationCount} pending • ${agentDiagnostics.failedOrPartialTaskCount} partial/failed",
                    description = "Bounded multi-step planning, explicit human-gated risk confirmation, tool availability verification, redacted audit trail & offline safety evaluations.",
                    icon = Icons.Rounded.Hub,
                    accentColor = MaterialTheme.colorScheme.primary,
                    healthState = when {
                        agentDiagnostics.failedOrPartialTaskCount > 0 -> StudioHealthState.DEGRADED
                        agentDiagnostics.registeredToolsCount > 0 -> StudioHealthState.HEALTHY
                        else -> StudioHealthState.UNKNOWN
                    },
                    badgeLabel = agentDiagnostics.safetyPolicyStatus,
                    testTag = "studio_entry_agent_orchestration",
                    onClick = onNavigateToAgentIntel
                )

                val geminiAvailable = modelOrchDiagnostics.providerStatuses.any {
                    it.providerId == "gemini" && it.isAvailable
                }
                StudioWorkspaceEntryCard(
                    title = "Model Orchestration",
                    subtitle = "${modelOrchDiagnostics.providerStatuses.size} providers • ${modelOrchDiagnostics.modelProfiles.size} models • Gemini Locked",
                    description = "Unified provider registry (Gemini, Groq staging, OpenAI & Local slots), verified capability profiles, deterministic routing policy & offline evals.",
                    icon = Icons.Rounded.Hub,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    healthState = if (geminiAvailable) StudioHealthState.HEALTHY else StudioHealthState.UNKNOWN,
                    badgeLabel = if (modelOrchDiagnostics.automaticSwitchingAllowed) "Unlocked" else "Gemini Locked",
                    testTag = "studio_entry_model_orchestration",
                    onClick = onNavigateToModelOrchestration
                )

                val availableAdapters = researchDiagnostics.adapters.count { it.available }
                StudioWorkspaceEntryCard(
                    title = "Research Intelligence",
                    subtitle = "$availableAdapters/${researchDiagnostics.adapters.size} adapters • ${researchDiagnostics.totalResearchTasks} tasks • ${researchDiagnostics.pendingProposals.size} proposals",
                    description = "Source-grounded web/doc investigation, source quality scoring, conflict & freshness verification, Knowledge review gate & research evals.",
                    icon = Icons.Rounded.Public,
                    accentColor = MaterialTheme.colorScheme.primary,
                    healthState = when {
                        researchDiagnostics.failedTasksCount > 0 -> StudioHealthState.DEGRADED
                        availableAdapters > 0 -> StudioHealthState.HEALTHY
                        else -> StudioHealthState.UNKNOWN
                    },
                    badgeLabel = if (researchDiagnostics.pendingProposals.isNotEmpty()) {
                        "${researchDiagnostics.pendingProposals.size} Pending"
                    } else {
                        "Grounded"
                    },
                    testTag = "studio_entry_research_intelligence",
                    onClick = onNavigateToResearchIntel
                )

                val configuredTeachers = teacherCouncilDiagnostics.teachers.count {
                    it.runtimeState == com.example.domain.orchestration.ProviderRuntimeState.AVAILABLE
                }
                StudioWorkspaceEntryCard(
                    title = "Teacher Council",
                    subtitle = "$configuredTeachers/${teacherCouncilDiagnostics.teachers.size} configured • ${teacherCouncilDiagnostics.candidates.size} candidates • Scheduler ${teacherCouncilDiagnostics.schedulerStatus.lifecycleState.label}",
                    description = "Multi-teacher comparison, quality review queue, 13-category curation, human-gated model promotion & daily learning budget guardrails.",
                    icon = Icons.Rounded.AutoAwesome,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    healthState = if (configuredTeachers > 0) StudioHealthState.HEALTHY else StudioHealthState.UNKNOWN,
                    badgeLabel = if (configuredTeachers > 0) "Active" else "Not Configured",
                    testTag = "studio_entry_teacher_council",
                    onClick = onNavigateToTeacherCouncil
                )

                StudioWorkspaceEntryCard(
                    title = "Model Adaptation",
                    subtitle = "${modelAdaptationDiagnostics.modelCatalog.size} open models • ${modelAdaptationDiagnostics.experiments.size} experiments • ${modelAdaptationDiagnostics.candidates.size} candidates",
                    description = "Train/val split prep, open-weight compatibility, LoRA/QLoRA vs RAG strategy, hardware & cost feasibility, 17-dim eval & human promotion.",
                    icon = Icons.Rounded.Science,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    healthState = if (modelAdaptationDiagnostics.realWeightTrainingExecuted) StudioHealthState.HEALTHY else StudioHealthState.UNKNOWN,
                    badgeLabel = if (modelAdaptationDiagnostics.realWeightTrainingExecuted) "Adapted" else "Dry-Run Ready",
                    testTag = "studio_entry_model_adaptation",
                    onClick = onNavigateToModelAdaptation
                )

                StudioRecentActivityCard(activities = summary.recentActivities)

                val observabilitySnapshot = remember(
                    latestDiagnostic,
                    safeDiagnostics,
                    teacherCouncilDiagnostics,
                    researchDiagnostics,
                    memoryStatus,
                    modelAdaptationDiagnostics,
                    personalizationEvalDev,
                    personalizationEvalHeldOut,
                    reasoningEvalDev,
                    specializedEvalDev
                ) {
                    val activeTeachers = teacherCouncilDiagnostics.teachers.count {
                        it.runtimeState == com.example.domain.orchestration.ProviderRuntimeState.AVAILABLE
                    }
                    val activeResearchAdapters = researchDiagnostics.adapters.count { it.available }
                    com.example.domain.observability.IntelligenceObservabilityHub.buildSnapshot(
                        geminiLiveVerified = latestDiagnostic?.isLiveVerified == true,
                        geminiConfigured = safeDiagnostics.firebaseInitialized,
                        groqConfigured = false,
                        teacherCouncilActiveCount = activeTeachers,
                        knowledgeEngineAvailable = true,
                        researchAdapterAvailableCount = activeResearchAdapters,
                        memoryEngineActive = memoryStatus.engineState == com.example.domain.memory.MemoryEngineState.ACTIVE,
                        personalizationActive = true,
                        realTrainingInfraConfigured = modelAdaptationDiagnostics.realWeightTrainingExecuted,
                        evaluationExecuted = (personalizationEvalDev != null && personalizationEvalHeldOut != null) ||
                            reasoningEvalDev != null || specializedEvalDev != null,
                        schedulerActive = teacherCouncilDiagnostics.schedulerStatus.lifecycleState.name.equals("RUNNING", ignoreCase = true)
                    )
                }

                com.example.ui.screens.studio.IntelligenceHealthPhase50Card(
                    snapshot = observabilitySnapshot
                )

                com.example.ui.screens.studio.SpecializedIntelligencePhase44Card(
                    diagnostics = specializedDiagnostics,
                    devEval = specializedEvalDev,
                    heldOutEval = specializedEvalHeldOut,
                    onRefresh = { viewModel.refreshSpecializedIntelligence() },
                    onRunEvaluations = { viewModel.runSpecializedEvaluations() }
                )

                com.example.ui.screens.studio.ReasoningCodingPhase45Card(
                    diagnostics = reasoningCodingDiagnostics,
                    devEval = reasoningEvalDev,
                    heldOutEval = reasoningEvalHeldOut,
                    onRefresh = { viewModel.refreshReasoningCoding() },
                    onRunEvaluations = { viewModel.runReasoningCodingEvaluationsAsync() }
                )

                com.example.ui.screens.studio.PersonalizationPhase46Card(
                    diagnostics = personalizationDiagnostics,
                    preferences = personalizationPrefs,
                    governancePrefs = proactiveGovernancePrefs,
                    suggestions = governedSuggestions,
                    goals = trackedGoals,
                    devEval = personalizationEvalDev,
                    heldOutEval = personalizationEvalHeldOut,
                    onRefresh = { viewModel.refreshPersonalization() },
                    onUpdateGovernance = { viewModel.updateProactiveGovernancePrefs(it) },
                    onDismissSuggestion = { viewModel.dismissGovernedSuggestion(it) },
                    onSnoozeSuggestion = { viewModel.snoozeGovernedSuggestion(it) },
                    onFeedback = { kind, prefId, sugId ->
                        viewModel.submitPersonalizationFeedback(kind, prefId, sugId)
                    },
                    onRunEvaluations = { viewModel.runPersonalizationEvaluations() }
                )

                AiBudgetAndTelemetrySection(
                    usage = aiUsage,
                    onSelectBudgetMode = { mode ->
                        viewModel.setAiBudgetPolicy(mode, aiUsage.allowDeepBlazeModel)
                    },
                    onToggleDeepBlazeModel = { enabled ->
                        viewModel.setAiBudgetPolicy(aiUsage.budgetMode, enabled)
                    },
                    onResetCounters = {
                        viewModel.resetAiUsageStats()
                        Toast.makeText(context, "AI usage counters reset", Toast.LENGTH_SHORT).show()
                    }
                )

                StudioFutureReadinessCard()

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
private fun StudioWorkspacesGrid(
    windowSize: YuzinWindowSize,
    summary: com.example.ui.screens.studio.StudioOverviewSummary,
    evalBadge: String,
    evalSummary: String,
    onOpenKnowledge: () -> Unit,
    onOpenTraining: () -> Unit,
    onOpenEvaluations: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_overview_status_grid"),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
    ) {
        if (windowSize == YuzinWindowSize.COMPACT) {
            StudioWorkspaceEntryCard(
                title = "Knowledge Studio",
                subtitle = summary.knowledgeSummary,
                description = "Document library, 12-stage ingestion, live source scaffolds & RAG retrieval testing.",
                icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                accentColor = MaterialTheme.colorScheme.primary,
                healthState = summary.knowledgeState,
                badgeLabel = summary.knowledgeBadge,
                testTag = "studio_entry_knowledge_studio",
                onClick = onOpenKnowledge
            )
            StudioWorkspaceEntryCard(
                title = "Training Lab",
                subtitle = summary.trainingSummary,
                description = "Datasets, behaviour examples, evaluations, experiments, models & cloud GPU governance.",
                icon = Icons.Rounded.Science,
                accentColor = MaterialTheme.colorScheme.secondary,
                healthState = summary.trainingState,
                badgeLabel = summary.trainingBadge,
                testTag = "settings_training_lab_entry",
                onClick = onOpenTraining
            )
            StudioWorkspaceEntryCard(
                title = "AI Connectivity & Diagnostics",
                subtitle = summary.diagnosticsSummary,
                description = "8 readiness checks, categorized health view, live Gemini/voice probes & safe report.",
                icon = Icons.Rounded.Hub,
                accentColor = MaterialTheme.colorScheme.tertiary,
                healthState = summary.diagnosticsState,
                badgeLabel = summary.diagnosticsBadge,
                testTag = "settings_ai_diagnostics_entry",
                onClick = onOpenDiagnostics
            )
            StudioWorkspaceEntryCard(
                title = "Evaluation & Reliability",
                subtitle = evalSummary,
                description = "9-category benchmarks, 10-dimension scoring, fault-injection reliability & human approval gate.",
                icon = Icons.AutoMirrored.Rounded.FactCheck,
                accentColor = MaterialTheme.colorScheme.primary,
                healthState = StudioHealthState.UNKNOWN,
                badgeLabel = evalBadge,
                testTag = "studio_entry_evaluations",
                onClick = onOpenEvaluations
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                StudioWorkspaceEntryCard(
                    title = "Knowledge Studio",
                    subtitle = summary.knowledgeSummary,
                    description = "Document library, ingestion, indexing config & RAG testing.",
                    icon = Icons.AutoMirrored.Rounded.LibraryBooks,
                    accentColor = MaterialTheme.colorScheme.primary,
                    healthState = summary.knowledgeState,
                    badgeLabel = summary.knowledgeBadge,
                    testTag = "studio_entry_knowledge_studio",
                    onClick = onOpenKnowledge,
                    modifier = Modifier.weight(1f)
                )
                StudioWorkspaceEntryCard(
                    title = "Training Lab",
                    subtitle = summary.trainingSummary,
                    description = "Datasets, behaviour curation, evals & cloud GPU governance.",
                    icon = Icons.Rounded.Science,
                    accentColor = MaterialTheme.colorScheme.secondary,
                    healthState = summary.trainingState,
                    badgeLabel = summary.trainingBadge,
                    testTag = "settings_training_lab_entry",
                    onClick = onOpenTraining,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                StudioWorkspaceEntryCard(
                    title = "AI Connectivity & Diagnostics",
                    subtitle = summary.diagnosticsSummary,
                    description = "8 categorized system checks, live Firebase AI Logic probe, voice & mic test, and redacted export.",
                    icon = Icons.Rounded.Hub,
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    healthState = summary.diagnosticsState,
                    badgeLabel = summary.diagnosticsBadge,
                    testTag = "settings_ai_diagnostics_entry",
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.weight(1f)
                )
                StudioWorkspaceEntryCard(
                    title = "Evaluation & Reliability",
                    subtitle = evalSummary,
                    description = "Curated benchmarks, 14 reliability scenarios, Groq comparison & human promotion gate.",
                    icon = Icons.AutoMirrored.Rounded.FactCheck,
                    accentColor = MaterialTheme.colorScheme.primary,
                    healthState = StudioHealthState.UNKNOWN,
                    badgeLabel = evalBadge,
                    testTag = "studio_entry_evaluations",
                    onClick = onOpenEvaluations,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StudioWorkspaceEntryCard(
    title: String,
    subtitle: String,
    description: String,
    icon: ImageVector,
    accentColor: Color,
    healthState: StudioHealthState,
    badgeLabel: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = YuzinComponentShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.42f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .clip(YuzinComponentShapes.Card)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(YuzinTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StudioHealthBadge(state = healthState, labelOverride = badgeLabel)
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = subtitle,
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StudioRecentActivityCard(
    activities: List<com.example.ui.screens.studio.StudioActivityItem>
) {
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
    YuzinSurfaceCard(
        modifier = Modifier.testTag("studio_recent_activity_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Recent Studio Activity",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (activities.isEmpty()) {
            Text(
                text = "No Knowledge ingestion jobs, training experiments, governance audits, or live diagnostics probes recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("studio_recent_activity_empty")
            )
        } else {
            activities.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${item.source} • ${item.title}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.detail} (${dateFmt.format(Date(item.timestampMillis))})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StudioHealthBadge(state = item.state)
                }
            }
        }
    }
}

@Composable
private fun StudioFutureReadinessCard() {
    YuzinSurfaceCard(
        modifier = Modifier.testTag("studio_future_readiness_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Upcoming Intelligence Architecture",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = "Foundational schemas and owner-isolated pipelines prepared for upcoming milestones (informational readiness only):",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AdvancedStudioCatalog.upcomingReadinessItems.forEachIndexed { idx, item ->
            if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_future_${item.id}"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    YuzinBadge(
                        label = item.targetMilestone,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = item.stateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = item.architectureNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun AiBudgetAndTelemetrySection(
    usage: AiUsageSnapshot,
    onSelectBudgetMode: (AiBudgetMode) -> Unit,
    onToggleDeepBlazeModel: (Boolean) -> Unit,
    onResetCounters: () -> Unit
) {
    val semantic = YuzinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
        YuzinSectionHeader(
            title = "AI Intelligence & Usage Budget",
            subtitle = "Controls model routing efficiency, token caps, and smart caching locally per account."
        )

        YuzinSurfaceCard(
            modifier = Modifier.testTag("ai_budget_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiBudgetMode.entries.forEach { mode ->
                    val isSelected = usage.budgetMode == mode
                    val shortLabel = when (mode) {
                        AiBudgetMode.ECONOMY -> "Economy"
                        AiBudgetMode.BALANCED -> "Balanced"
                        AiBudgetMode.HIGH -> "High"
                    }
                    Surface(
                        shape = YuzinComponentShapes.Chip,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.75.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(YuzinComponentShapes.Chip)
                            .clickable { onSelectBudgetMode(mode) }
                            .testTag("ai_budget_btn_${mode.name}")
                    ) {
                        BoxCompatCenter {
                            Text(
                                text = shortLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            LinearProgressIndicator(
                progress = { usage.dailyUsageRatio.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(YuzinComponentShapes.Pill),
                color = if (usage.isHardBudgetExceeded) semantic.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerLow
            )

            TelemetryLine(
                label = "Daily & Monthly Usage",
                value = "Today: ${usage.todayTokens}/${usage.budgetMode.dailyTokenLimit} tokens (${usage.todayRequests} calls, ${usage.cacheHitsToday} cache hits) • Month: ${usage.monthlyTokens} tokens"
            )
            TelemetryLine(
                label = "Last Model & Route",
                value = "${usage.lastModelUsed} • ${usage.lastTaskCategory} (${usage.lastLatencyMs} ms)"
            )
            TelemetryLine(
                label = "Live Research Metrics",
                value = "Searches=${usage.researchCallsToday} • Verified=${usage.groundedTurnsToday} • Ungrounded Fallbacks=${usage.searchFallbacksToday}"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = "Deep STEM Tier (gemini-4-argon)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Requires Firebase Blaze billing. Leave OFF for free Spark tier (uses gemini-3.8-flash).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = usage.allowDeepBlazeModel,
                    onCheckedChange = onToggleDeepBlazeModel,
                    modifier = Modifier.testTag("toggle_deep_blaze_model")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onResetCounters,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reset_ai_usage_btn")
                ) {
                    Text("Reset Token Counters")
                }
            }
        }
    }
}

@Composable
private fun BoxCompatCenter(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun TelemetryLine(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
