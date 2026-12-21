package com.example.ui.screens.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.knowledge.studio.KnowledgeTrainingExporter
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.screens.ExportKnowledgeCorpusDialog
import com.example.ui.screens.ImportKnowledgeDocumentDialog
import com.example.ui.screens.KnowledgeIngestionAndFeedsSection
import com.example.ui.screens.KnowledgeIntelligenceConfigCards
import com.example.ui.screens.KnowledgeLibrarySection
import com.example.ui.screens.ManageKnowledgeCollectionsDialog
import com.example.ui.screens.RegisterLiveInfoSourceDialog
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

enum class KnowledgeStudioTab(val id: String, val label: String) {
    OVERVIEW("overview", "Overview"),
    SOURCES("sources", "Sources & Docs"),
    INGESTION("ingestion", "Ingestion & Feeds"),
    INDEXING("indexing", "Indexing & Config"),
    TESTING("testing", "Retrieval Testing")
}

@Composable
fun KnowledgeStudioScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {},
    onSelectStudioSection: ((StudioSection) -> Unit)? = null
) {
    val knowledgeState by viewModel.knowledgeStudioState.collectAsStateWithLifecycle()
    val unifiedDiagnostics by viewModel.unifiedKnowledgeDiagnostics.collectAsStateWithLifecycle()
    val unifiedGraph by viewModel.unifiedKnowledgeGraph.collectAsStateWithLifecycle()
    val unifiedQuality by viewModel.unifiedKnowledgeQuality.collectAsStateWithLifecycle()
    val benchmarkDev by viewModel.knowledgeBenchmarkDev.collectAsStateWithLifecycle()
    val benchmarkHeldOut by viewModel.knowledgeBenchmarkHeldOut.collectAsStateWithLifecycle()
    val knowledgeSuggestions by viewModel.knowledgeActionSuggestions.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(KnowledgeStudioTab.OVERVIEW) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var showLiveSourceDialog by rememberSaveable { mutableStateOf(false) }
    var showManageCollectionsDialog by rememberSaveable { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(knowledgeState.documents.size, knowledgeState.activeOwnerId) {
        viewModel.refreshUnifiedKnowledgeIntel()
    }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Knowledge Studio",
                subtitle = "Local RAG Library & Grounding Pipeline",
                titleTestTag = "knowledge_studio_title",
                backTestTag = "knowledge_studio_back_btn",
                backContentDescription = "Back to Advanced Studio",
                onBack = onBack,
                actions = {
                    StudioRoleBadge(
                        role = knowledgeState.role,
                        testTag = "knowledge_studio_role_badge"
                    )
                }
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { _, horizontalPad ->
            if (onSelectStudioSection != null) {
                StudioSectionSwitcherBar(
                    activeSection = StudioSection.KNOWLEDGE,
                    onSelectSection = onSelectStudioSection
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                KnowledgeStudioTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedTab = tab },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_tab_${tab.id}")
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
                if (knowledgeState.role == TrainingRole.GUEST_READ_ONLY) {
                    YuzinStatusBanner(
                        title = "Guest Read-Only Mode",
                        message = "You can inspect retrieval status and architecture. Sign in with Google to import, approve, or export owner-scoped knowledge.",
                        severity = YuzinBannerSeverity.INFO,
                        actionLabel = "Sign In",
                        onActionClick = onNavigateToSignIn,
                        modifier = Modifier.testTag("knowledge_studio_guest_banner")
                    )
                }

                knowledgeState.lastBanner?.let { msg ->
                    YuzinStatusBanner(
                        title = if (knowledgeState.isLastBannerError) "Knowledge Studio Notice" else "Knowledge Studio Updated",
                        message = msg,
                        severity = if (knowledgeState.isLastBannerError) YuzinBannerSeverity.ERROR else YuzinBannerSeverity.SUCCESS,
                        onDismiss = { viewModel.clearKnowledgeStudioBanner() },
                        modifier = Modifier.testTag("knowledge_studio_banner")
                    )
                }

                when (selectedTab) {
                    KnowledgeStudioTab.OVERVIEW -> {
                        KnowledgeStudioOverviewSection(
                            state = knowledgeState,
                            onOpenImport = { showImportDialog = true },
                            onOpenExport = { showExportDialog = true },
                            onSelectTab = { selectedTab = it },
                            onAuditIndex = { viewModel.verifyKnowledgeIndexConsistency() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        KnowledgeIntelligencePhase43Card(
                            diagnostics = unifiedDiagnostics,
                            graphSnapshot = unifiedGraph,
                            qualityReport = unifiedQuality,
                            devBenchmark = benchmarkDev,
                            heldOutBenchmark = benchmarkHeldOut,
                            suggestions = knowledgeSuggestions,
                            onRefresh = { viewModel.refreshUnifiedKnowledgeIntel() },
                            onRunBenchmarks = { viewModel.runKnowledgeBenchmarks() },
                            onAcceptSuggestion = { viewModel.acceptKnowledgeSuggestionAsTask(it, confirmed = true) },
                            onDismissSuggestion = { viewModel.dismissKnowledgeSuggestion(it) }
                        )
                    }
                    KnowledgeStudioTab.SOURCES -> KnowledgeLibrarySection(
                        state = knowledgeState,
                        onOpenImport = { showImportDialog = true },
                        onOpenExport = { showExportDialog = true },
                        onSearchChange = { viewModel.updateKnowledgeSearchQuery(it) },
                        onSelectDomain = { viewModel.selectKnowledgeDomainFilter(it) },
                        onSelectLanguage = { viewModel.selectKnowledgeLanguageFilter(it) },
                        onApproveDoc = { viewModel.approveKnowledgeDocument(it) },
                        onRejectDoc = { viewModel.rejectKnowledgeDocument(it) },
                        onReprocessDoc = { viewModel.reprocessKnowledgeDocument(it) },
                        onDeleteDoc = { viewModel.deleteKnowledgeDocument(it) },
                        onSelectCollection = { viewModel.selectKnowledgeCollectionFilter(it) },
                        onOpenManageCollections = { showManageCollectionsDialog = true },
                        onMoveDocToCollection = { dId, colId -> viewModel.moveKnowledgeDocumentToCollection(dId, colId) }
                    )
                    KnowledgeStudioTab.INGESTION -> KnowledgeIngestionAndFeedsSection(
                        state = knowledgeState,
                        onOpenImport = { showImportDialog = true },
                        onCancelJob = { viewModel.cancelKnowledgeIngestion(it) },
                        onRetryJob = { viewModel.retryKnowledgeIngestion(it) },
                        onOpenRegisterLiveSource = { showLiveSourceDialog = true },
                        onProbeLiveSource = { viewModel.probeLiveInfoSource(it) },
                        onTogglePauseLiveSource = { viewModel.toggleLiveInfoSourcePause(it) },
                        onDeleteLiveSource = { viewModel.deleteLiveInfoSource(it) }
                    )
                    KnowledgeStudioTab.INDEXING -> KnowledgeIntelligenceConfigCards(
                        state = knowledgeState,
                        onUpdateRagConfig = { viewModel.updateKnowledgeRagConfig(it) }
                    )
                    KnowledgeStudioTab.TESTING -> KnowledgeRetrievalTestingSection(
                        state = knowledgeState,
                        onSearchChange = { viewModel.updateKnowledgeSearchQuery(it) },
                        onRunEvaluation = { viewModel.runKnowledgeIntelligenceEvaluation() },
                        onClearGaps = { viewModel.clearKnowledgeGaps() }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showImportDialog) {
        ImportKnowledgeDocumentDialog(
            onDismiss = { showImportDialog = false },
            onIngestUri = { uri, fileName, metadata ->
                viewModel.ingestKnowledgeDocumentUri(uri, metadata, fileName)
                showImportDialog = false
            },
            onIngestBytes = { bytes, fileName, mime, metadata ->
                viewModel.ingestKnowledgeDocumentBytes(bytes, fileName, mime, metadata)
                showImportDialog = false
            },
            collections = knowledgeState.collections,
            initialCollectionId = knowledgeState.selectedCollectionFilter
        )
    }

    if (showManageCollectionsDialog) {
        ManageKnowledgeCollectionsDialog(
            collections = knowledgeState.collections,
            onDismiss = { showManageCollectionsDialog = false },
            onCreateCollection = { name, desc -> viewModel.createKnowledgeCollection(name, desc) },
            onRenameCollection = { colId, newName -> viewModel.renameKnowledgeCollection(colId, newName) },
            onDeleteCollection = { colId, cascade -> viewModel.deleteKnowledgeCollection(colId, cascade) }
        )
    }

    if (showExportDialog) {
        ExportKnowledgeCorpusDialog(
            latestBundle = knowledgeState.latestExportBundle,
            eligibleDocCount = knowledgeState.documents.count {
                KnowledgeTrainingExporter.isDocumentEligibleForTrainingExport(it).first
            },
            onDismiss = { showExportDialog = false },
            onGenerateExport = { fmt ->
                viewModel.exportKnowledgeCorpus(fmt)
            }
        )
    }

    if (showLiveSourceDialog) {
        RegisterLiveInfoSourceDialog(
            onDismiss = { showLiveSourceDialog = false },
            onSubmit = { name, cat, url, lic, refreshM, limitHr, slaM, reqKey ->
                viewModel.registerLiveInfoSource(name, cat, url, lic, refreshM, limitHr, slaM, reqKey)
                showLiveSourceDialog = false
            }
        )
    }
}
