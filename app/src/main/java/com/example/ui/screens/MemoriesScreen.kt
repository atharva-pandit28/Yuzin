package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.ui.theme.*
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
    val memories by viewModel.memories.collectAsState()
    val userProfile by viewModel.userProfile.collectAsState()
    val colors = LocalYuzinColors.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedLayerFilter by remember { mutableStateOf("ALL") }

    var memoryToEdit by remember { mutableStateOf<MemoryItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val layerOptions = listOf(
        "ALL" to "All Memories",
        MemoryLayer.PROJECT.name to "Projects & Goals",
        MemoryLayer.SEMANTIC.name to "Facts & Interests",
        MemoryLayer.EPISODIC.name to "Milestones & Past",
        MemoryLayer.INTERACTION.name to "Style & Language"
    )

    // Calculate memory stats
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

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Column {
                        Text(
                            text = "What Yuzin Remembers",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "$totalCount memories ($confirmedCount confirmed • $inferredCount inferred)",
                            color = colors.textMuted,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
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
                            Icons.Default.Add,
                            contentDescription = "Add Memory",
                            tint = colors.primary
                        )
                    }
                    IconButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_memories_button")
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear Memories",
                            tint = YuzinTheme.colors.error
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            // Memory Master Switch & Privacy Status Banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.outline, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (userProfile.memoryEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = if (userProfile.memoryEnabled) colors.primary else colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Private Local Memory (Room)",
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = if (userProfile.memoryEnabled)
                            "Stored strictly on device • Passwords & secrets blacklisted"
                        else
                            "Memory paused: Yuzin will not record or recall context",
                        color = if (userProfile.memoryEnabled) colors.textSecondary else YuzinTheme.colors.error,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = userProfile.memoryEnabled,
                    onCheckedChange = {
                        viewModel.updateProfile(userProfile.copy(memoryEnabled = it))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = colors.primary,
                        checkedTrackColor = colors.primary.copy(alpha = 0.3f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search memories, projects, habits…", color = colors.textMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.textSecondary) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = colors.textMuted)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("memory_search_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.outline,
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Layer Tabs: All, Project, Semantic, Episodic, Interaction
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
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                            selectedLabelColor = colors.primary,
                            containerColor = colors.surface,
                            labelColor = colors.textSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) colors.primary else colors.outline,
                            enabled = true,
                            selected = isSelected
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Empty state or list
            if (filteredMemories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching memories found" else "No memories in this layer yet",
                            color = colors.textSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Yuzin naturally forms memories as you talk, or you can add one directly.",
                            color = colors.textMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredMemories, key = { it.id }) { memory ->
                        LayeredMemoryCard(
                            item = memory,
                            onEdit = { memoryToEdit = memory },
                            onDelete = { viewModel.deleteMemory(memory.id) },
                            onConfirm = { viewModel.confirmMemory(memory.id) }
                        )
                    }
                }
            }
        }
    }

    // Add Memory Dialog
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

    // Edit Memory Dialog
    if (memoryToEdit != null) {
        val current = memoryToEdit!!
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

    // Clear All Confirmation Dialog
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = YuzinTheme.colors.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear All Memories?", color = colors.textPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "This will permanently delete all $totalCount stored memories across all layers (Projects, Facts, Milestones, and Style preferences). Yuzin will forget everything and start fresh.",
                    color = colors.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete Everything", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = colors.textPrimary)
                }
            }
        )
    }
}

@Composable
private fun LayeredMemoryCard(
    item: MemoryItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.timestamp))
    }

    val layerColor = when (item.memoryLayer) {
        MemoryLayer.PROJECT -> colors.primary
        MemoryLayer.SEMANTIC -> colors.secondary
        MemoryLayer.EPISODIC -> YuzinTheme.colors.success
        MemoryLayer.INTERACTION -> colors.tertiary
        MemoryLayer.SHORT_TERM -> colors.textSecondary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row: Layer Badge, Category, Certainty Badge, Actions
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
                    // Layer Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(layerColor.copy(alpha = 0.15f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = item.memoryLayer.displayName.uppercase(),
                            color = layerColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Category Pill
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.outline.copy(alpha = 0.4f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.category,
                            color = colors.textSecondary,
                            fontSize = 10.sp
                        )
                    }

                    // Confirmed vs Inferred visual tag
                    if (item.isConfirmed) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Confirmed",
                                color = colors.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.tertiary.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Default.TipsAndUpdates,
                                contentDescription = null,
                                tint = colors.tertiary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Inferred",
                                color = colors.tertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.isInferred) {
                        IconButton(
                            onClick = onConfirm,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Confirm this memory",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Edit memory",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete memory",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Memory Content
            Text(
                text = item.content,
                color = colors.textPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Footer: Timestamp and Source Context
            Text(
                text = "Recorded $dateStr${if (item.sourceContext.isNotBlank()) " • ${item.sourceContext}" else ""}",
                color = colors.textMuted,
                fontSize = 10.sp
            )
        }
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
    val colors = LocalYuzinColors.current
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Layer Selector
                Text("Memory Layer:", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layers.forEach { (layerKey, label) ->
                        FilterChip(
                            selected = layer == layerKey,
                            onClick = {
                                layer = layerKey
                                if (category !in categories) {
                                    category = when (layerKey) {
                                        MemoryLayer.PROJECT.name -> "Project"
                                        MemoryLayer.INTERACTION.name -> "Communication Style"
                                        MemoryLayer.EPISODIC.name -> "Milestone"
                                        else -> "Fact"
                                    }
                                }
                            },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                selectedLabelColor = colors.primary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Certainty Selector
                Text("Certainty Status:", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = confidence.equals("Confirmed", true),
                        onClick = { confidence = MemoryCertainty.CONFIRMED.displayName },
                        label = { Text("Confirmed Fact", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                            selectedLabelColor = colors.primary
                        )
                    )
                    FilterChip(
                        selected = confidence.equals("Inferred", true),
                        onClick = { confidence = MemoryCertainty.INFERRED.displayName },
                        label = { Text("Inferred Preference", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.tertiary.copy(alpha = 0.2f),
                            selectedLabelColor = colors.tertiary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Category Chips
                Text("Category:", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                selectedLabelColor = colors.primary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Content TextField
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("What should Yuzin remember? (e.g. Building an Android app in Jetpack Compose)", color = colors.textMuted, fontSize = 13.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outline,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (content.isNotBlank()) {
                        onConfirm(layer, category, content.trim(), confidence)
                    }
                },
                enabled = content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save Memory", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}
