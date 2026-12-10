package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.DocumentIngestionExtractor
import com.example.domain.knowledge.studio.KnowledgeCollectionRecord
import com.example.domain.knowledge.studio.KnowledgeProcessingPipeline
import com.example.domain.knowledge.studio.KnowledgeStudioManager
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.TrainingExportBundle
import com.example.domain.knowledge.studio.TrainingExportFormat
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun ImportKnowledgeDocumentDialog(
    onDismiss: () -> Unit,
    onIngestUri: (Uri, String?, DocumentImportMetadataInput) -> Unit,
    onIngestBytes: (ByteArray, String, String?, DocumentImportMetadataInput) -> Unit,
    collections: List<KnowledgeCollectionRecord> = emptyList(),
    initialCollectionId: String = KnowledgeStudioManager.DEFAULT_COLLECTION_ID
) {
    val context = LocalContext.current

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
    var selectedCollectionId by remember(initialCollectionId) {
        mutableStateOf(
            if (initialCollectionId == "All" || initialCollectionId.isBlank()) {
                KnowledgeStudioManager.DEFAULT_COLLECTION_ID
            } else {
                initialCollectionId
            }
        )
    }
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

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Import Document to Knowledge Studio",
        subtitle = "Supports PDF, DOCX, HTML, TXT, Markdown, CSV, JSON, JSONL (max 50 MB). Local RAG indexing runs on-device without GPU spend.",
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
                        privateConversationOptInConfirmed = privateOptInConfirmed,
                        datasetId = selectedCollectionId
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
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !useTextPaste,
                onClick = { useTextPaste = false },
                label = { Text("Pick File (SAF)", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            FilterChip(
                selected = useTextPaste,
                onClick = { useTextPaste = true },
                label = { Text("Paste Content", style = MaterialTheme.typography.labelMedium) },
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
                            "text/html",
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
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (selectedUriFileName.isBlank()) "Choose Document via Android Files" else "Selected: $selectedUriFileName",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        } else {
            OutlinedTextField(
                value = pasteFileName,
                onValueChange = { pasteFileName = it },
                label = { Text("File Name (e.g. notes.md, guide.html, data.csv)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_paste_filename_input")
            )
            OutlinedTextField(
                value = pasteContent,
                onValueChange = { pasteContent = it },
                label = { Text("Document Text / HTML / CSV / JSON / Markdown") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_paste_content_input")
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    DatasetFormat.MARKDOWN,
                    DatasetFormat.HTML,
                    DatasetFormat.TXT,
                    DatasetFormat.CSV,
                    DatasetFormat.JSON,
                    DatasetFormat.JSONL
                ).forEach { fmt ->
                    FilterChip(
                        selected = pasteFormat == fmt,
                        onClick = { pasteFormat = fmt },
                        label = { Text(fmt.extension.uppercase(), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_paste_format_chip_${fmt.extension}")
                    )
                }
            }
        }

        if (collections.isNotEmpty()) {
            Text(
                text = "Target Collection",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                collections.forEach { col ->
                    FilterChip(
                        selected = selectedCollectionId == col.collectionId,
                        onClick = { selectedCollectionId = col.collectionId },
                        label = { Text(col.name, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_import_collection_chip_${col.collectionId}")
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

        Text(
            text = "Domain Classification",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        FlowDomainPicker(
            options = listOf("Auto") + KnowledgeProcessingPipeline.STUDIO_DOMAINS,
            selected = domainOverride,
            onSelect = { domainOverride = it }
        )

        Text(
            text = "Privacy & Training Eligibility",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        PrivacyClassification.entries.forEach { cls ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = privacyClassification == cls,
                    onClick = { privacyClassification = cls }
                )
                Text(cls.label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = privateOptInConfirmed,
                    onCheckedChange = { privateOptInConfirmed = it }
                )
                Text(
                    text = "Explicit opt-in: allow this private data for future export/use",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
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
                        label = { Text(option, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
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
    val semantic = YuzinTheme.colors
    var selectedFormat by remember { mutableStateOf(TrainingExportFormat.INSTRUCTION) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Export Approved Training Corpus",
        subtitle = "Exports approved, open-licensed, non-PII Knowledge Library records into JSONL. Private conversations without explicit opt-in are strictly excluded.",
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
    ) {
        Text(
            text = "Eligible approved documents: $eligibleDocCount (Export creates training files only — it never triggers GPU training.)",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
        TrainingExportFormat.entries.forEach { fmt ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selectedFormat == fmt, onClick = { selectedFormat = fmt })
                Text(fmt.label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (latestBundle != null) {
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_export_preview")
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${latestBundle.format.label} • ${latestBundle.recordCount} lines from ${latestBundle.documentCount} docs",
                        color = semantic.success,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "SHA-256: ${latestBundle.checksumSha256.take(16)}...",
                        color = semantic.textMuted,
                        style = YuzinTheme.typography.technical
                    )
                    Text(
                        text = latestBundle.payloadJsonl.take(260),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = YuzinTheme.typography.technical
                    )
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Yuzin Export JSONL", latestBundle.payloadJsonl))
                            Toast.makeText(context, "Copied ${latestBundle.recordCount} JSONL records", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy JSONL", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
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
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(LiveFeedCategory.PUBLIC_RESEARCH_API) }
    var url by remember { mutableStateOf("https://api.example.org/v1/feed") }
    var license by remember { mutableStateOf("CC-BY-4.0 / Public API Terms") }
    var refreshMinutes by remember { mutableStateOf("60") }
    var rateLimit by remember { mutableStateOf("30") }
    var freshnessMinutes by remember { mutableStateOf("120") }
    var requiresApiKey by remember { mutableStateOf(true) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Register Live Source Scaffold",
        subtitle = "Prepares provider adapter metadata, rate limits, and freshness SLA. Remains NOT_CONNECTED until a verified backend connector is enabled.",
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
    ) {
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
                Text(cat.displayName, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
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
            Text(
                text = "Requires Secrets Panel API key",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun ManageKnowledgeCollectionsDialog(
    collections: List<KnowledgeCollectionRecord>,
    onDismiss: () -> Unit,
    onCreateCollection: (String, String) -> Unit,
    onRenameCollection: (String, String) -> Unit,
    onDeleteCollection: (String, Boolean) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newDesc by remember { mutableStateOf("") }
    var renameTargetId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var cascadeDelete by remember { mutableStateOf(false) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Knowledge Collections",
        subtitle = "Organize your Knowledge Library into topic folders. Deleting a non-default collection keeps documents in General Library unless cascade delete is checked.",
        confirmButton = {
            Button(
                onClick = {
                    if (newName.trim().length >= 2) {
                        onCreateCollection(newName.trim(), newDesc.trim())
                        newName = ""
                        newDesc = ""
                    }
                },
                enabled = newName.trim().length >= 2,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_create_collection_submit_btn")
            ) {
                Text("Create Collection")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_collections_close_btn")
            ) {
                Text("Close")
            }
        }
    ) {
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("New Collection Name (e.g. Exam Prep, Engineering)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("knowledge_new_collection_name_input")
        )
        OutlinedTextField(
            value = newDesc,
            onValueChange = { newDesc = it },
            label = { Text("Description (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = cascadeDelete,
                onCheckedChange = { cascadeDelete = it },
                modifier = Modifier.testTag("knowledge_cascade_delete_checkbox")
            )
            Text(
                text = "Also delete contained documents when deleting a collection",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        collections.forEach { col ->
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_collection_row_${col.collectionId}")
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${col.name} (${col.documentCount} docs • ${col.approvedDocumentCount} approved)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (col.description.isNotBlank()) {
                        Text(
                            text = col.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (col.collectionId != KnowledgeStudioManager.DEFAULT_COLLECTION_ID) {
                        if (renameTargetId == col.collectionId) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = renameText,
                                    onValueChange = { renameText = it },
                                    label = { Text("Rename") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (renameText.trim().length >= 2) {
                                            onRenameCollection(col.collectionId, renameText.trim())
                                            renameTargetId = null
                                            renameText = ""
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Save")
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        renameTargetId = col.collectionId
                                        renameText = col.name
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("knowledge_rename_col_btn_${col.collectionId}")
                                ) {
                                    Text("Rename")
                                }
                                YuzinDestructiveButton(
                                    onClick = { onDeleteCollection(col.collectionId, cascadeDelete) },
                                    modifier = Modifier.testTag("knowledge_delete_col_btn_${col.collectionId}")
                                ) {
                                    Text("Delete")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

