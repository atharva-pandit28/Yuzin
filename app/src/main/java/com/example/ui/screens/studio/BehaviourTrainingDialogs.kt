package com.example.ui.screens.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.domain.training.behaviour.BehaviourCategory
import com.example.domain.training.behaviour.BehaviourExampleRecord
import com.example.domain.training.behaviour.BehaviourTargetMethod
import com.example.ui.components.YuzinBoundedDialog

@Composable
fun BehaviourExampleEditorDialog(
    existing: BehaviourExampleRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, BehaviourCategory, List<String>, String) -> Unit
) {
    var instruction by remember { mutableStateOf(existing?.userInstruction ?: "") }
    var baseline by remember { mutableStateOf(existing?.assistantResponse ?: "") }
    var preferred by remember { mutableStateOf(existing?.preferredCorrectedResponse ?: "") }
    var language by remember { mutableStateOf(existing?.language ?: "Auto") }
    var category by remember { mutableStateOf(existing?.behaviourCategory ?: BehaviourCategory.FRIENDLY_CONVERSATION) }
    var characteristics by remember {
        mutableStateOf(existing?.expectedCharacteristics?.joinToString(", ") ?: "Natural, Clear, Accurate")
    }
    var qualityNotes by remember { mutableStateOf(existing?.qualityNotes ?: "") }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = if (existing == null) "New Behaviour Example" else "Edit Behaviour Example",
        subtitle = "Curated examples require explicit owner approval before entering prompt injection or JSONL exports.",
        confirmButton = {
            Button(
                onClick = {
                    val charsList = characteristics.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onSave(instruction, baseline, preferred, language, category, charsList, qualityNotes)
                },
                enabled = instruction.trim().length >= 4 && (preferred.trim().length >= 8 || baseline.trim().length >= 8),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save Draft")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    ) {
        OutlinedTextField(
            value = instruction,
            onValueChange = { instruction = it },
            label = { Text("User Instruction / Prompt") },
            modifier = Modifier.fillMaxWidth()
        )
        if (existing == null) {
            OutlinedTextField(
                value = baseline,
                onValueChange = { baseline = it },
                label = { Text("Observed / Baseline Reply (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = preferred,
            onValueChange = { preferred = it },
            label = { Text("Preferred Ideal Response") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = characteristics,
            onValueChange = { characteristics = it },
            label = { Text("Expected Traits (comma-separated)") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = qualityNotes,
            onValueChange = { qualityNotes = it },
            label = { Text("Quality Notes") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Auto", "English", "Hindi", "Hinglish").forEach { langOpt ->
                FilterChip(
                    selected = language == langOpt,
                    onClick = { language = langOpt },
                    label = { Text(langOpt, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BehaviourCategory.entries.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}

@Composable
fun CreateBehaviourDatasetDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, BehaviourTargetMethod) -> Unit
) {
    var name by remember { mutableStateOf("Yuzin Behaviour Dataset") }
    var desc by remember { mutableStateOf("Curated EN/Hindi/Hinglish conversational behaviour pairs") }
    var version by remember { mutableStateOf("1.1.0") }
    var method by remember { mutableStateOf(BehaviourTargetMethod.LORA) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Create Behaviour Dataset Version",
        confirmButton = {
            Button(
                onClick = { onSubmit(name, desc, version, method) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Create Version")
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
            label = { Text("Dataset Name") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = desc,
            onValueChange = { desc = it },
            label = { Text("Description") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = version,
            onValueChange = { version = it },
            label = { Text("Version (x.y.z)") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BehaviourTargetMethod.entries.forEach { m ->
                FilterChip(
                    selected = method == m,
                    onClick = { method = m },
                    label = { Text(m.name, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }
    }
}
