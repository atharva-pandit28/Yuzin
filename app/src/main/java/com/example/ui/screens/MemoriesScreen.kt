package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AuthState
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoriesScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    var searchQuery by remember { mutableStateOf("") }
    var selectedLayerFilter by remember { mutableStateOf("ALL") }

    var memoryToEdit by remember { mutableStateOf<MemoryItem?>(null) }
    var memoryToDelete by remember { mutableStateOf<MemoryItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val layerOptions = listOf(
        "ALL" to "All Memories",
        MemoryLayer.PROJECT.name to "Projects & Goals",
        MemoryLayer.SEMANTIC.name to "Facts & Interests",
        MemoryLayer.EPISODIC.name to "Milestones & Past",
        MemoryLayer.INTERACTION.name to "Style & Language"
    )

    val totalCount = memories.size
    val confirmedCount = memories.count { it.isConfirmed }
    val inferredCount = memories.count { it.isInferred }

    val filteredMemories = remember(memories, selectedLayerFilter, searchQuery) {
        memories.filter { item ->
            val matchesLayer = selectedLayerFilter == "ALL" ||
                item.layer.equals(selectedLayerFilter, ignoreCase = true)
            val matchesSearch = searchQuery.isBlank() ||
                item.content.contains(searchQuery, ignoreCase = true) ||
                item.category.contains(searchQuery, ignoreCase = true) ||
                item.layer.contains(searchQuery, ignoreCase = true)
            matchesLayer && matchesSearch
        }
    }

    val ownerScopeLabel = when (val auth = authState) {
        is AuthState.SignedIn -> auth.email.ifBlank { auth.displayName.ifBlank { auth.uid } }
        else -> "Guest (local_user on this device)"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Column {
                        Text(
                            text = "What Yuzin Remembers",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$totalCount memories ($confirmedCount confirmed • $inferredCount inferred)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("memories_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_memory_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Add Memory",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = { showClearConfirm = true },
                        enabled = totalCount > 0,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_memories_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear All Memories",
                            tint = if (totalCount > 0) semantic.error else MaterialTheme.colorScheme.onSurfaceVariant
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
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                // Account Owner Isolation Indicator
                YuzinStatusBanner(
                    title = "Account Scope: $ownerScopeLabel",
                    message = "Saved memories belong strictly to this profile and are never shared across accounts.",
                    severity = YuzinBannerSeverity.INFO,
                    modifier = Modifier.testTag("memories_owner_banner")
                )

                // Saved Memories vs Conversation History Explainer + Pause Switch
                YuzinSurfaceCard(modifier = Modifier.testTag("memories_scope_explainer")) {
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
                                .padding(end = YuzinTheme.spacing.sm)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (userProfile.memoryEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    tint = if (userProfile.memoryEnabled) MaterialTheme.colorScheme.primary else semantic.warning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (userProfile.memoryEnabled) "Memory Learning Active" else "Memory Paused",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (userProfile.memoryEnabled) {
                                    "Saved memories are short facts recalled in future chats — separate from full Conversation History transcripts. Sensitive secrets remain filtered."
                                } else {
                                    "Paused: Yuzin will not save new memories or recall saved facts until resumed."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (userProfile.memoryEnabled) MaterialTheme.colorScheme.onSurfaceVariant else semantic.warning
                            )
                        }
                        Switch(
                            checked = userProfile.memoryEnabled,
                            onCheckedChange = {
                                viewModel.updateProfile(userProfile.copy(memoryEnabled = it))
                            },
                            modifier = Modifier.testTag("memories_enabled_switch")
                        )
                    }
                }

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search memories, projects, habits…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = YuzinTheme.spacing.inputMinHeight)
                        .testTag("memory_search_input"),
                    shape = YuzinComponentShapes.Card,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    singleLine = true
                )

                // Layer Filter Chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(layerOptions) { (key, label) ->
                        val isSelected = selectedLayerFilter == key
                        val count = if (key == "ALL") totalCount else memories.count { it.layer.equals(key, ignoreCase = true) }

                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedLayerFilter = key },
                            label = {
                                Text(
                                    text = "$label ($count)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                enabled = true,
                                selected = isSelected
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                // Memory List or Empty State
                if (filteredMemories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                            modifier = Modifier.padding(YuzinTheme.spacing.lg)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matching memories found" else "No memories in this layer yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Yuzin saves key preferences as you chat, or you can add one manually with + above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("memories_list"),
                        contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
                    ) {
                        items(filteredMemories, key = { it.id }) { memory ->
                            LayeredMemoryCard(
                                item = memory,
                                onEdit = { memoryToEdit = memory },
                                onRequestDelete = { memoryToDelete = memory },
                                onConfirm = { viewModel.confirmMemory(memory.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddEditMemoryDialog(
            initialLayer = if (selectedLayerFilter == "ALL") MemoryLayer.SEMANTIC.name else selectedLayerFilter,
            initialCategory = "Fact",
            initialContent = "",
            initialConfidence = MemoryCertainty.CONFIRMED.displayName,
            title = "Teach Yuzin Something",
            onDismiss = { showAddDialog = false },
            onConfirm = { layer, cat, content, conf ->
                viewModel.addMemory(
                    category = cat,
                    content = content,
                    confidence = conf,
                    layer = layer
                )
                showAddDialog = false
            }
        )
    }

    memoryToEdit?.let { current ->
        AddEditMemoryDialog(
            initialLayer = current.layer,
            initialCategory = current.category,
            initialContent = current.content,
            initialConfidence = current.confidence,
            title = "Edit Memory",
            onDismiss = { memoryToEdit = null },
            onConfirm = { layer, cat, content, conf ->
                viewModel.updateMemory(
                    current.copy(
                        layer = layer,
                        category = cat,
                        content = content,
                        confidence = conf
                    )
                )
                memoryToEdit = null
            }
        )
    }

    memoryToDelete?.let { target ->
        YuzinBoundedDialog(
            onDismissRequest = { memoryToDelete = null },
            title = "Delete Saved Memory?",
            subtitle = "This removes the memory from Yuzin's recall, while leaving past conversation transcripts intact.",
            modifier = Modifier.testTag("confirm_delete_memory_dialog"),
            confirmButton = {
                YuzinDestructiveButton(
                    onClick = {
                        viewModel.deleteMemory(target.id)
                        memoryToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_memory_btn")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { memoryToDelete = null },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        ) {
            YuzinSurfaceCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentPadding = YuzinTheme.spacing.sm
            ) {
                Text(
                    text = target.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    if (showClearConfirm) {
        YuzinBoundedDialog(
            onDismissRequest = { showClearConfirm = false },
            title = "Clear All Memories?",
            subtitle = "Only saved memories for $ownerScopeLabel will be deleted.",
            modifier = Modifier.testTag("confirm_clear_all_memories_dialog"),
            confirmButton = {
                YuzinDestructiveButton(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearConfirm = false
                    },
                    modifier = Modifier.testTag("confirm_clear_all_memories_btn")
                ) {
                    Text("Delete Everything")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Text(
                text = "This permanently deletes all $totalCount saved memories across Projects, Facts, Milestones, and Style layers. Your Conversation History threads in the drawer remain separate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LayeredMemoryCard(
    item: MemoryItem,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit,
    onConfirm: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.timestamp))
    }

    val layerColor = when (item.memoryLayer) {
        MemoryLayer.PROJECT -> MaterialTheme.colorScheme.primary
        MemoryLayer.SEMANTIC -> MaterialTheme.colorScheme.secondary
        MemoryLayer.EPISODIC -> semantic.success
        MemoryLayer.INTERACTION -> MaterialTheme.colorScheme.tertiary
        MemoryLayer.SHORT_TERM -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("memory_card_${item.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                YuzinBadge(
                    label = item.memoryLayer.displayName.uppercase(),
                    containerColor = layerColor.copy(alpha = 0.14f),
                    contentColor = layerColor
                )
                YuzinBadge(label = item.category)
                if (item.isConfirmed) {
                    YuzinBadge(
                        label = "Confirmed",
                        icon = Icons.Rounded.CheckCircle,
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                } else {
                    YuzinBadge(
                        label = "Inferred",
                        icon = Icons.Rounded.TipsAndUpdates,
                        containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                        contentColor = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.isInferred) {
                    IconButton(
                        onClick = onConfirm,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_memory_btn_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Confirm this memory",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_memory_btn_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit memory",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_memory_btn_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete memory",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = item.content,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = "Recorded $dateStr${if (item.sourceContext.isNotBlank()) " • ${item.sourceContext}" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddEditMemoryDialog(
    initialLayer: String,
    initialCategory: String,
    initialContent: String,
    initialConfidence: String,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (layer: String, category: String, content: String, confidence: String) -> Unit
) {
    var layer by remember { mutableStateOf(initialLayer) }
    var category by remember { mutableStateOf(initialCategory) }
    var content by remember { mutableStateOf(initialContent) }
    var confidence by remember { mutableStateOf(initialConfidence) }

    val layers = listOf(
        MemoryLayer.PROJECT.name to "Project",
        MemoryLayer.SEMANTIC.name to "Semantic",
        MemoryLayer.EPISODIC.name to "Episodic",
        MemoryLayer.INTERACTION.name to "Interaction"
    )

    val categories = when (layer) {
        MemoryLayer.PROJECT.name -> listOf("Project", "Goal", "Architecture", "Decision", "Milestone")
        MemoryLayer.INTERACTION.name -> listOf("Communication Style", "Language Preference", "Tone", "Brevity")
        MemoryLayer.EPISODIC.name -> listOf("Milestone", "Past Conversation", "Life Event")
        else -> listOf("Fact", "Preference", "Interest", "Habit", "Belief")
    }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    if (content.isNotBlank()) {
                        onConfirm(layer, category, content.trim(), confidence)
                    }
                },
                enabled = content.isNotBlank(),
                modifier = Modifier.testTag("save_memory_dialog_btn")
            ) {
                Text("Save Memory")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    ) {
        Text(
            text = "Memory Layer",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            layers.forEach { (layerKey, label) ->
                FilterChip(
                    selected = layer == layerKey,
                    onClick = {
                        layer = layerKey
                        val nextCats = when (layerKey) {
                            MemoryLayer.PROJECT.name -> listOf("Project", "Goal", "Architecture", "Decision", "Milestone")
                            MemoryLayer.INTERACTION.name -> listOf("Communication Style", "Language Preference", "Tone", "Brevity")
                            MemoryLayer.EPISODIC.name -> listOf("Milestone", "Past Conversation", "Life Event")
                            else -> listOf("Fact", "Preference", "Interest", "Habit", "Belief")
                        }
                        if (category !in nextCats) {
                            category = nextCats.first()
                        }
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        Text(
            text = "Certainty Status",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = confidence.equals("Confirmed", true),
                onClick = { confidence = MemoryCertainty.CONFIRMED.displayName },
                label = { Text("Confirmed Fact", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            FilterChip(
                selected = confidence.equals("Inferred", true),
                onClick = { confidence = MemoryCertainty.INFERRED.displayName },
                label = { Text("Inferred Preference", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.minimumInteractiveComponentSize()
            )
        }

        Text(
            text = "Category",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            placeholder = {
                Text(
                    text = "What should Yuzin remember? (e.g. Building an Android app in Jetpack Compose)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 110.dp)
                .testTag("memory_content_input"),
            shape = YuzinComponentShapes.Card,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
    }
}
