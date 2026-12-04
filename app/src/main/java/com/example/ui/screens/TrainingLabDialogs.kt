package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.training.*
import com.example.ui.theme.*
import java.util.Locale

data class RegisterDatasetRequest(
    val name: String,
    val description: String,
    val subject: String,
    val domain: String,
    val datasetType: DatasetType,
    val language: String,
    val source: String,
    val provenance: String,
    val license: String,
    val fileNameOrPath: String,
    val fileFormat: DatasetFormat,
    val fileSizeBytes: Long,
    val recordCount: Int,
    val version: String,
    val privacyClassification: PrivacyClassification,
    val privateOptInConfirmed: Boolean,
    val sampleText: String
)

data class RegisterModelRequest(
    val modelId: String,
    val name: String,
    val provider: String,
    val architecture: String,
    val parameterCount: String,
    val modelFormat: ModelFormat,
    val quantization: String,
    val contextWindow: Int,
    val license: String,
    val sourceRepository: String,
    val version: String,
    val parentModelId: String?,
    val parentModelVersion: String?,
    val fineTuningMethod: FineTuningMethod
)

data class CreateTrainingJobRequest(
    val jobName: String,
    val baseModelId: String,
    val baseModelVersion: String,
    val datasetRefs: List<DatasetVersionRef>,
    val method: FineTuningMethod,
    val hardwareProfile: GpuHardwareProfile,
    val hyperparameters: TrainingHyperparameters,
    val confirmedBillable: Boolean
)

