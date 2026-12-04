package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.training.*
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun TrainingLabOverviewSection(
    state: TrainingLabUiState,
    onSelectTab: (TrainingLabTab) -> Unit,
    onOpenEndpoints: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val o = state.overview

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("training_overview_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Lab Telemetry (Real Counts)",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Datasets", "${o.datasetCount}", "${o.approvedDatasetCount} approved", Modifier.weight(1f))
                MetricTile("Models", "${o.modelCount}", "${o.deployedModelCount} deployed", Modifier.weight(1f))
                MetricTile("Jobs", "${state.jobs.size}", "${o.activeJobCount} active", Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    "Local Metadata",
                    formatBytes(o.localMetadataBytes),
                    "Zero bundled weights",
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Evaluated",
                    "${o.evaluatedModelsCount}",
                    if (o.evaluatedModelsCount == 0) "No runs yet" else "Real measurements",
                    Modifier.weight(1f)
                )
                MetricTile(
                    "Actual Spend",
                    "$${"%.2f".format(Locale.US, o.actualSpentUsd)}",
                    "Cap $${"%.0f".format(Locale.US, o.monthlyBudgetUsd)}/mo",
                    Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Infra Health: ${o.infraHealth.displayLabel}",
                    color = checkStatusColor(o.infraHealth),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.testTag("training_overview_infra_status")
                )
                TextButton(
                    onClick = { onSelectTab(TrainingLabTab.INFRA) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Inspect 8 Checks", fontSize = 12.sp, color = colors.primary)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("training_setup_guidance_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Cloud-First Architecture & Setup Guidance",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "• Balanced Open-Weight Strategy: Orchestrate QLoRA/LoRA/SFT via Cloud Run + GCS Signed URLs + Cloud Tasks + Scale-to-Zero GPU Workers.\n" +
                    "• Zero weights or native training runtimes are bundled in the Yuzin APK.\n" +
                    "• Cloud GPU execution is disabled by default; unconfigured runs report WORKER_NOT_CONFIGURED truthfully.",
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onSelectTab(TrainingLabTab.DATASETS) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Manage Datasets", fontSize = 12.sp)
                }
                if (state.role == TrainingRole.LAB_ADMIN) {
                    Button(
                        onClick = onOpenEndpoints,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Configure Endpoints", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun TrainingLabDatasetsSection(
    state: TrainingLabUiState,
    onOpenRegisterDialog: () -> Unit,
    onTransitionLifecycle: (String, DatasetLifecycleStatus) -> Unit
) {
    val colors = LocalYuzinColors.current
    val canRegister = state.role != TrainingRole.GUEST_READ_ONLY
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Dataset Registry (${state.datasets.size})",
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
        Button(
            onClick = onOpenRegisterDialog,
            enabled = canRegister,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("training_register_dataset_btn")
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Register Dataset", fontSize = 12.sp)
        }
    }

    if (state.datasets.isEmpty()) {
        EmptyLabStateCard(
            title = "No datasets registered yet",
            subtitle = "Register curated PDF/DOCX/TXT/CSV/JSON/JSONL/Markdown knowledge datasets with license, provenance, and PII gates.",
            tag = "training_datasets_empty"
        )
    } else {
        state.datasets.forEach { ds ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("training_dataset_card_${ds.id}")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${ds.name} (v${ds.version})",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(ds.lifecycleStatus.label, datasetStatusColor(ds.lifecycleStatus))
                    }
                    Text(
                        text = "${ds.domain} • ${ds.fileFormat.name} • ${ds.recordCount} records • ${formatBytes(ds.fileSizeBytes)}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "License: ${ds.license} • Privacy: ${ds.privacyClassification.label}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "SHA-256: ${ds.checksumSha256.take(16)}…",
                        color = colors.textMuted,
                        fontSize = 10.sp
                    )
                    ds.ingestionPreparation?.let { prep ->
                        Text(
                            text = "Phase 25 Prep: ${prep.estimatedChunkCount} est. chunks • Overlap ${(prep.overlapRatioWithOfflineKnowledge * 100).toInt()}% • ${prep.notes}",
                            color = colors.primary,
                            fontSize = 11.sp
                        )
                    }
                    if (isAdmin && ds.lifecycleStatus != DatasetLifecycleStatus.ARCHIVED) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (ds.lifecycleStatus == DatasetLifecycleStatus.VALIDATED) {
                                OutlinedButton(
                                    onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.APPROVED) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Approve", fontSize = 11.sp)
                                }
                                OutlinedButton(
                                    onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.REJECTED) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Reject", fontSize = 11.sp)
                                }
                            }
                            TextButton(
                                onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.ARCHIVED) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Archive", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrainingLabModelsSection(
    state: TrainingLabUiState,
    onOpenRegisterModel: () -> Unit,
    onLoadStarterCatalog: () -> Unit,
    onTransitionLifecycle: (String, String, ModelLifecycleStatus) -> Unit,
    onRollbackModel: (String, String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Model Registry (${state.models.size})",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Button(
                onClick = onOpenRegisterModel,
                enabled = isAdmin,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("training_register_model_btn")
            ) {
                Text("Register Model", fontSize = 12.sp)
            }
        }
        OutlinedButton(
            onClick = onLoadStarterCatalog,
            enabled = isAdmin,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("training_load_catalog_btn")
        ) {
            Text("Add Open-Weight Catalog Metadata (No Weights Downloaded)", fontSize = 12.sp)
        }
    }

    if (state.models.isEmpty()) {
        EmptyLabStateCard(
            title = "No open-weight models registered yet",
            subtitle = "Register Gemma, Qwen, Mistral, Phi, or Llama metadata or create a custom model version with lineage tracking.",
            tag = "training_models_empty"
        )
    } else {
        state.models.forEach { model ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("training_model_card_${model.modelId}_${model.version}")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${model.name} v${model.version}",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(model.lifecycleStatus.label, modelStatusColor(model.lifecycleStatus))
                    }
                    Text(
                        text = "${model.provider} • ${model.parameterCount} • ${model.modelFormat.label} • ${model.quantization}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Context: ${model.contextWindow} tok • License: ${model.license} • Method: ${model.fineTuningMethod.label}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    if (!model.parentModelId.isNullOrBlank()) {
                        Text(
                            text = "Lineage parent: ${model.parentModelId}@${model.parentModelVersion ?: "1.0.0"}",
                            color = colors.primary,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = if (model.evaluationResults.isEmpty()) {
                            "Evaluation: Not Evaluated (never simulated)"
                        } else {
                            "Evaluations: ${model.evaluationResults.size} run(s)"
                        },
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                    if (isAdmin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (model.lifecycleStatus == ModelLifecycleStatus.REGISTERED) {
                                OutlinedButton(
                                    onClick = { onTransitionLifecycle(model.modelId, model.version, ModelLifecycleStatus.READY) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Mark Ready", fontSize = 11.sp)
                                }
                            }
                            if (model.lifecycleStatus != ModelLifecycleStatus.DEPLOYED) {
                                TextButton(
                                    onClick = { onRollbackModel(model.modelId, model.version) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("training_rollback_model_btn_${model.modelId}_${model.version}")
                                ) {
                                    Text("Activate / Rollback", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TrainingLabJobsSection(
    state: TrainingLabUiState,
    onOpenCreateJob: () -> Unit,
    onCancelJob: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Training & Fine-Tuning Jobs (${state.jobs.size})",
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
        Button(
            onClick = onOpenCreateJob,
            enabled = isAdmin,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("training_create_job_btn")
        ) {
            Text("New Job", fontSize = 12.sp)
        }
    }

    if (state.jobs.isEmpty()) {
        EmptyLabStateCard(
            title = "No training jobs submitted yet",
            subtitle = "Prepare LoRA, QLoRA, SFT, or Evaluation runs after approving a dataset and enabling execution in Cost Governance.",
            tag = "training_jobs_empty"
        )
    } else {
        state.jobs.forEach { job ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("training_job_card_${job.jobId}")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = job.jobName,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        StatusChip(job.status.label, jobStatusColor(job.status))
                    }
                    Text(
                        text = "${job.baseModelId}@${job.baseModelVersion} • ${job.trainingMethod.name} • ${job.hardwareProfile.displayName}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Estimate: ${job.estimatedDurationMinutes}m / \$${"%.2f".format(Locale.US, job.estimatedCostUsd)} • Actual spend: ${job.actualCostUsd?.let { "\$${"%.2f".format(Locale.US, it)}" } ?: "$0.00 (No worker executed)"}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                    Text(
                        text = job.statusReason,
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                    if (!job.status.isTerminal && state.role != TrainingRole.GUEST_READ_ONLY) {
                        TextButton(
                            onClick = { onCancelJob(job.jobId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("training_cancel_job_btn_${job.jobId}")
                        ) {
                            Text("Cancel Job", color = YuzinTheme.colors.error, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetricTile(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    val colors = LocalYuzinColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceVariant,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = colors.textMuted, fontSize = 10.sp)
            Text(value, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(caption, color = colors.textSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
internal fun StatusChip(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun EmptyLabStateCard(title: String, subtitle: String, tag: String) {
    val colors = LocalYuzinColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = colors.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun checkStatusColor(status: TrainingLabCheckStatus) = when (status) {
    TrainingLabCheckStatus.CONNECTED -> YuzinTheme.colors.success
    TrainingLabCheckStatus.NOT_CONFIGURED, TrainingLabCheckStatus.DEGRADED -> YuzinTheme.colors.warning
    TrainingLabCheckStatus.DISCONNECTED, TrainingLabCheckStatus.UNAUTHORIZED, TrainingLabCheckStatus.ERROR -> YuzinTheme.colors.error
}

@Composable
private fun datasetStatusColor(status: DatasetLifecycleStatus) = when (status) {
    DatasetLifecycleStatus.APPROVED -> YuzinTheme.colors.success
    DatasetLifecycleStatus.VALIDATED, DatasetLifecycleStatus.VALIDATING, DatasetLifecycleStatus.IMPORTED -> MaterialTheme.colorScheme.primary
    DatasetLifecycleStatus.REJECTED -> YuzinTheme.colors.error
    DatasetLifecycleStatus.ARCHIVED -> YuzinTheme.colors.textMuted
}

@Composable
private fun modelStatusColor(status: ModelLifecycleStatus) = when (status) {
    ModelLifecycleStatus.DEPLOYED, ModelLifecycleStatus.READY -> YuzinTheme.colors.success
    ModelLifecycleStatus.TRAINING, ModelLifecycleStatus.EVALUATING, ModelLifecycleStatus.VALIDATING -> MaterialTheme.colorScheme.primary
    ModelLifecycleStatus.FAILED -> YuzinTheme.colors.error
    ModelLifecycleStatus.REGISTERED -> YuzinTheme.colors.warning
    ModelLifecycleStatus.ARCHIVED -> YuzinTheme.colors.textMuted
}

@Composable
private fun jobStatusColor(status: TrainingJobStatus) = when (status) {
    TrainingJobStatus.COMPLETED -> YuzinTheme.colors.success
    TrainingJobStatus.RUNNING, TrainingJobStatus.EVALUATING, TrainingJobStatus.QUEUED, TrainingJobStatus.PROVISIONING_GPU -> MaterialTheme.colorScheme.primary
    TrainingJobStatus.WORKER_NOT_CONFIGURED, TrainingJobStatus.AWAITING_CONFIRMATION, TrainingJobStatus.DRAFT -> YuzinTheme.colors.warning
    TrainingJobStatus.FAILED, TrainingJobStatus.CANCELLED -> YuzinTheme.colors.error
}

internal fun formatBytes(bytes: Long): String {
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> "${"%.1f".format(Locale.US, bytes / (1024.0 * 1024.0))} MB"
    }
}
