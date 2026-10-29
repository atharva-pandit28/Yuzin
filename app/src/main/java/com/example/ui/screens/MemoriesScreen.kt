package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.example.data.model.MemoryItem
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
    var selectedCategory by remember { mutableStateOf("All") }

    var memoryToEdit by remember { mutableStateOf<MemoryItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val categories = listOf("All", "Goal", "Project", "Preference", "Fact", "Unresolved Plan", "Idea")

    val filteredMemories = memories.filter { item ->
        val matchesCategory = selectedCategory == "All" || item.category.equals(selectedCategory, true)
        val matchesSearch = searchQuery.isBlank() ||
                item.content.contains(searchQuery, ignoreCase = true) ||
                item.category.contains(searchQuery, ignoreCase = true)
        matchesCategory && matchesSearch
    }

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Text("What Yuzin Knows", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YuzinTextPrimary)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("add_memory_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add Memory", tint = YuzinCyanPrimary)
                    }
                    IconButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.testTag("clear_memories_button")
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Memories", tint = YuzinError)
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
            // Memory Tracking Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(YuzinSurface)
                    .border(1.dp, YuzinSurfaceBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Memory System", color = YuzinTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (userProfile.memoryEnabled) "Learning across chats" else "Memory paused",
                        color = if (userProfile.memoryEnabled) YuzinCyanPrimary else YuzinTextMuted,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = userProfile.memoryEnabled,
                    onCheckedChange = { viewModel.updateProfile(userProfile.copy(memoryEnabled = it)) },
                    colors = SwitchDefaults.colors(checkedThumbColor = YuzinCyanPrimary)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search memories…", color = YuzinTextMuted, fontSize = 14.sp) },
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

            // Category Chips
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = YuzinCyanPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (filteredMemories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Psychology, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching memories found" else "No memories recorded yet",
                            color = YuzinTextSecondary,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Yuzin will naturally remember things as you talk.",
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
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(filteredMemories, key = { it.id }) { memory ->
                        MemoryCard(
                            item = memory,
                            onEdit = { memoryToEdit = memory },
                            onDelete = { viewModel.deleteMemory(memory.id) }
                        )
                    }
                }
            }
        }
    }

    // Add Memory Dialog
    if (showAddDialog) {
        AddEditMemoryDialog(
            initialCategory = "Fact",
            initialContent = "",
            title = "Teach Yuzin Something",
            onDismiss = { showAddDialog = false },
            onConfirm = { cat, content ->
                viewModel.addMemory(category = cat, content = content, confidence = "Confirmed")
                showAddDialog = false
            }
        )
    }

    // Edit Memory Dialog
    if (memoryToEdit != null) {
        val current = memoryToEdit!!
        AddEditMemoryDialog(
            initialCategory = current.category,
            initialContent = current.content,
            title = "Edit Memory",
            onDismiss = { memoryToEdit = null },
            onConfirm = { cat, content ->
                viewModel.updateMemory(current.copy(category = cat, content = content))
                memoryToEdit = null
            }
        )
    }

    // Clear Confirmation Dialog
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = YuzinSurface,
            title = { Text("Clear All Memories?", color = YuzinTextPrimary) },
            text = { Text("This will permanently delete everything Yuzin has learned about you. Yuzin's memory will be completely reset.", color = YuzinTextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllMemories()
                        showClearConfirm = false
                    }
                ) {
                    Text("Delete Everything", color = YuzinError, fontWeight = FontWeight.Bold)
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
private fun MemoryCard(
    item: MemoryItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dateStr = remember(item.timestamp) {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(item.timestamp))
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(YuzinVioletSecondary.copy(alpha = 0.2f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(item.category.uppercase(), color = YuzinVioletGlow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = item.confidence,
                        color = if (item.confidence == "Confirmed") YuzinCyanPrimary else YuzinTextMuted,
                        fontSize = 11.sp
                    )
                }

                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit", tint = YuzinTextSecondary, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = YuzinTextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = item.content,
                color = YuzinTextPrimary,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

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
    initialCategory: String,
    initialContent: String,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (category: String, content: String) -> Unit
) {
    var category by remember { mutableStateOf(initialCategory) }
    var content by remember { mutableStateOf(initialContent) }

    val categories = listOf("Goal", "Project", "Preference", "Fact", "Unresolved Plan", "Idea")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YuzinSurface,
        title = { Text(title, color = YuzinTextPrimary) },
        text = {
            Column {
                Text("Category:", color = YuzinTextSecondary, fontSize = 12.sp)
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

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("What should Yuzin remember?", color = YuzinTextMuted) },
                    modifier = Modifier.fillMaxWidth().height(120.dp),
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
                        onConfirm(category, content.trim())
                    }
                },
                enabled = content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = YuzinTextPrimary)
            }
        }
    )
}