@Composable
fun TrainingLabInfraSection(
    state: TrainingLabUiState,
    onRefresh: () -> Unit,
    onConfigureEndpoints: () -> Unit,
    onCopyReport: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val monitor = state.infraMonitor

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, checkStatusColor(monitor.overallStatus).copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("training_infra_summary_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cloud Infrastructure Monitor",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                StatusChip(monitor.overallStatus.displayLabel, checkStatusColor(monitor.overallStatus))
            }
            Text(
                text = "Reports true connection status for Cloud Run backend, GCS Signed-URL storage, registries, Cloud Tasks queue, GPU worker, auth RBAC, and config.",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("training_infra_refresh_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Probe Now", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onCopyReport,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("training_infra_copy_report_btn")
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy Redacted", fontSize = 11.sp)
                }
            }
            if (state.role == TrainingRole.LAB_ADMIN) {
                Button(
                    onClick = onConfigureEndpoints,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("training_infra_configure_btn")
                ) {
                    Text("Configure Cloud Endpoints", fontSize = 12.sp)
                }
            }
        }
    }

    monitor.checks.forEach { check ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outline),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("training_infra_check_${check.id}")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(check.title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    StatusChip(check.status.displayLabel, checkStatusColor(check.status))
                }
                Text(check.summary, color = colors.textSecondary, fontSize = 12.sp)
                if (check.guidance.isNotBlank()) {
                    Text("Next: ${check.guidance}", color = colors.primary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun TrainingLabEvaluationsSection(
    state: TrainingLabUiState,
    onRunLocalBenchmark: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val canEval = state.role != TrainingRole.GUEST_READ_ONLY

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Evaluation & Adaptive Orchestration (Phase 25/26 Bridges)",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "Runs genuine local SemanticKnowledgeRetriever precision probes on-device. Cloud LLM benchmark suites require a configured GPU/eval worker.",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Button(
                onClick = onRunLocalBenchmark,
                enabled = canEval,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("training_run_local_eval_btn")
            ) {
                Text("Run Real Local RAG Retrieval Probe", fontSize = 12.sp)
            }
        }
    }

    val eval = state.latestLocalRetrievalEval
    if (eval == null) {
        EmptyLabStateCard(
            title = "No evaluation runs executed yet",
            subtitle = "Tap above (when signed in) to measure real local SemanticKnowledgeRetriever Precision@3 and latency.",
            tag = "training_evals_empty"
        )
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, YuzinTheme.colors.success.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("training_eval_result_card")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(eval.benchmarkName, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    text = "Precision@3: ${"%.2f".format(Locale.US, eval.retrievalPrecisionAt3 ?: 0.0)} • Median Latency: ${eval.latencyP50Ms ?: 0} ms",
                    color = YuzinTheme.colors.success,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                Text(eval.notes, color = colors.textSecondary, fontSize = 11.sp)
            }
        }
    }

    val descriptors = AdaptiveModelOrchestrator.catalogAvailableDescriptors(
        registeredModels = state.models,
        firebaseConfigured = state.firebaseInitialized
    )
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Orchestrator Model Routing Descriptors", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            descriptors.forEach { d ->
                Text(
                    text = "• ${d.modelId} (${d.providerName}) — ${d.availability.name}",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }
            state.latestRoutingPreview?.let { route ->
                HorizontalDivider(color = colors.outline)
                Text("Sample Route: ${route.primaryModelId} -> Fallback ${route.fallbackChain.joinToString()}", color = colors.primary, fontSize = 11.sp)
                Text(route.reason, color = colors.textMuted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun TrainingLabGovernanceSection(
    state: TrainingLabUiState,
    onEditPolicy: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val policy = state.budgetPolicy

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("training_policy_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cost Governance & Privacy Policy", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                StatusChip(
                    if (policy.trainingExecutionEnabled) "GPU Enabled" else "Execution Disabled",
                    if (policy.trainingExecutionEnabled) YuzinTheme.colors.warning else YuzinTheme.colors.success
                )
            }
            Text("Monthly Budget Cap: \$${"%.2f".format(Locale.US, policy.monthlyBudgetUsd)} • Per-Job Limit: \$${"%.2f".format(Locale.US, policy.perJobSpendLimitUsd)}", color = colors.textSecondary, fontSize = 12.sp)
            Text("Max Duration: ${policy.maxGpuDurationMinutes}m • Concurrency: ${policy.maxConcurrentJobs} • Timeout: ${policy.jobTimeoutMinutes}m", color = colors.textSecondary, fontSize = 12.sp)
            Text("Billable Confirmation Gate: ${policy.requireExplicitBillableConfirmation} • Private Chat Opt-In: ${policy.allowPrivateConversationTrainingOptIn}", color = colors.textSecondary, fontSize = 12.sp)
            if (state.role == TrainingRole.LAB_ADMIN) {
                Button(
                    onClick = onEditPolicy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("training_edit_policy_btn")
                ) {
                    Text("Edit Governance Policy", fontSize = 12.sp)
                }
            }
        }
    }

    Text(
        text = "Redacted Experiment & Audit Trail (${state.auditEvents.size})",
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    if (state.auditEvents.isEmpty()) {
        EmptyLabStateCard(
            title = "No audit events recorded yet",
            subtitle = "Dataset registrations, lifecycle updates, job submissions, and policy changes appear here with PII redacted.",
            tag = "training_audits_empty"
        )
    } else {
        state.auditEvents.take(25).forEach { ev ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${ev.action} (${ev.targetType})", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        StatusChip(ev.outcome.name, if (ev.outcome == AuditOutcome.ALLOWED) YuzinTheme.colors.success else YuzinTheme.colors.error)
                    }
                    Text(ev.reason, color = colors.textSecondary, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun RegisterDatasetDialog(
    onDismiss: () -> Unit,
    onSubmit: (RegisterDatasetRequest) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("Science & Physics") }
    var source by remember { mutableStateOf("OpenStax / Curated") }
    var license by remember { mutableStateOf("CC-BY-4.0") }
    var fileName by remember { mutableStateOf("curated_knowledge.jsonl") }
    var fileSizeBytes by remember { mutableStateOf(4096L) }
    var recordCountText by remember { mutableStateOf("250") }
    var selectedFormat by remember { mutableStateOf(DatasetFormat.JSONL) }
    var selectedType by remember { mutableStateOf(DatasetType.CURATED_KNOWLEDGE) }
    var selectedPrivacy by remember { mutableStateOf(PrivacyClassification.PUBLIC_OPEN) }
    var privateOptInConfirmed by remember { mutableStateOf(false) }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            val pickedName = cursor.getString(nameIdx).orEmpty()
                            if (pickedName.isNotBlank()) {
                                fileName = pickedName
                                DatasetFormat.fromExtensionOrMime(pickedName, context.contentResolver.getType(uri))?.let {
                                    selectedFormat = it
                                }
                            }
                        }
                        if (sizeIdx >= 0) {
                            fileSizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Training Dataset", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { pickerLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pick File Metadata ($fileName)", fontSize = 11.sp)
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Dataset Name *") }, singleLine = true)
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description & Provenance *") })
                OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Domain / Subject") }, singleLine = true)
                OutlinedTextField(value = source, onValueChange = { source = it }, label = { Text("Source *") }, singleLine = true)
                OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text("License *") }, singleLine = true)
                OutlinedTextField(value = recordCountText, onValueChange = { recordCountText = it.filter(Char::isDigit) }, label = { Text("Estimated Records") }, singleLine = true)

                Text("Privacy Classification", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                PrivacyClassification.entries.filter { it != PrivacyClassification.RESTRICTED_PII_BLOCKED }.forEach { cls ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedPrivacy == cls, onClick = { selectedPrivacy = cls })
                        Text(cls.label, fontSize = 11.sp)
                    }
                }
                if (selectedPrivacy == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = privateOptInConfirmed, onCheckedChange = { privateOptInConfirmed = it })
                        Text("I explicitly opt in to include redacted conversation data", fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        RegisterDatasetRequest(
                            name = name,
                            description = description,
                            subject = subject,
                            domain = subject,
                            datasetType = selectedType,
                            language = "English",
                            source = source,
                            provenance = source,
                            license = license,
                            fileNameOrPath = fileName,
                            fileFormat = selectedFormat,
                            fileSizeBytes = fileSizeBytes,
                            recordCount = recordCountText.toIntOrNull() ?: 0,
                            version = "1.0.0",
                            privacyClassification = selectedPrivacy,
                            privateOptInConfirmed = privateOptInConfirmed,
                            sampleText = description
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Register")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun RegisterModelDialog(
    onDismiss: () -> Unit,
    onSubmit: (RegisterModelRequest) -> Unit
) {
    var modelId by remember { mutableStateOf("yuzin-lora-adapter") }
    var name by remember { mutableStateOf("Yuzin Custom QLoRA Adapter") }
    var provider by remember { mutableStateOf("Open-Weight Custom") }
    var params by remember { mutableStateOf("7B") }
    var license by remember { mutableStateOf("Apache 2.0") }
    var repo by remember { mutableStateOf("https://huggingface.co/Qwen/Qwen2.5-7B-Instruct") }
    var version by remember { mutableStateOf("1.0.0") }
    var parentId by remember { mutableStateOf("qwen2.5-7b-instruct") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Open-Weight Model", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID *") }, singleLine = true)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name *") }, singleLine = true)
                OutlinedTextField(value = provider, onValueChange = { provider = it }, label = { Text("Provider / Family") }, singleLine = true)
                OutlinedTextField(value = params, onValueChange = { params = it }, label = { Text("Parameters (e.g. 7B)") }, singleLine = true)
                OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text("License *") }, singleLine = true)
                OutlinedTextField(value = repo, onValueChange = { repo = it }, label = { Text("Source Repository") }, singleLine = true)
                OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text("Version") }, singleLine = true)
                OutlinedTextField(value = parentId, onValueChange = { parentId = it }, label = { Text("Parent Base Model ID (Lineage)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        RegisterModelRequest(
                            modelId = modelId,
                            name = name,
                            provider = provider,
                            architecture = "Transformer",
                            parameterCount = params,
                            modelFormat = ModelFormat.SAFETENSORS,
                            quantization = "4-bit NF4",
                            contextWindow = 32768,
                            license = license,
                            sourceRepository = repo,
                            version = version,
                            parentModelId = parentId.ifBlank { null },
                            parentModelVersion = if (parentId.isBlank()) null else "1.0.0",
                            fineTuningMethod = if (parentId.isBlank()) FineTuningMethod.NONE_BASE else FineTuningMethod.QLORA
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save Model")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}

@Composable
fun CreateTrainingJobDialog(
    models: List<RegisteredModelRecord>,
    datasets: List<DatasetRecord>,
    onDismiss: () -> Unit,
    onSubmit: (CreateTrainingJobRequest) -> Unit
) {
    val approvedDatasets = datasets.filter { it.lifecycleStatus == DatasetLifecycleStatus.APPROVED }
    var jobName by remember { mutableStateOf("Yuzin QLoRA Knowledge Run") }
    val selectedModel = models.firstOrNull()
    var selectedDataset by remember { mutableStateOf(approvedDatasets.firstOrNull()) }
    var method by remember { mutableStateOf(FineTuningMethod.QLORA) }
    var hardware by remember { mutableStateOf(GpuHardwareProfile.L4_24GB) }
    var confirmedBillable by remember { mutableStateOf(false) }

    val totalRecords = selectedDataset?.recordCount ?: 500
    val (estMin, estUsd) = remember(method, hardware, totalRecords) {
        TrainingCostGovernance.estimateJobCostAndDuration(method, hardware, totalRecords, TrainingHyperparameters())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Training Job", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = jobName, onValueChange = { jobName = it }, label = { Text("Job Name *") }, singleLine = true)
                Text(
                    text = "Base Model: ${selectedModel?.let { "${it.modelId}@${it.version}" } ?: "qwen2.5-7b-instruct@1.0.0"}",
                    fontSize = 12.sp
                )
                Text(
                    text = if (approvedDatasets.isEmpty()) {
                        "No APPROVED datasets found — approve a dataset first."
                    } else {
                        "Dataset: ${selectedDataset?.name ?: ""} v${selectedDataset?.version ?: ""}"
                    },
                    fontSize = 12.sp,
                    color = if (approvedDatasets.isEmpty()) YuzinTheme.colors.error else YuzinTheme.colors.success
                )
                Text("Method", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                listOf(FineTuningMethod.QLORA, FineTuningMethod.LORA, FineTuningMethod.SFT, FineTuningMethod.EVALUATION_ONLY).forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = method == m, onClick = { method = m })
                        Text(m.label, fontSize = 11.sp)
                    }
                }
                Text("Estimated Cost: \$${"%.2f".format(Locale.US, estUsd)} (~${estMin}m on ${hardware.displayName})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = confirmedBillable,
                        onCheckedChange = { confirmedBillable = it },
                        modifier = Modifier.testTag("training_confirm_billable_checkbox")
                    )
                    Text("Confirm billable cloud compute cap (if worker connected)", fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val refs = listOfNotNull(selectedDataset?.let { DatasetVersionRef(it.id, it.version) })
                    onSubmit(
                        CreateTrainingJobRequest(
                            jobName = jobName,
                            baseModelId = selectedModel?.modelId ?: "qwen2.5-7b-instruct",
                            baseModelVersion = selectedModel?.version ?: "1.0.0",
                            datasetRefs = refs,
                            method = method,
                            hardwareProfile = hardware,
                            hyperparameters = TrainingHyperparameters(),
                            confirmedBillable = confirmedBillable
                        )
                    )
                },
                enabled = approvedDatasets.isNotEmpty() && jobName.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Submit Job")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}

@Composable
fun EditTrainingPolicyDialog(
    current: TrainingBudgetPolicy,
    onDismiss: () -> Unit,
    onSave: (TrainingBudgetPolicy) -> Unit
) {
    var enabled by remember { mutableStateOf(current.trainingExecutionEnabled) }
    var monthlyCap by remember { mutableStateOf(current.monthlyBudgetUsd.toString()) }
    var perJobCap by remember { mutableStateOf(current.perJobSpendLimitUsd.toString()) }
    var allowPrivate by remember { mutableStateOf(current.allowPrivateConversationTrainingOptIn) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Cost Governance Policy", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Enable Cloud Training Execution", fontSize = 12.sp)
                }
                OutlinedTextField(value = monthlyCap, onValueChange = { monthlyCap = it }, label = { Text("Monthly Cap (USD)") }, singleLine = true)
                OutlinedTextField(value = perJobCap, onValueChange = { perJobCap = it }, label = { Text("Per-Job Cap (USD)") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowPrivate, onCheckedChange = { allowPrivate = it })
                    Text("Allow explicit opt-in conversation datasets", fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        current.copy(
                            trainingExecutionEnabled = enabled,
                            monthlyBudgetUsd = monthlyCap.toDoubleOrNull() ?: current.monthlyBudgetUsd,
                            perJobSpendLimitUsd = perJobCap.toDoubleOrNull() ?: current.perJobSpendLimitUsd,
                            allowPrivateConversationTrainingOptIn = allowPrivate
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save Policy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}

@Composable
fun ConfigureCloudEndpointsDialog(
    current: CloudInfraEndpointConfig,
    onDismiss: () -> Unit,
    onSave: (CloudInfraEndpointConfig) -> Unit
) {
    var backendUrl by remember { mutableStateOf(current.backendApiBaseUrl) }
    var bucket by remember { mutableStateOf(current.objectStorageBucket) }
    var workerUrl by remember { mutableStateOf(current.gpuWorkerEndpointUrl) }
    var queueName by remember { mutableStateOf(current.jobQueueName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Cloud Endpoints", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = backendUrl, onValueChange = { backendUrl = it }, label = { Text("Cloud Run API HTTPS URL") }, singleLine = true)
                OutlinedTextField(value = bucket, onValueChange = { bucket = it }, label = { Text("GCS Bucket Name") }, singleLine = true)
                OutlinedTextField(value = workerUrl, onValueChange = { workerUrl = it }, label = { Text("GPU Worker HTTPS URL") }, singleLine = true)
                OutlinedTextField(value = queueName, onValueChange = { queueName = it }, label = { Text("Cloud Tasks Queue Name") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        current.copy(
                            backendApiBaseUrl = backendUrl,
                            objectStorageBucket = bucket,
                            gpuWorkerEndpointUrl = workerUrl,
                            jobQueueName = queueName
                        )
                    )
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        }
    )
}
