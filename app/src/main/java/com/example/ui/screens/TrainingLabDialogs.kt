package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.training.CloudInfraEndpointConfig
import com.example.domain.training.DatasetFormat
import com.example.domain.training.DatasetLifecycleStatus
import com.example.domain.training.DatasetRecord
import com.example.domain.training.DatasetType
import com.example.domain.training.DatasetVersionRef
import com.example.domain.training.FineTuningMethod
import com.example.domain.training.GpuHardwareProfile
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.RegisteredModelRecord
import com.example.domain.training.TrainingBudgetPolicy
import com.example.domain.training.TrainingCostGovernance
import com.example.domain.training.TrainingHyperparameters
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.theme.YuzinTheme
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
    val modelFormat: com.example.domain.training.ModelFormat,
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
    val selectedType by remember { mutableStateOf(DatasetType.CURATED_KNOWLEDGE) }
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

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Register Training Dataset",
        subtitle = "Metadata-first registration with license, provenance, and PII validation.",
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
    ) {
        OutlinedButton(
            onClick = { pickerLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Pick File Metadata ($fileName)", style = MaterialTheme.typography.labelLarge)
        }
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Dataset Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description & Provenance *") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Domain / Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = source, onValueChange = { source = it }, label = { Text("Source *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text("License *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = recordCountText, onValueChange = { recordCountText = it.filter(Char::isDigit) }, label = { Text("Estimated Records") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        Text("Privacy Classification", style = MaterialTheme.typography.labelLarge)
        PrivacyClassification.entries.filter { it != PrivacyClassification.RESTRICTED_PII_BLOCKED }.forEach { cls ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selectedPrivacy == cls, onClick = { selectedPrivacy = cls })
                Text(cls.label, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (selectedPrivacy == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = privateOptInConfirmed, onCheckedChange = { privateOptInConfirmed = it })
                Text("I explicitly opt in to include redacted conversation data", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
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

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Register Open-Weight Model",
        subtitle = "Metadata only — no weights are downloaded onto the device.",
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
                            modelFormat = com.example.domain.training.ModelFormat.SAFETENSORS,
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
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    ) {
        OutlinedTextField(value = modelId, onValueChange = { modelId = it }, label = { Text("Model ID *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = provider, onValueChange = { provider = it }, label = { Text("Provider / Family") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = params, onValueChange = { params = it }, label = { Text("Parameters (e.g. 7B)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text("License *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = repo, onValueChange = { repo = it }, label = { Text("Source Repository") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text("Version") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = parentId, onValueChange = { parentId = it }, label = { Text("Parent Base Model ID (Lineage)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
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
    val selectedDataset = remember(approvedDatasets) { approvedDatasets.firstOrNull() }
    var method by remember { mutableStateOf(FineTuningMethod.QLORA) }
    val hardware by remember { mutableStateOf(GpuHardwareProfile.L4_24GB) }
    var confirmedBillable by remember { mutableStateOf(false) }

    val totalRecords = selectedDataset?.recordCount ?: 500
    val (estMin, estUsd) = remember(method, hardware, totalRecords) {
        TrainingCostGovernance.estimateJobCostAndDuration(method, hardware, totalRecords, TrainingHyperparameters())
    }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Create Training Job",
        subtitle = "Unconfigured GPU workers report WORKER_NOT_CONFIGURED truthfully without incurring spend.",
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
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    ) {
        OutlinedTextField(value = jobName, onValueChange = { jobName = it }, label = { Text("Job Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(
            text = "Base Model: ${selectedModel?.let { "${it.modelId}@${it.version}" } ?: "qwen2.5-7b-instruct@1.0.0"}",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = if (approvedDatasets.isEmpty()) {
                "No APPROVED datasets found — approve a dataset first."
            } else {
                "Dataset: ${selectedDataset?.name ?: ""} v${selectedDataset?.version ?: ""}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (approvedDatasets.isEmpty()) YuzinTheme.colors.error else YuzinTheme.colors.success
        )
        Text("Method", style = MaterialTheme.typography.labelLarge)
        listOf(FineTuningMethod.QLORA, FineTuningMethod.LORA, FineTuningMethod.SFT, FineTuningMethod.EVALUATION_ONLY).forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = method == m, onClick = { method = m })
                Text(m.label, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            text = "Estimated Cost: \$${"%.2f".format(Locale.US, estUsd)} (~${estMin}m on ${hardware.displayName})",
            style = MaterialTheme.typography.labelLarge
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = confirmedBillable,
                onCheckedChange = { confirmedBillable = it },
                modifier = Modifier.testTag("training_confirm_billable_checkbox")
            )
            Text("Confirm billable cloud compute cap (if worker connected)", style = MaterialTheme.typography.bodySmall)
        }
    }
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

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Edit Cost Governance Policy",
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
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = enabled, onCheckedChange = { enabled = it })
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enable Cloud Training Execution", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedTextField(value = monthlyCap, onValueChange = { monthlyCap = it }, label = { Text("Monthly Cap (USD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = perJobCap, onValueChange = { perJobCap = it }, label = { Text("Per-Job Cap (USD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = allowPrivate, onCheckedChange = { allowPrivate = it })
            Text("Allow explicit opt-in conversation datasets", style = MaterialTheme.typography.bodySmall)
        }
    }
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

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Configure Cloud Endpoints",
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
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    ) {
        OutlinedTextField(value = backendUrl, onValueChange = { backendUrl = it }, label = { Text("Cloud Run API HTTPS URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = bucket, onValueChange = { bucket = it }, label = { Text("GCS Bucket Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = workerUrl, onValueChange = { workerUrl = it }, label = { Text("GPU Worker HTTPS URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = queueName, onValueChange = { queueName = it }, label = { Text("Cloud Tasks Queue Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    }
}
