package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AuthState
import com.example.domain.knowledge.studio.KnowledgeTrainingExporter
import com.example.domain.training.TrainingLabLoadState
import com.example.domain.training.TrainingLabUiState
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.studio.StudioAdaptiveBody
import com.example.ui.screens.studio.StudioRoleBadge
import com.example.ui.screens.studio.StudioSection
import com.example.ui.screens.studio.StudioSectionSwitcherBar
import com.example.ui.screens.studio.StudioTopAppBar
import com.example.ui.screens.studio.TrainingLabEvaluationsSection
import com.example.ui.screens.studio.TrainingLabGovernanceSection
import com.example.ui.screens.studio.TrainingLabInfraSection
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

enum class TrainingLabTab(val id: String, val label: String, val focusedLabel: String = label) {
    OVERVIEW("overview", "Overview"),
    KNOWLEDGE("knowledge", "Knowledge Library"),
    INTELLIGENCE("intelligence", "RAG Intelligence"),
    BEHAVIOUR("behaviour", "Behaviour", "Examples"),
    INGESTION("ingestion", "Ingest & Feeds"),
    DATASETS("datasets", "Datasets"),
    MODELS("models", "Models", "Models & Config"),
    JOBS("jobs", "Training Jobs", "Experiments"),
    INFRA("infra", "Cloud Infra"),
    EVALS("evals", "Evaluations", "Evaluation"),
    HISTORY("history", "Governance & Logs", "Governance");

    companion object {
        val FOCUSED_TABS = listOf(
            OVERVIEW,
            DATASETS,
            BEHAVIOUR,
            EVALS,
            JOBS,
            MODELS,
            INFRA,
            HISTORY
        )
    }
}

