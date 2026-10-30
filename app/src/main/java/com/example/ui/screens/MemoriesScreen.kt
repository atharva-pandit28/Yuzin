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
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Column {
                        Text(
                            text = "What Yuzin Remembers",
                            color = YuzinTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "$totalCount memories ($confirmedCount confirmed • $inferredCount inferred)",
                            color = YuzinTextMuted,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = YuzinTextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_memory_button")
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Add Memory",
                            tint = YuzinCyanPrimary
                        )
                    }
                    IconButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.testTag("clear_memories_button")
                    ) {
                        Icon(
                            Icons.Default.DeleteSweep,
                            contentDescription = "Clear Memories",
                            tint = YuzinError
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
                    .background(YuzinSurface)
                    .border(1.dp, YuzinSurfaceBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (userProfile.memoryEnabled) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = if (userProfile.memoryEnabled) YuzinCyanPrimary else YuzinTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Private Local Memory (Room)",
                            color = YuzinTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = if (userProfile.memoryEnabled)
                            "Stored strictly on device • Passwords & secrets blacklisted"
                        else
                            "Memory paused: Yuzin will not record or recall context",
                        color = if (userProfile.memoryEnabled) YuzinTextSecondary else YuzinError,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = userProfile.memoryEnabled,
                    onCheckedChange = {
                        viewModel.updateProfile(userProfile.copy(memoryEnabled = it))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = YuzinCyanPrimary,
                        checkedTrackColor = YuzinCyanPrimary.copy(alpha = 0.3f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search memories, projects, habits…", color = YuzinTextMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = YuzinTextSecondary) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = YuzinTextMuted)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("memory_search_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = YuzinCyanPrimary,
                    unfocusedBorderColor = YuzinSurfaceBorder,
                    focusedTextColor = YuzinTextPrimary,
                    unfocusedTextColor = YuzinTextPrimary,
                    focusedContainerColor = YuzinSurface,
                    unfocusedContainerColor = YuzinSurface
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
                            selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = YuzinCyanPrimary,
                            containerColor = YuzinSurface,
                            labelColor = YuzinTextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = if (isSelected) YuzinCyanPrimary else YuzinSurfaceBorder,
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
                            tint = YuzinTextMuted,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching memories found" else "No memories in this layer yet",
                            color = YuzinTextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Yuzin naturally forms memories as you talk, or you can add one directly.",
                            color = YuzinTextMuted,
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
            containerColor = YuzinSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = YuzinError)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear All Memories?", color = YuzinTextPrimary, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text(
                    "This will permanently delete all $totalCount stored memories across all layers (Projects, Facts, Milestones, and Style preferences). Yuzin will forget everything and start fresh.",
                    color = YuzinTextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YuzinError, contentColor = Color.White)
                ) {
                    Text("Delete Everything", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = YuzinTextPrimary)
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
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.timestamp))
    }

    val layerColor = when (item.memoryLayer) {
        MemoryLayer.PROJECT -> YuzinCyanPrimary
        MemoryLayer.SEMANTIC -> YuzinVioletGlow
        MemoryLayer.EPISODIC -> Color(0xFF4ADE80) // Emerald green
        MemoryLayer.INTERACTION -> Color(0xFFFBBF24) // Amber
        MemoryLayer.SHORT_TERM -> YuzinTextSecondary
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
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
                            .background(YuzinSurfaceBorder.copy(alpha = 0.5f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.category,
                            color = YuzinTextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    // Confirmed vs Inferred visual tag
                    if (item.isConfirmed) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(YuzinCyanPrimary.copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = YuzinCyanPrimary,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Confirmed",
                                color = YuzinCyanPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFFBBF24).copy(alpha = 0.12f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                Icons.Default.TipsAndUpdates,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Inferred",
                                color = Color(0xFFFBBF24),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Inline Confirm button if inferred
                    if (item.isInferred) {
                        IconButton(
                            onClick = onConfirm,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "Confirm this memory",
                                tint = YuzinCyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = "Edit memory",
                            tint = YuzinTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete memory",
                            tint = YuzinTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Memory Content
            Text(
                text = item.content,
                color = YuzinTextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Footer: Timestamp and Source Context
            Text(
                text = "Recorded $dateStr${if (item.sourceContext.isNotBlank()) " • ${item.sourceContext}" else ""}",
                color = YuzinTextMuted,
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
        containerColor = YuzinSurface,
        title = { Text(title, color = YuzinTextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Layer Selector
                Text("Memory Layer:", color = YuzinTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                                selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = YuzinCyanPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Certainty Selector
                Text("Certainty Status:", color = YuzinTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = confidence.equals("Confirmed", true),
                        onClick = { confidence = MemoryCertainty.CONFIRMED.displayName },
                        label = { Text("Confirmed Fact", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = YuzinCyanPrimary
                        )
                    )
                    FilterChip(
                        selected = confidence.equals("Inferred", true),
                        onClick = { confidence = MemoryCertainty.INFERRED.displayName },
                        label = { Text("Inferred Preference", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFFFBBF24).copy(alpha = 0.2f),
                            selectedLabelColor = Color(0xFFFBBF24)
                        )
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Category Chips
                Text("Category:", color = YuzinTextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                                selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                                selectedLabelColor = YuzinCyanPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Content TextField
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("What should Yuzin remember? (e.g. Building an Android app in Jetpack Compose)", color = YuzinTextMuted, fontSize = 13.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YuzinCyanPrimary,
                        unfocusedBorderColor = YuzinSurfaceBorder,
                        focusedTextColor = YuzinTextPrimary,
                        unfocusedTextColor = YuzinTextPrimary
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
                    containerColor = YuzinCyanPrimary,
                    contentColor = Color(0xFF001F29)
                )
            ) {
                Text("Save Memory", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = YuzinTextPrimary)
            }
        }
    )
}
