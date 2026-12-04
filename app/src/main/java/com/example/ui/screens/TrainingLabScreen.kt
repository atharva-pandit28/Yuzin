package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AuthState
import com.example.domain.training.TrainingLabLoadState
import com.example.domain.training.TrainingLabUiState
import com.example.domain.training.TrainingRole
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

enum class TrainingLabTab(val id: String, val label: String) {
    OVERVIEW("overview", "Overview"),
    KNOWLEDGE("knowledge", "Knowledge Library"),
    INTELLIGENCE("intelligence", "RAG Intelligence"),
    BEHAVIOUR("behaviour", "Behaviour"),
    INGESTION("ingestion", "Ingest & Feeds"),
    DATASETS("datasets", "Datasets"),
    MODELS("models", "Models"),
    JOBS("jobs", "Training Jobs"),
    INFRA("infra", "Cloud Infra"),
    EVALS("evals", "Evaluations"),
    HISTORY("history", "Governance & Logs")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainingLabScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalYuzinColors.current
    val labState by viewModel.trainingLabState.collectAsState()
    val knowledgeState by viewModel.knowledgeStudioState.collectAsState()
    val behaviourState by viewModel.behaviourTrainingState.collectAsState()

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
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Column {
                        Text(
                            text = "AI Training Lab",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            modifier = Modifier.testTag("training_lab_title")
                        )
                        Text(
                            text = "Cloud-first Open-Weight Foundation",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("training_lab_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = colors.textPrimary
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = roleBadgeColor(labState.role).copy(alpha = 0.14f),
                        border = BorderStroke(0.5.dp, roleBadgeColor(labState.role).copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("training_lab_role_badge")
                    ) {
                        Text(
                            text = when (labState.role) {
                                TrainingRole.GUEST_READ_ONLY -> "Guest"
                                TrainingRole.USER_OWNER -> "Owner"
                                TrainingRole.LAB_ADMIN -> "Admin"
                            },
                            color = roleBadgeColor(labState.role),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.refreshTrainingLabDiagnostics() },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("training_lab_refresh_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Training Lab", tint = colors.primary)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrainingLabTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium) },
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
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TrainingLabStateBanners(
                    state = labState,
                    onSignIn = onNavigateToSignIn,
                    onDismissBanner = { viewModel.clearTrainingLabBanner() }
                )

                knowledgeState.lastBanner?.let { kbMsg ->
                    val kbTint = if (knowledgeState.isLastBannerError) YuzinTheme.colors.error else YuzinTheme.colors.success
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = kbTint.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, kbTint.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_studio_banner")
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (knowledgeState.isLastBannerError) Icons.Default.Warning else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = kbTint
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(kbMsg, color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { viewModel.clearKnowledgeStudioBanner() },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss knowledge banner", tint = colors.textSecondary)
                            }
                        }
                    }
                }

                behaviourState.lastBanner?.let { bhMsg ->
                    val bhTint = if (behaviourState.isLastBannerError) YuzinTheme.colors.error else YuzinTheme.colors.success
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = bhTint.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, bhTint.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("behaviour_training_banner")
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (behaviourState.isLastBannerError) Icons.Default.Warning else Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = bhTint
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(bhMsg, color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { viewModel.clearBehaviourTrainingBanner() },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss behaviour banner", tint = colors.textSecondary)
                            }
                        }
                    }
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
                            CircularProgressIndicator(color = colors.primary)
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
                                onOpenEndpoints = { showEndpointsDialog = true }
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
                com.example.domain.knowledge.studio.KnowledgeTrainingExporter.isDocumentEligibleForTrainingExport(it).first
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
    val colors = LocalYuzinColors.current
    if (!state.isNetworkOnline) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = YuzinTheme.colors.warningContainer,
            border = BorderStroke(1.dp, YuzinTheme.colors.warning.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("training_lab_offline_banner")
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudOff, contentDescription = null, tint = YuzinTheme.colors.warning)
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Offline mode: local registry metadata works; cloud probes & remote sync are paused.",
                    color = YuzinTheme.colors.onWarningContainer,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (state.authState !is AuthState.SignedIn) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("training_lab_guest_banner")
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = colors.primary)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Guest Read-Only Mode",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Architecture, metrics, and diagnostics are visible. Google Sign-In is required to register datasets or manage jobs.",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                }
                TextButton(
                    onClick = onSignIn,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("training_lab_signin_btn")
                ) {
                    Text("Sign In", fontWeight = FontWeight.Bold, color = colors.primary)
                }
            }
        }
    }

    state.lastOperationBanner?.let { bannerText ->
        val tint = if (state.isLastOperationError) YuzinTheme.colors.error else YuzinTheme.colors.success
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = tint.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("training_lab_banner")
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (state.isLastOperationError) Icons.Default.Warning else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = tint
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = bannerText,
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismissBanner,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss message", tint = colors.textSecondary)
                }
            }
        }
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
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = semantic.errorContainer,
        border = BorderStroke(1.dp, semantic.error),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isPermissionDenied) "training_lab_permission_denied_card" else "training_lab_error_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = if (isPermissionDenied) "Authorization Required" else "Training Lab State Error",
                color = semantic.error,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = message, color = semantic.onErrorContainer, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(10.dp))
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
}

@Composable
private fun roleBadgeColor(role: TrainingRole) = when (role) {
    TrainingRole.LAB_ADMIN -> YuzinTheme.colors.success
    TrainingRole.USER_OWNER -> MaterialTheme.colorScheme.primary
    TrainingRole.GUEST_READ_ONLY -> YuzinTheme.colors.warning
}