@Composable
fun TrainingLabScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {},
    onNavigateToKnowledgeStudio: (() -> Unit)? = null,
    onSelectStudioSection: ((StudioSection) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val labState by viewModel.trainingLabState.collectAsStateWithLifecycle()
    val knowledgeState by viewModel.knowledgeStudioState.collectAsStateWithLifecycle()
    val behaviourState by viewModel.behaviourTrainingState.collectAsStateWithLifecycle()

    val isFocusedMode = onNavigateToKnowledgeStudio != null
    val visibleTabs = remember(isFocusedMode) {
        if (isFocusedMode) TrainingLabTab.FOCUSED_TABS else TrainingLabTab.entries
    }

    var selectedTab by remember { mutableStateOf(TrainingLabTab.OVERVIEW) }
    var showRegisterDatasetDialog by remember { mutableStateOf(false) }
    var showRegisterModelDialog by remember { mutableStateOf(false) }
    var showCreateJobDialog by remember { mutableStateOf(false) }
    var showEditPolicyDialog by remember { mutableStateOf(false) }
    var showEndpointsDialog by remember { mutableStateOf(false) }
    var showImportKnowledgeDialog by remember { mutableStateOf(false) }
    var showExportKnowledgeDialog by remember { mutableStateOf(false) }
    var showRegisterLiveSourceDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        viewModel.refreshTrainingLabDiagnostics()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "AI Training Lab",
                subtitle = "Datasets • Behaviour Examples • Evaluations • Governance",
                titleTestTag = "training_lab_title",
                backTestTag = "training_lab_back_btn",
                backContentDescription = "Back to Advanced Studio",
                onBack = onBack,
                actions = {
                    StudioRoleBadge(
                        role = labState.role,
                        testTag = "training_lab_role_badge"
                    )
                    IconButton(
                        onClick = { viewModel.refreshTrainingLabDiagnostics() },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("training_lab_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh Training Lab",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { _, horizontalPad ->
            if (onSelectStudioSection != null) {
                StudioSectionSwitcherBar(
                    activeSection = StudioSection.TRAINING,
                    onSelectSection = onSelectStudioSection
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                visibleTabs.forEach { tab ->
                    val isSelected = tab == selectedTab
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        label = {
                            Text(
                                text = if (isFocusedMode) tab.focusedLabel else tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("training_tab_${tab.id}")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                TrainingLabStateBanners(
                    state = labState,
                    onSignIn = onNavigateToSignIn,
                    onDismissBanner = { viewModel.clearTrainingLabBanner() }
                )

                knowledgeState.lastBanner?.let { kbMsg ->
                    YuzinStatusBanner(
                        title = if (knowledgeState.isLastBannerError) "Knowledge Studio Notice" else "Knowledge Studio Updated",
                        message = kbMsg,
                        severity = if (knowledgeState.isLastBannerError) YuzinBannerSeverity.ERROR else YuzinBannerSeverity.SUCCESS,
                        onDismiss = { viewModel.clearKnowledgeStudioBanner() },
                        modifier = Modifier.testTag("knowledge_studio_banner")
                    )
                }

                behaviourState.lastBanner?.let { bhMsg ->
                    YuzinStatusBanner(
                        title = if (behaviourState.isLastBannerError) "Behaviour Curation Notice" else "Behaviour Curation Updated",
                        message = bhMsg,
                        severity = if (behaviourState.isLastBannerError) YuzinBannerSeverity.ERROR else YuzinBannerSeverity.SUCCESS,
                        onDismiss = { viewModel.clearBehaviourTrainingBanner() },
                        modifier = Modifier.testTag("behaviour_training_banner")
                    )
                }

                when (val load = labState.loadState) {
                    TrainingLabLoadState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp)
                                .testTag("training_lab_loading"),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    is TrainingLabLoadState.Error -> {
                        TrainingLabErrorStateCard(
                            message = load.message,
                            isPermissionDenied = load.isPermissionDenied,
                            onSignIn = onNavigateToSignIn,
                            onRetry = { viewModel.refreshTrainingLabDiagnostics() }
                        )
                    }
                    TrainingLabLoadState.Ready -> {
                        when (selectedTab) {
                            TrainingLabTab.OVERVIEW -> TrainingLabOverviewSection(
                                state = labState,
                                onSelectTab = { selectedTab = it },
                                onOpenEndpoints = { showEndpointsDialog = true },
                                onNavigateToKnowledgeStudio = onNavigateToKnowledgeStudio
                            )
                            TrainingLabTab.KNOWLEDGE -> KnowledgeLibrarySection(
                                state = knowledgeState,
                                onOpenImport = { showImportKnowledgeDialog = true },
                                onOpenExport = { showExportKnowledgeDialog = true },
                                onSearchChange = { viewModel.updateKnowledgeSearchQuery(it) },
                                onSelectDomain = { viewModel.selectKnowledgeDomainFilter(it) },
                                onSelectLanguage = { viewModel.selectKnowledgeLanguageFilter(it) },
                                onApproveDoc = { viewModel.approveKnowledgeDocument(it) },
                                onRejectDoc = { viewModel.rejectKnowledgeDocument(it) },
                                onReprocessDoc = { viewModel.reprocessKnowledgeDocument(it) },
                                onDeleteDoc = { viewModel.deleteKnowledgeDocument(it) }
                            )
                            TrainingLabTab.INTELLIGENCE -> KnowledgeIntelligenceSection(
                                state = knowledgeState,
                                onUpdateRagConfig = { viewModel.updateKnowledgeRagConfig(it) },
                                onRunEvaluation = { viewModel.runKnowledgeIntelligenceEvaluation() },
                                onClearGaps = { viewModel.clearKnowledgeGaps() }
                            )
                            TrainingLabTab.BEHAVIOUR -> BehaviourTrainingSection(
                                state = behaviourState,
                                onSearchChange = { viewModel.updateBehaviourSearchQuery(it) },
                                onSelectCategory = { viewModel.selectBehaviourCategoryFilter(it) },
                                onSelectLanguage = { viewModel.selectBehaviourLanguageFilter(it) },
                                onSelectReviewStatus = { viewModel.selectBehaviourReviewFilter(it) },
                                onCreateExample = { instr, base, pref, lang, cat, chars, notes ->
                                    viewModel.createBehaviourExample(instr, base, pref, lang, cat, chars, notes)
                                },
                                onUpdateExample = { id, instr, pref, cat, lang, chars, notes ->
                                    viewModel.updateBehaviourExample(id, instr, pref, cat, lang, chars, notes)
                                },
                                onApproveExample = { viewModel.approveBehaviourExample(it) },
                                onRejectExample = { id, reason -> viewModel.rejectBehaviourExample(id, reason) },
                                onDeleteExample = { viewModel.deleteBehaviourExample(it) },
                                onPromoteFeedback = { id, optIn, cat -> viewModel.promoteFeedbackToBehaviourExample(id, optIn, cat) },
                                onDeleteFeedback = { viewModel.deleteBehaviourFeedback(it) },
                                onCreateDatasetVersion = { n, d, v, m -> viewModel.createBehaviourDatasetVersion(n, d, v, m) },
                                onDeleteDataset = { viewModel.deleteBehaviourDataset(it) },
                                onUpdateConsent = { viewModel.updateBehaviourConsentSettings(it) },
                                onExportDataset = { fmt, dsId -> viewModel.exportBehaviourDataset(fmt, dsId) },
                                onSignInClick = onNavigateToSignIn
                            )
                            TrainingLabTab.INGESTION -> KnowledgeIngestionAndFeedsSection(
                                state = knowledgeState,
                                onOpenImport = { showImportKnowledgeDialog = true },
                                onCancelJob = { viewModel.cancelKnowledgeIngestion(it) },
                                onRetryJob = { viewModel.retryKnowledgeIngestion(it) },
                                onOpenRegisterLiveSource = { showRegisterLiveSourceDialog = true },
                                onProbeLiveSource = { viewModel.probeLiveInfoSource(it) },
                                onTogglePauseLiveSource = { viewModel.toggleLiveInfoSourcePause(it) },
                                onDeleteLiveSource = { viewModel.deleteLiveInfoSource(it) }
                            )
                            TrainingLabTab.DATASETS -> TrainingLabDatasetsSection(
                                state = labState,
                                onOpenRegisterDialog = { showRegisterDatasetDialog = true },
                                onTransitionLifecycle = { id, status ->
                                    viewModel.transitionTrainingDatasetLifecycle(id, status)
                                }
                            )
                            TrainingLabTab.MODELS -> TrainingLabModelsSection(
                                state = labState,
                                onOpenRegisterModel = { showRegisterModelDialog = true },
                                onLoadStarterCatalog = { viewModel.loadStarterTrainingModelCatalog() },
                                onTransitionLifecycle = { id, ver, status ->
                                    viewModel.transitionTrainingModelLifecycle(id, ver, status)
                                },
                                onRollbackModel = { id, ver ->
                                    viewModel.rollbackTrainingModelVersion(id, ver)
                                }
                            )
                            TrainingLabTab.JOBS -> TrainingLabJobsSection(
                                state = labState,
                                onOpenCreateJob = { showCreateJobDialog = true },
                                onCancelJob = { jobId -> viewModel.cancelTrainingJob(jobId) }
                            )
                            TrainingLabTab.INFRA -> TrainingLabInfraSection(
                                state = labState,
                                onRefresh = { viewModel.refreshTrainingLabDiagnostics() },
                                onConfigureEndpoints = { showEndpointsDialog = true },
                                onCopyReport = {
                                    scope.launch {
                                        val report = viewModel.buildTrainingLabDiagnosticsReport()
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Yuzin Training Lab Report", report))
                                        Toast.makeText(context, "Copied redacted Training Lab report", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            )
                            TrainingLabTab.EVALS -> TrainingLabEvaluationsSection(
                                state = labState,
                                onRunLocalBenchmark = { viewModel.runTrainingLabLocalRetrievalBenchmark() }
                            )
                            TrainingLabTab.HISTORY -> TrainingLabGovernanceSection(
                                state = labState,
                                onEditPolicy = { showEditPolicyDialog = true }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showRegisterDatasetDialog) {
        RegisterDatasetDialog(
            onDismiss = { showRegisterDatasetDialog = false },
            onSubmit = { req ->
                viewModel.registerTrainingDataset(
                    name = req.name,
                    description = req.description,
                    subject = req.subject,
                    domain = req.domain,
                    datasetType = req.datasetType,
                    language = req.language,
                    source = req.source,
                    provenance = req.provenance,
                    license = req.license,
                    fileNameOrPath = req.fileNameOrPath,
                    fileFormat = req.fileFormat,
                    fileSizeBytes = req.fileSizeBytes,
                    recordCount = req.recordCount,
                    version = req.version,
                    privacyClassification = req.privacyClassification,
                    privateConversationOptInConfirmed = req.privateOptInConfirmed,
                    sampleContentForScan = req.sampleText
                )
                showRegisterDatasetDialog = false
            }
        )
    }

    if (showRegisterModelDialog) {
        RegisterModelDialog(
            onDismiss = { showRegisterModelDialog = false },
            onSubmit = { req ->
                viewModel.registerTrainingModel(
                    modelId = req.modelId,
                    name = req.name,
                    provider = req.provider,
                    architecture = req.architecture,
                    parameterCount = req.parameterCount,
                    modelFormat = req.modelFormat,
                    quantization = req.quantization,
                    contextWindow = req.contextWindow,
                    license = req.license,
                    sourceRepository = req.sourceRepository,
                    version = req.version,
                    parentModelId = req.parentModelId,
                    parentModelVersion = req.parentModelVersion,
                    fineTuningMethod = req.fineTuningMethod
                )
                showRegisterModelDialog = false
            }
        )
    }

    if (showCreateJobDialog) {
        CreateTrainingJobDialog(
            models = labState.models,
            datasets = labState.datasets,
            onDismiss = { showCreateJobDialog = false },
            onSubmit = { req ->
                viewModel.submitTrainingJob(
                    jobName = req.jobName,
                    baseModelId = req.baseModelId,
                    baseModelVersion = req.baseModelVersion,
                    datasetRefs = req.datasetRefs,
                    method = req.method,
                    hardwareProfile = req.hardwareProfile,
                    hyperparameters = req.hyperparameters,
                    userConfirmedBillableAction = req.confirmedBillable
                )
                showCreateJobDialog = false
            }
        )
    }

    if (showEditPolicyDialog) {
        EditTrainingPolicyDialog(
            current = labState.budgetPolicy,
            onDismiss = { showEditPolicyDialog = false },
            onSave = { updated ->
                viewModel.updateTrainingBudgetPolicy(updated)
                showEditPolicyDialog = false
            }
        )
    }

    if (showEndpointsDialog) {
        ConfigureCloudEndpointsDialog(
            current = labState.infraMonitor.config,
            onDismiss = { showEndpointsDialog = false },
            onSave = { cfg ->
                viewModel.updateTrainingCloudEndpoints(cfg)
                showEndpointsDialog = false
            }
        )
    }

    if (showImportKnowledgeDialog) {
        ImportKnowledgeDocumentDialog(
            onDismiss = { showImportKnowledgeDialog = false },
            onIngestUri = { uri, fileName, metadata ->
                viewModel.ingestKnowledgeDocumentUri(uri, metadata, fileName)
                showImportKnowledgeDialog = false
            },
            onIngestBytes = { bytes, fileName, mime, metadata ->
                viewModel.ingestKnowledgeDocumentBytes(bytes, fileName, mime, metadata)
                showImportKnowledgeDialog = false
            }
        )
    }

    if (showExportKnowledgeDialog) {
        ExportKnowledgeCorpusDialog(
            latestBundle = knowledgeState.latestExportBundle,
            eligibleDocCount = knowledgeState.documents.count {
                KnowledgeTrainingExporter.isDocumentEligibleForTrainingExport(it).first
            },
            onDismiss = { showExportKnowledgeDialog = false },
            onGenerateExport = { fmt ->
                viewModel.exportKnowledgeCorpus(fmt)
            }
        )
    }

    if (showRegisterLiveSourceDialog) {
        RegisterLiveInfoSourceDialog(
            onDismiss = { showRegisterLiveSourceDialog = false },
            onSubmit = { name, cat, url, lic, refreshM, limitHr, slaM, reqKey ->
                viewModel.registerLiveInfoSource(name, cat, url, lic, refreshM, limitHr, slaM, reqKey)
                showRegisterLiveSourceDialog = false
            }
        )
    }
}

@Composable
private fun TrainingLabStateBanners(
    state: TrainingLabUiState,
    onSignIn: () -> Unit,
    onDismissBanner: () -> Unit
) {
    if (!state.isNetworkOnline) {
        YuzinStatusBanner(
            title = "Offline Mode",
            message = "Local registry metadata works; cloud probes & remote sync are paused.",
            severity = YuzinBannerSeverity.WARNING,
            modifier = Modifier.testTag("training_lab_offline_banner")
        )
    }

    if (state.authState !is AuthState.SignedIn) {
        YuzinStatusBanner(
            title = "Guest Read-Only Mode",
            message = "Architecture, metrics, and diagnostics are visible. Google Sign-In is required to register datasets or manage jobs.",
            severity = YuzinBannerSeverity.INFO,
            modifier = Modifier.testTag("training_lab_guest_banner"),
            actionLabel = "Sign In",
            onActionClick = onSignIn
        )
    }

    state.lastOperationBanner?.let { bannerText ->
        YuzinStatusBanner(
            title = if (state.isLastOperationError) "Training Lab Notice" else "Training Lab Updated",
            message = bannerText,
            severity = if (state.isLastOperationError) YuzinBannerSeverity.ERROR else YuzinBannerSeverity.SUCCESS,
            onDismiss = onDismissBanner,
            modifier = Modifier.testTag("training_lab_banner")
        )
    }
}

@Composable
private fun TrainingLabErrorStateCard(
    message: String,
    isPermissionDenied: Boolean,
    onSignIn: () -> Unit,
    onRetry: () -> Unit
) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(
        containerColor = semantic.errorContainer,
        borderColor = semantic.error,
        modifier = Modifier.testTag(if (isPermissionDenied) "training_lab_permission_denied_card" else "training_lab_error_card")
    ) {
        Text(
            text = if (isPermissionDenied) "Authorization Required" else "Training Lab State Error",
            color = semantic.error,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = message,
            color = semantic.onErrorContainer,
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isPermissionDenied) {
                Button(onClick = onSignIn, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Sign In")
                }
            }
            OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Retry")
            }
        }
    }
}
