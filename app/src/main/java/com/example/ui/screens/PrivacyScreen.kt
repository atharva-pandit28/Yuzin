package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val userProfile by viewModel.userProfile.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val scrollState = rememberScrollState()

    var showPurgeConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Text("Privacy & Storage", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = YuzinTextPrimary)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Local-First Guarantee
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinCyanPrimary.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("100% Local-First Architecture", color = YuzinCyanPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Your conversations, evolving memories, and personality preferences are stored solely on your device inside a local Room SQLite database.",
                            color = YuzinTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            SectionHeader("What is Sent to AI")
            PrivacyItem(
                icon = Icons.AutoMirrored.Filled.Send,
                title = "Active Conversation Context",
                description = "When you send a message, your current question, recent messages in this session, and your relevant learned memories are sent to Google Gemini to formulate Yuzin's response."
            )

            Spacer(modifier = Modifier.height(14.dp))

            SectionHeader("What is NEVER Sent or Stored")
            PrivacyItem(
                icon = Icons.Default.MicNone,
                title = "Raw Audio Recordings",
                description = "Speech recognition runs locally via Android speech APIs. Raw microphone audio is never saved to disk or uploaded to any server."
            )
            Spacer(modifier = Modifier.height(8.dp))
            PrivacyItem(
                icon = Icons.Default.CloudOff,
                title = "No Cloud Tracking",
                description = "Your chat history is never indexed for advertising, and no personal telemetry is sold."
            )

            Spacer(modifier = Modifier.height(24.dp))

            SectionHeader("Data Management")

            // Export Memories
            OutlinedButton(
                onClick = {
                    val formatted = memories.joinToString("\n\n") {
                        "[${it.category}] (${it.confidence})\n${it.content}\nSource: ${it.sourceContext}"
                    }
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Memories Export", formatted))
                    Toast.makeText(context, "Exported ${memories.size} memories to clipboard!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_data_btn"),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = YuzinCyanPrimary),
                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                    brush = androidx.compose.ui.graphics.SolidColor(YuzinCyanPrimary.copy(alpha = 0.5f))
                )
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Export All Memories to Clipboard")
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Factory Reset / Purge
            Button(
                onClick = { showPurgeConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("purge_all_data_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinError.copy(alpha = 0.85f))
            ) {
                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Purge All Data & Reset Yuzin", color = Color.White, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            containerColor = YuzinSurface,
            title = { Text("Purge All Data?", color = YuzinTextPrimary) },
            text = { Text("This will permanently erase all conversations, all saved memories, and your personality configuration. You will be taken back to the first-run meet-and-greet.", color = YuzinTextSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllData()
                        showPurgeConfirm = false
                        onBack()
                    }
                ) {
                    Text("Purge Everything", color = YuzinError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeConfirm = false }) {
                    Text("Cancel", color = YuzinTextPrimary)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = YuzinCyanPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun PrivacyItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = YuzinVioletGlow, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, color = YuzinTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(modifier = Modifier.height(3.dp))
                Text(description, color = YuzinTextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}
