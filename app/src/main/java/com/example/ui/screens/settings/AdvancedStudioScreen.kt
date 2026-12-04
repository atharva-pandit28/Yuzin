package com.example.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.ai.AiBudgetMode
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiUsageSnapshot
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedStudioScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onNavigateToTrainingLab: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val semantic = YuzinTheme.colors

    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsStateWithLifecycle()
    val aiUsage by viewModel.aiUsageSnapshot.collectAsStateWithLifecycle()
    val trainingState by viewModel.trainingLabState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshSafeDiagnostics()
    }

    val diagBadgeText = when {
        latestDiagnostic?.isLiveVerified == true -> "Connected"
        latestDiagnostic != null && latestDiagnostic?.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE ->
            latestDiagnostic?.categoryDisplayName() ?: "Issue"
        !isNetworkOnline -> "Offline"
        else -> "Run Probe"
    }
    val diagBadgeColor = when {
        latestDiagnostic?.isLiveVerified == true -> semantic.success
        latestDiagnostic?.code in setOf(
            AiDiagnosticCode.APP_CHECK_FAILURE,
            AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
            AiDiagnosticCode.FIREBASE_NOT_INITIALIZED
        ) -> semantic.error
        latestDiagnostic != null && latestDiagnostic?.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE -> semantic.warning
        !isNetworkOnline -> semantic.warning
        else -> MaterialTheme.colorScheme.primary
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Advanced Studio",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("advanced_studio_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("advanced_studio_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.TopCenter
        ) {
            val windowSize = resolveYuzinWindowSize(maxWidth)
            val horizontalPad = YuzinTheme.spacing.screenHorizontalPadding(windowSize)

            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                YuzinStatusBanner(
                    title = "Developer & Power Tools",
                    message = "Diagnostics, Training Lab, Knowledge Studio, and AI usage telemetry live here so everyday Settings stay calm.",
                    severity = YuzinBannerSeverity.INFO
                )

                // 1. AI Connectivity & Diagnostics
                Surface(
                    onClick = onNavigateToDiagnostics,
                    shape = YuzinComponentShapes.Card,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .clip(YuzinComponentShapes.Card)
                        .testTag("settings_ai_diagnostics_entry")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI Connectivity & Diagnostics",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "8 readiness checks, live Gemini probe & privacy-safe report • Works in Guest mode",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                        YuzinBadge(
                            label = diagBadgeText,
                            containerColor = diagBadgeColor.copy(alpha = 0.14f),
                            contentColor = diagBadgeColor
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open AI Connectivity & Diagnostics",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // 2. AI Training Lab & Knowledge Studio
                Surface(
                    onClick = onNavigateToTrainingLab,
                    shape = YuzinComponentShapes.Card,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp)
                        .clip(YuzinComponentShapes.Card)
                        .testTag("settings_training_lab_entry")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI Training Lab & Knowledge Studio",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Datasets (${trainingState.overview.datasetCount}), Open-Weight Models (${trainingState.overview.modelCount}), Knowledge RAG & Governance",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                        YuzinBadge(
                            label = trainingState.overview.infraHealth.displayLabel,
                            containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open AI Training Lab",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                // 3. AI Intelligence & Usage Budget Controls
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

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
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
    androidx.compose.foundation.layout.Box(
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
