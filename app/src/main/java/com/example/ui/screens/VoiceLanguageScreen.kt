package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.example.domain.speech.HindiVoiceAvailability
import com.example.domain.speech.TtsEngineMode
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceLanguageScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val userProfile by viewModel.userProfile.collectAsState()
    val colors = LocalYuzinColors.current
    val hindiStatus by viewModel.ttsService.hindiVoiceStatus.collectAsState()
    val isSpeaking by viewModel.ttsService.isSpeaking.collectAsState()
    val wakeStatus by WakePhraseManager.status.collectAsState()
    val scrollState = rememberScrollState()

    var nicknameInput by remember(userProfile.aiNickname) { mutableStateOf(userProfile.aiNickname) }
    var wakePhraseInput by remember(userProfile.wakeWordPhrase) { mutableStateOf(userProfile.wakeWordPhrase) }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Text("Voice & Wake Phrase", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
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
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Section 1: Wake Phrase & Assistant Identity
            Text(
                "Hands-Free Wake Phrase",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Configure how you activate Yuzin using your voice without pressing any buttons.",
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Service Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wake Word Detection", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (userProfile.wakeWordEnabled) "Background service active" else "Detection paused",
                                color = if (userProfile.wakeWordEnabled) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.wakeWordEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setWakeWordEnabled(enabled)
                                Toast.makeText(context, if (enabled) "Wake phrase listening started" else "Wake phrase stopped", Toast.LENGTH_SHORT).show()
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Assistant Nickname input
                    OutlinedTextField(
                        value = nicknameInput,
                        onValueChange = {
                            nicknameInput = it
                            viewModel.setAiNickname(it)
                        },
                        label = { Text("Assistant Nickname", fontSize = 12.sp) },
                        placeholder = { Text("e.g., Yuzin, Jarvis, Dost") },
                        modifier = Modifier.fillMaxWidth().testTag("nickname_input"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.outline,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // Custom Wake Phrase input
                    OutlinedTextField(
                        value = wakePhraseInput,
                        onValueChange = {
                            wakePhraseInput = it
                            viewModel.setWakeWordPhrase(it)
                        },
                        label = { Text("Trigger Wake Phrase", fontSize = 12.sp) },
                        placeholder = { Text("e.g., Hey Yuzin, Suno Yuzin") },
                        modifier = Modifier.fillMaxWidth().testTag("wake_phrase_input"),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.outline,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Battery Optimization Whitelist Helper
                    OutlinedButton(
                        onClick = {
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                            } catch (_: Exception) {
                                Toast.makeText(context, "Battery optimizations settings opened in system", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = androidx.compose.ui.graphics.SolidColor(colors.primary.copy(alpha = 0.5f))
                        )
                    ) {
                        Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Prevent Android from killing background listening", fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 2: Spoken Audio Response Settings
            Text(
                "Voice Output & Speech Synthesis",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    // Auto-speak toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Speak AI Responses Automatically", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Yuzin reads its response aloud after answering", color = colors.textSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = userProfile.spokenResponseEnabled && userProfile.autoSpeakResponse,
                            onCheckedChange = { enabled ->
                                viewModel.toggleSpokenResponse(enabled)
                                viewModel.toggleAutoSpeakResponse(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Language Preference
                    Text("Primary Language Cadence", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    val languages = listOf("English", "Hindi", "Hinglish")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        languages.forEach { lang ->
                            val isSelected = userProfile.primaryLanguage.equals(lang, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectLanguage(lang) },
                                label = { Text(lang, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Voice Presentation (Gender/Tone)
                    Text("Voice Presentation", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    val genders = listOf("Feminine", "Masculine", "Neutral")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        genders.forEach { g ->
                            val isSelected = userProfile.voiceGender.equals(g, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectVoicePresentation(g) },
                                label = { Text(g, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Test Voice Audition Button
                    Button(
                        onClick = {
                            if (isSpeaking) {
                                viewModel.stopSpeech()
                            } else {
                                val sample = if (userProfile.primaryLanguage.equals("Hindi", true)) {
                                    "नमस्ते, मैं ${userProfile.aiNickname} हूँ। सभी प्रणालियाँ और ध्वनि तरंगें सुचारू रूप से सक्रिय हैं।"
                                } else if (userProfile.primaryLanguage.equals("Hinglish", true)) {
                                    "Hey, main hoon ${userProfile.aiNickname}. Audio channels aur voice telemetry bilkul perfectly active hain."
                                } else {
                                    "Good day. I am ${userProfile.aiNickname}. All systems and audio channels are fully operational."
                                }
                                viewModel.replaySpeech(sample)
                                Toast.makeText(context, "Playing speech output...", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("test_voice_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = if (colors.isDark) Color(0xFF001F29) else Color.White)
                    ) {
                        Icon(if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSpeaking) "Speaking... Tap to Stop" else "Audition / Test Speech Voice", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Android System TTS Settings Helper
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = Intent("com.android.settings.TTS_SETTINGS")
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Could not open TTS settings", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textSecondary),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = androidx.compose.ui.graphics.SolidColor(colors.outline)
                        )
                    ) {
                        Icon(Icons.Default.SettingsVoice, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Android Text-to-Speech Settings", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
