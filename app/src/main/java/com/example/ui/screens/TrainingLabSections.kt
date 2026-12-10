package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.training.DatasetLifecycleStatus
import com.example.domain.training.ModelLifecycleStatus
import com.example.domain.training.TrainingJobStatus
import com.example.domain.training.TrainingLabCheckStatus
import com.example.domain.training.TrainingLabUiState
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.studio.AdvancedStudioMapper
import com.example.ui.screens.studio.StudioBoundaryBanner
import com.example.ui.theme.YuzinTheme
import java.util.Locale

@Composable
fun TrainingLabOverviewSection(
    state: TrainingLabUiState,
    onSelectTab: (TrainingLabTab) -> Unit,
    onOpenEndpoints: () -> Unit,
    onNavigateToKnowledgeStudio: (() -> Unit)? = null
) {
    val o = state.overview

    StudioBoundaryBanner(
        title = "Training Data & Experiments (Separate from RAG)",
        body = "Training Lab curates datasets, behaviour examples, evaluations, and cloud fine-tuning runs. For document retrieval and citations, use Knowledge Studio."
    )

    YuzinSurfaceCard(
        modifier = Modifier.testTag("training_overview_card")
    ) {
        Text(
            text = "Lab Telemetry (Real Counts)",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YuzinMetricTile("Datasets", "${o.datasetCount}", Modifier.weight(1f), "${o.approvedDatasetCount} approved")
            YuzinMetricTile("Models", "${o.modelCount}", Modifier.weight(1f), "${o.deployedModelCount} deployed")
            YuzinMetricTile("Jobs", "${state.jobs.size}", Modifier.weight(1f), "${o.activeJobCount} active")
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YuzinMetricTile(
                "Local Metadata",
                AdvancedStudioMapper.formatBytesCompact(o.localMetadataBytes),
                Modifier.weight(1f),
                "Zero bundled weights"
            )
            YuzinMetricTile(
                "Evaluated",
                "${o.evaluatedModelsCount}",
                Modifier.weight(1f),
                if (o.evaluatedModelsCount == 0) "No runs yet" else "Real measurements"
            )
            YuzinMetricTile(
                "Actual Spend",
                "$${"%.2f".format(Locale.US, o.actualSpentUsd)}",
                Modifier.weight(1f),
                "Cap $${"%.0f".format(Locale.US, o.monthlyBudgetUsd)}/mo"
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
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.testTag("training_overview_infra_status")
            )
            TextButton(
                onClick = { onSelectTab(TrainingLabTab.INFRA) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Inspect 8 Checks", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    YuzinSurfaceCard(
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        modifier = Modifier.testTag("training_setup_guidance_card")
    ) {
        Text(
            text = "Cloud-First Architecture & Setup Guidance",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "• Balanced Open-Weight Strategy: Orchestrate QLoRA/LoRA/SFT via Cloud Run + GCS Signed URLs + Cloud Tasks + Scale-to-Zero GPU Workers.\n" +
                "• Zero weights or native training runtimes are bundled in the Yuzin APK.\n" +
                "• Cloud GPU execution is disabled by default; unconfigured runs report WORKER_NOT_CONFIGURED truthfully.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onSelectTab(TrainingLabTab.DATASETS) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Manage Datasets", style = MaterialTheme.typography.labelMedium)
            }
            if (onNavigateToKnowledgeStudio != null) {
                OutlinedButton(
                    onClick = onNavigateToKnowledgeStudio,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("training_open_knowledge_studio_btn")
                ) {
                    Text("Knowledge Studio", style = MaterialTheme.typography.labelMedium)
                }
            } else if (state.role == TrainingRole.LAB_ADMIN) {
                Button(
                    onClick = onOpenEndpoints,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Configure Endpoints", style = MaterialTheme.typography.labelMedium)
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
    val canRegister = state.role != TrainingRole.GUEST_READ_ONLY
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Dataset Registry (${state.datasets.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Button(
            onClick = onOpenRegisterDialog,
            enabled = canRegister,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("training_register_dataset_btn")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Register Dataset", style = MaterialTheme.typography.labelMedium)
        }
    }

    if (state.datasets.isEmpty()) {
        EmptyLabStateCard(
            title = "No datasets registered yet",
            subtitle = "Register curated PDF/DOCX/TXT/CSV/JSON/JSONL/Markdown datasets with license, provenance, and PII gates.",
            tag = "training_datasets_empty"
        )
    } else {
        state.datasets.forEach { ds ->
            val dsColor = datasetStatusColor(ds.lifecycleStatus)
            YuzinSurfaceCard(
                modifier = Modifier.testTag("training_dataset_card_${ds.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${ds.name} (v${ds.version})",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    YuzinBadge(
                        label = ds.lifecycleStatus.label,
                        containerColor = dsColor.copy(alpha = 0.14f),
                        contentColor = dsColor
                    )
                }
                Text(
                    text = "${ds.domain} • ${ds.fileFormat.name} • ${ds.recordCount} records • ${AdvancedStudioMapper.formatBytesCompact(ds.fileSizeBytes)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "License: ${ds.license} • Privacy: ${ds.privacyClassification.label}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "SHA-256: ${ds.checksumSha256.take(16)}…",
                    color = YuzinTheme.colors.textMuted,
                    style = YuzinTheme.typography.technical
                )
                ds.ingestionPreparation?.let { prep ->
                    Text(
                        text = "Prep: ${prep.estimatedChunkCount} est. chunks • Overlap ${(prep.overlapRatioWithOfflineKnowledge * 100).toInt()}% • ${prep.notes}",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (isAdmin && ds.lifecycleStatus != DatasetLifecycleStatus.ARCHIVED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (ds.lifecycleStatus == DatasetLifecycleStatus.VALIDATED) {
                            OutlinedButton(
                                onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.APPROVED) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Approve", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.REJECTED) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Reject", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        TextButton(
                            onClick = { onTransitionLifecycle(ds.id, DatasetLifecycleStatus.ARCHIVED) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Archive", style = MaterialTheme.typography.labelMedium)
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
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Model Registry (${state.models.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Button(
            onClick = onOpenRegisterModel,
            enabled = isAdmin,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("training_register_model_btn")
        ) {
            Text("Register Model", style = MaterialTheme.typography.labelMedium)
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
        Text("Add Open-Weight Catalog Metadata (No Weights Downloaded)", style = MaterialTheme.typography.labelMedium)
    }

    if (state.models.isEmpty()) {
        EmptyLabStateCard(
            title = "No open-weight models registered yet",
            subtitle = "Register Gemma, Qwen, Mistral, Phi, or Llama metadata or create a custom model version with lineage tracking.",
            tag = "training_models_empty"
        )
    } else {
        state.models.forEach { model ->
            val mColor = modelStatusColor(model.lifecycleStatus)
            YuzinSurfaceCard(
                modifier = Modifier.testTag("training_model_card_${model.modelId}_${model.version}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${model.name} v${model.version}",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    YuzinBadge(
                        label = model.lifecycleStatus.label,
                        containerColor = mColor.copy(alpha = 0.14f),
                        contentColor = mColor
                    )
                }
                Text(
                    text = "${model.provider} • ${model.parameterCount} • ${model.modelFormat.label} • ${model.quantization}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Context: ${model.contextWindow} tok • License: ${model.license} • Method: ${model.fineTuningMethod.label}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                if (!model.parentModelId.isNullOrBlank()) {
                    Text(
                        text = "Lineage parent: ${model.parentModelId}@${model.parentModelVersion ?: "1.0.0"}",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Text(
                    text = if (model.evaluationResults.isEmpty()) {
                        "Evaluation: Not Evaluated (never simulated)"
                    } else {
                        "Evaluations: ${model.evaluationResults.size} run(s)"
                    },
                    color = YuzinTheme.colors.textMuted,
                    style = YuzinTheme.typography.technical
                )
                if (isAdmin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (model.lifecycleStatus == ModelLifecycleStatus.REGISTERED) {
                            OutlinedButton(
                                onClick = { onTransitionLifecycle(model.modelId, model.version, ModelLifecycleStatus.READY) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Mark Ready", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (model.lifecycleStatus != ModelLifecycleStatus.DEPLOYED) {
                            TextButton(
                                onClick = { onRollbackModel(model.modelId, model.version) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("training_rollback_model_btn_${model.modelId}_${model.version}")
                            ) {
                                Text("Activate / Rollback", style = MaterialTheme.typography.labelMedium)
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
    val isAdmin = state.role == TrainingRole.LAB_ADMIN

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Training & Fine-Tuning Jobs (${state.jobs.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Button(
            onClick = onOpenCreateJob,
            enabled = isAdmin,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("training_create_job_btn")
        ) {
            Text("New Job", style = MaterialTheme.typography.labelMedium)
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
            val jColor = jobStatusColor(job.status)
            YuzinSurfaceCard(
                modifier = Modifier.testTag("training_job_card_${job.jobId}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = job.jobName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    YuzinBadge(
                        label = job.status.label,
                        containerColor = jColor.copy(alpha = 0.14f),
                        contentColor = jColor
                    )
                }
                Text(
                    text = "${job.baseModelId}@${job.baseModelVersion} • ${job.trainingMethod.name} • ${job.hardwareProfile.displayName}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Estimate: ${job.estimatedDurationMinutes}m / \$${"%.2f".format(Locale.US, job.estimatedCostUsd)} • Actual spend: ${job.actualCostUsd?.let { "\$${"%.2f".format(Locale.US, it)}" } ?: "$0.00 (No worker executed)"}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = job.statusReason,
                    color = YuzinTheme.colors.textMuted,
                    style = MaterialTheme.typography.bodySmall
                )
                if (!job.status.isTerminal && state.role != TrainingRole.GUEST_READ_ONLY) {
                    TextButton(
                        onClick = { onCancelJob(job.jobId) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("training_cancel_job_btn_${job.jobId}")
                    ) {
                        Text("Cancel Job", color = YuzinTheme.colors.error, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
internal fun EmptyLabStateCard(title: String, subtitle: String, tag: String) {
    YuzinSurfaceCard(
        modifier = Modifier.testTag(tag)
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = subtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
internal fun checkStatusColor(status: TrainingLabCheckStatus): Color = when (status) {
    TrainingLabCheckStatus.CONNECTED -> YuzinTheme.colors.success
    TrainingLabCheckStatus.NOT_CONFIGURED, TrainingLabCheckStatus.DEGRADED -> YuzinTheme.colors.warning
    TrainingLabCheckStatus.DISCONNECTED, TrainingLabCheckStatus.UNAUTHORIZED, TrainingLabCheckStatus.ERROR -> YuzinTheme.colors.error
}

@Composable
private fun datasetStatusColor(status: DatasetLifecycleStatus): Color = when (status) {
    DatasetLifecycleStatus.APPROVED -> YuzinTheme.colors.success
    DatasetLifecycleStatus.VALIDATED, DatasetLifecycleStatus.VALIDATING, DatasetLifecycleStatus.IMPORTED -> MaterialTheme.colorScheme.primary
    DatasetLifecycleStatus.REJECTED -> YuzinTheme.colors.error
    DatasetLifecycleStatus.ARCHIVED -> YuzinTheme.colors.textMuted
}

@Composable
private fun modelStatusColor(status: ModelLifecycleStatus): Color = when (status) {
    ModelLifecycleStatus.DEPLOYED, ModelLifecycleStatus.READY -> YuzinTheme.colors.success
    ModelLifecycleStatus.TRAINING, ModelLifecycleStatus.EVALUATING, ModelLifecycleStatus.VALIDATING -> MaterialTheme.colorScheme.primary
    ModelLifecycleStatus.FAILED -> YuzinTheme.colors.error
    ModelLifecycleStatus.REGISTERED -> YuzinTheme.colors.warning
    ModelLifecycleStatus.ARCHIVED -> YuzinTheme.colors.textMuted
}

@Composable
private fun jobStatusColor(status: TrainingJobStatus): Color = when (status) {
    TrainingJobStatus.COMPLETED -> YuzinTheme.colors.success
    TrainingJobStatus.RUNNING, TrainingJobStatus.EVALUATING, TrainingJobStatus.QUEUED, TrainingJobStatus.PROVISIONING_GPU -> MaterialTheme.colorScheme.primary
    TrainingJobStatus.WORKER_NOT_CONFIGURED, TrainingJobStatus.AWAITING_CONFIRMATION, TrainingJobStatus.DRAFT -> YuzinTheme.colors.warning
    TrainingJobStatus.FAILED, TrainingJobStatus.CANCELLED -> YuzinTheme.colors.error
}
