package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.DocumentIngestionExtractor
import com.example.domain.knowledge.studio.KnowledgeProcessingPipeline
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.TrainingExportBundle
import com.example.domain.knowledge.studio.TrainingExportFormat
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import com.example.ui.theme.*

@Composable
fun ImportKnowledgeDocumentDialog(
    onDismiss: () -> Unit,
    onIngestUri: (Uri, String?, DocumentImportMetadataInput) -> Unit,
    onIngestBytes: (ByteArray, String, String?, DocumentImportMetadataInput) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalYuzinColors.current

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedUriFileName by remember { mutableStateOf("") }
    var useTextPaste by remember { mutableStateOf(false) }

    var pasteFileName by remember { mutableStateOf("study_notes.md") }
    var pasteContent by remember { mutableStateOf("") }
    var pasteFormat by remember { mutableStateOf(DatasetFormat.MARKDOWN) }

    var title by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var authorOrPublisher by remember { mutableStateOf("") }
    var publicationDate by remember { mutableStateOf("") }
    var license by remember { mutableStateOf("CC-BY-4.0") }
    var domainOverride by remember { mutableStateOf("Auto") }
    var privacyClassification by remember { mutableStateOf(PrivacyClassification.PUBLIC_OPEN) }
    var privateOptInConfirmed by remember { mutableStateOf(false) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedUri = uri
            selectedUriFileName = DocumentIngestionExtractor.resolveFileMetadata(context, uri).first
            useTextPaste = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                "Import Document to Knowledge Studio",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Supports PDF, DOCX, TXT, Markdown, CSV, JSON, JSONL (max 50 MB). Local RAG indexing runs on-device without GPU spend.",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useTextPaste,
                        onClick = { useTextPaste = false },
                        label = { Text("Pick File (SAF)", fontSize = 11.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = useTextPaste,
                        onClick = { useTextPaste = true },
                        label = { Text("Paste Content", fontSize = 11.sp) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_dialog_paste_mode_chip")
                    )
                }

                if (!useTextPaste) {
                    OutlinedButton(
                        onClick = {
                            openDocLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "text/plain",
                                    "text/markdown",
                                    "text/csv",
                                    "application/json",
                                    "*/*"
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_pick_file_btn")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (selectedUriFileName.isBlank()) "Choose Document via Android Files"
                            else "Selected: $selectedUriFileName",
                            fontSize = 12.sp
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = pasteFileName,
                        onValueChange = { pasteFileName = it },
                        label = { Text("File Name (e.g. notes.md, data.csv)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_paste_filename_input")
                    )
                    OutlinedTextField(
                        value = pasteContent,
                        onValueChange = { pasteContent = it },
                        label = { Text("Document Text / CSV / JSON / Markdown") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_paste_content_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(DatasetFormat.MARKDOWN, DatasetFormat.TXT, DatasetFormat.CSV, DatasetFormat.JSON, DatasetFormat.JSONL).forEach { fmt ->
                            FilterChip(
                                selected = pasteFormat == fmt,
                                onClick = { pasteFormat = fmt },
                                label = { Text(fmt.extension.uppercase(), fontSize = 10.sp) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (optional; derived from doc if blank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = source,
                    onValueChange = { source = it },
                    label = { Text("Source / Origin (e.g. OpenStax Physics, WHO Notes)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("knowledge_source_input")
                )
                OutlinedTextField(
                    value = authorOrPublisher,
                    onValueChange = { authorOrPublisher = it },
                    label = { Text("Author / Publisher (optional — never invented)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = publicationDate,
                    onValueChange = { publicationDate = it },
                    label = { Text("Publication Date (optional, e.g. 2025-09)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = license,
                    onValueChange = { license = it },
                    label = { Text("License (e.g. CC-BY-4.0, MIT, Proprietary, Unspecified)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Domain Classification", color = colors.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                FlowDomainPicker(
                    options = listOf("Auto") + KnowledgeProcessingPipeline.STUDIO_DOMAINS,
                    selected = domainOverride,
                    onSelect = { domainOverride = it }
                )

                Text("Privacy & Training Eligibility", color = colors.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                PrivacyClassification.entries.forEach { cls ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = privacyClassification == cls,
                            onClick = { privacyClassification = cls }
                        )
                        Text(cls.label, color = colors.textPrimary, fontSize = 11.sp)
                    }
                }
                if (privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = privateOptInConfirmed,
                            onCheckedChange = { privateOptInConfirmed = it }
                        )
                        Text(
                            "Explicit opt-in: allow this private data for future export/use",
                            color = colors.textPrimary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val metadata = DocumentImportMetadataInput(
                        title = title.trim().ifBlank { null },
                        source = source.trim(),
                        authorOrPublisher = authorOrPublisher.trim().ifBlank { null },
                        publicationDate = publicationDate.trim().ifBlank { null },
                        license = license.trim().ifBlank { "Unspecified" },
                        provenance = source.trim(),
                        domainOverride = if (domainOverride == "Auto") null else domainOverride,
                        privacyClassification = privacyClassification,
                        privateConversationOptInConfirmed = privateOptInConfirmed
                    )
                    if (!useTextPaste && selectedUri != null) {
                        onIngestUri(selectedUri!!, selectedUriFileName, metadata)
                    } else if (useTextPaste) {
                        val safeName = pasteFileName.trim().ifBlank { "notes.${pasteFormat.extension}" }
                        onIngestBytes(pasteContent.toByteArray(Charsets.UTF_8), safeName, pasteFormat.mimeType, metadata)
                    }
                },
                enabled = (!useTextPaste && selectedUri != null) || (useTextPaste && pasteContent.isNotBlank()),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_submit_import_btn")
            ) {
                Text("Process Document")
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
private fun FlowDomainPicker(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowItems.forEach { option ->
                    FilterChip(
                        selected = selected == option,
                        onClick = { onSelect(option) },
                        label = { Text(option, fontSize = 10.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ExportKnowledgeCorpusDialog(
    latestBundle: TrainingExportBundle?,
    eligibleDocCount: Int,
    onDismiss: () -> Unit,
    onGenerateExport: (TrainingExportFormat) -> Unit
) {
    val context = LocalContext.current
    val colors = LocalYuzinColors.current
    var selectedFormat by remember { mutableStateOf(TrainingExportFormat.INSTRUCTION) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text("Export Approved Training Corpus", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Exports approved, open-licensed, non-PII Knowledge Library records into JSONL. Private conversations without explicit opt-in are strictly excluded. Note: This exports training files only — RAG retrieval does not modify model weights or start GPU jobs.",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
                Text(
                    text = "Eligible approved documents: $eligibleDocCount",
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                TrainingExportFormat.entries.forEach { fmt ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedFormat == fmt, onClick = { selectedFormat = fmt })
                        Text(fmt.label, color = colors.textPrimary, fontSize = 12.sp)
                    }
                }
                if (latestBundle != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(1.dp, colors.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("knowledge_export_preview")
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${latestBundle.format.label} • ${latestBundle.recordCount} lines from ${latestBundle.documentCount} docs",
                                color = YuzinTheme.colors.success,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                            Text(
                                "SHA-256: ${latestBundle.checksumSha256.take(16)}...",
                                color = colors.textMuted,
                                fontSize = 10.sp
                            )
                            Text(
                                latestBundle.payloadJsonl.take(260),
                                color = colors.textSecondary,
                                fontSize = 10.sp
                            )
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Yuzin Export JSONL", latestBundle.payloadJsonl))
                                    Toast.makeText(context, "Copied ${latestBundle.recordCount} JSONL records", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy JSONL", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onGenerateExport(selectedFormat) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_generate_export_btn")
            ) {
                Text("Generate JSONL")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Close")
            }
        }
    )
}

@Composable
fun RegisterLiveInfoSourceDialog(
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        category: LiveFeedCategory,
        endpointUrl: String,
        license: String,
        refreshMinutes: Int,
        rateLimitPerHour: Int,
        freshnessMinutes: Int,
        requiresApiKey: Boolean
    ) -> Unit
) {
    val colors = LocalYuzinColors.current
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(LiveFeedCategory.PUBLIC_RESEARCH_API) }
    var url by remember { mutableStateOf("https://api.example.org/v1/feed") }
    var license by remember { mutableStateOf("CC-BY-4.0 / Public API Terms") }
    var refreshMinutes by remember { mutableStateOf("60") }
    var rateLimit by remember { mutableStateOf("30") }
    var freshnessMinutes by remember { mutableStateOf("120") }
    var requiresApiKey by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text("Register Live Source Scaffold", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Prepares provider adapter metadata, rate limits, and freshness SLA. Remains NOT_CONNECTED until a verified backend connector is enabled (no scraping).",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Provider Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_source_name_input")
                )
                LiveFeedCategory.entries.forEach { cat ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = category == cat, onClick = { category = cat })
                        Text(cat.displayName, color = colors.textPrimary, fontSize = 11.sp)
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("HTTPS Endpoint Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = license,
                    onValueChange = { license = it },
                    label = { Text("License & API Terms") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = refreshMinutes,
                        onValueChange = { refreshMinutes = it.filter(Char::isDigit) },
                        label = { Text("Refresh (m)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rateLimit,
                        onValueChange = { rateLimit = it.filter(Char::isDigit) },
                        label = { Text("Limit /hr") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = freshnessMinutes,
                        onValueChange = { freshnessMinutes = it.filter(Char::isDigit) },
                        label = { Text("SLA (m)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = requiresApiKey, onCheckedChange = { requiresApiKey = it })
                    Text("Requires Secrets Panel API key", color = colors.textPrimary, fontSize = 11.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        name,
                        category,
                        url,
                        license,
                        refreshMinutes.toIntOrNull() ?: 60,
                        rateLimit.toIntOrNull() ?: 30,
                        freshnessMinutes.toIntOrNull() ?: 120,
                        requiresApiKey
                    )
                },
                enabled = name.trim().length >= 3 && license.isNotBlank() && url.startsWith("https://"),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("live_source_submit_btn")
            ) {
                Text("Register Scaffold")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}
