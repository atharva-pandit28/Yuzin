package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.HindiVoiceAvailability
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.TtsInitState
import com.example.domain.wake.QuickActivationHelper
import com.example.domain.wake.WakePhraseDetector
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceLanguageScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }
    val userProfile by viewModel.userProfile.collectAsState()
    val colors = LocalYuzinColors.current
    val hindiStatus by viewModel.ttsService.hindiVoiceStatus.collectAsState()
    val ttsInitState by viewModel.ttsService.engineInitState.collectAsState()
    val audioOutputRoute by viewModel.ttsService.audioOutputRoute.collectAsState()
    val activeVoiceQualityLabel by viewModel.ttsService.activeVoiceQualityLabel.collectAsState()
    val availableVoices by viewModel.ttsService.availableVoices.collectAsState()
    val speechState by viewModel.speechState.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val inspectBeforeSend by viewModel.inspectTranscriptBeforeSend.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val wakeStatus by WakePhraseManager.status.collectAsState()
    val scrollState = rememberScrollState()

    var nicknameInput by remember(userProfile.aiNickname) { mutableStateOf(userProfile.aiNickname) }
    var wakePhraseInput by remember(userProfile.wakeWordPhrase) { mutableStateOf(userProfile.wakeWordPhrase) }
    var hasRequestedMic by rememberSaveable { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: true
        viewModel.onMicrophonePermissionResult(
            granted = granted,
            shouldShowRationale = if (hasRequestedMic) showRationale else true
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setNotificationShortcutEnabled(true)
            Toast.makeText(context, "Persistent notification shortcut enabled", Toast.LENGTH_SHORT).show()
        } else {
            viewModel.setNotificationShortcutEnabled(false)
            Toast.makeText(context, "Notification permission is required for persistent notification shortcuts", Toast.LENGTH_LONG).show()
        }
    }

    val isVoiceCapturing = speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.Listening ||
        speechState is SpeechRecognitionState.Processing
    val hasAssistantMessages = remember(messages) {
        messages.any { it.sender == "yuzin" && it.text.isNotBlank() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                title = {
                    Text(
                        text = "Voice & Language",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("voice_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("voice_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.sm)
        ) {
            // Section 0: Voice Conversation Mode & Quick Controls
            Text(
                "Voice Conversation Mode",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Speak naturally with automatic spoken responses, or keep Voice Mode OFF for silent text chat.",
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Voice Conversation Mode", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (userProfile.voiceConversationEnabled) "ON — Voice input auto-sends and replies speak aloud"
                                else "OFF — Silent text chat unless Replay is tapped",
                                color = if (userProfile.voiceConversationEnabled) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.voiceConversationEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setVoiceConversationEnabled(enabled)
                                Toast.makeText(
                                    context,
                                    if (enabled) "Voice Conversation ON" else "Voice Conversation OFF",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("voice_conversation_mode_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val ttsStatusLabel = when (ttsInitState) {
                        TtsInitState.READY -> "Speech Engine: Ready"
                        TtsInitState.INITIALIZING -> "Speech Engine: Initializing…"
                        TtsInitState.FAILED -> "Speech Engine: Unavailable (tap Test or Android TTS Settings)"
                    }
                    val hindiLabel = when (hindiStatus) {
                        HindiVoiceAvailability.AVAILABLE -> "Hindi Voice: Available"
                        HindiVoiceAvailability.MISSING_DATA -> "Hindi Voice: Data Missing"
                        HindiVoiceAvailability.NOT_SUPPORTED -> "Hindi Voice: English Fallback"
                        HindiVoiceAvailability.CHECKING -> "Hindi Voice: Checking…"
                    }
                    Text(
                        text = "$ttsStatusLabel • Voice: $activeVoiceQualityLabel • Route: $audioOutputRoute • $hindiLabel",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    viewModel.toggleVoiceInput()
                                } else {
                                    hasRequestedMic = true
                                    viewModel.onMicrophonePermissionRequested()
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_screen_mic_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isVoiceCapturing) Icons.Default.MicOff else Icons.Default.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isVoiceCapturing) "Cancel Mic" else "Speak Now", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = { viewModel.replayLastResponse() },
                            enabled = hasAssistantMessages && !isSpeaking,
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("voice_screen_replay_last_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Replay Last", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = { viewModel.stopSpeech() },
                            enabled = isSpeaking,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_screen_stop_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop Speaking", modifier = Modifier.size(16.dp))
                        }
                    }

                    HorizontalDivider(
                        color = colors.outline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Inspect transcript before sending", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(
                                if (inspectBeforeSend) "ON — Places recognized speech in the composer to review or edit"
                                else "OFF — Tap-to-talk sends recognized speech automatically",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = inspectBeforeSend,
                            onCheckedChange = { viewModel.setInspectTranscriptBeforeSend(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("review_voice_transcript_switch")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 1: Quick Activation, Shortcuts & Notification Controls
            Text(
                "Quick Activation & Privacy Controls",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Choose how you quickly launch Talk to Yuzin. All automatic microphone features default to OFF.",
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
                    // Auto-listen on app open
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Start listening automatically when Yuzin opens", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (userProfile.autoListenOnOpen) "ON — Starts mic once when app enters foreground"
                                else "OFF — Only listens when you tap Mic or Talk to Yuzin",
                                color = if (userProfile.autoListenOnOpen) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.autoListenOnOpen,
                            onCheckedChange = { enabled ->
                                viewModel.setAutoListenOnOpen(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("auto_listen_switch")
                        )
                    }

                    HorizontalDivider(
                        color = colors.outline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )

                    // Notification shortcut
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Persistent Notification Shortcut", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (userProfile.notificationShortcutEnabled) "ON — Shows Talk to Yuzin, Open Chat & Stop actions"
                                else "OFF — No persistent quick-access notification",
                                color = if (userProfile.notificationShortcutEnabled) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.notificationShortcutEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !ProactiveManager.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.setNotificationShortcutEnabled(enabled)
                                }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("notification_shortcut_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Home Shortcut + Quick Settings Tile helpers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pinned = QuickActivationHelper.requestPinTalkShortcut(context)
                                Toast.makeText(
                                    context,
                                    if (pinned) "Confirm pinning 'Talk to Yuzin' in your launcher"
                                    else "Long-press Yuzin's launcher icon to drag 'Talk to Yuzin' to Home",
                                    Toast.LENGTH_LONG
                                ).show()
                            },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("pin_shortcut_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Home Shortcut", fontSize = 12.sp)
                        }

                        OutlinedButton(
                            onClick = {
                                val requested = QuickActivationHelper.requestAddQuickSettingsTile(context)
                                if (!requested) {
                                    Toast.makeText(
                                        context,
                                        "Swipe down Quick Settings, tap Edit, and drag 'Talk to Yuzin' tile into active tiles.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("add_qs_tile_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Quick Tile", fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Stop Listening Immediately control
                    Button(
                        onClick = {
                            viewModel.stopAllListeningImmediately()
                            Toast.makeText(context, "All listening stopped & background mic disabled", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("stop_listening_now_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YuzinTheme.colors.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Icon(Icons.Default.MicOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop Listening Immediately", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 2: Wake Phrase & Background Listening
            Text(
                "Custom Wake Phrase & Background Listening",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Customize your personal activation phrase and nickname while keeping Yuzin as the product identity.",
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
                    // Honest architecture disclosure
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Uses Android SpeechRecognizer while background listening is enabled (not a dedicated low-power offline DSP wake engine). Expect higher battery use and an ongoing microphone notification; no ambient audio is uploaded to Gemini.",
                                color = colors.textSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Wake phrase toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wake Phrase Matching", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                if (userProfile.wakeWordEnabled) "Enabled for configured phrases"
                                else "Disabled",
                                color = if (userProfile.wakeWordEnabled) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.wakeWordEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setWakeWordEnabled(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("wake_word_switch")
                        )
                    }

                    HorizontalDivider(
                        color = colors.outline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )

                    // Background Listening toggle (Default OFF)
                    val statusSummary = when (wakeStatus) {
                        WakeServiceStatus.LISTENING,
                        WakeServiceStatus.STARTING,
                        WakeServiceStatus.ACTIVATED -> "Active (Foreground microphone service running)"
                        WakeServiceStatus.PERMISSION_MISSING -> "Microphone permission required"
                        WakeServiceStatus.REQUIRES_FOREGROUND_RESUME -> "Paused after reboot — tap Talk to Yuzin to resume"
                        WakeServiceStatus.BATTERY_OPTIMIZATION_RESTRICTED -> "Restricted by battery optimization"
                        WakeServiceStatus.ERROR -> "Speech recognizer unavailable"
                        WakeServiceStatus.DISABLED -> "OFF (Recommended for battery)"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Background Listening Service", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(
                                statusSummary,
                                color = if (userProfile.backgroundListeningEnabled) colors.primary else colors.textMuted,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = userProfile.backgroundListeningEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setBackgroundListeningEnabled(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("background_listening_switch")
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
                        label = { Text("Assistant Nickname (Preference)", fontSize = 12.sp) },
                        supportingText = {
                            Text("Optional personal nickname (does not change product name Yuzin)", fontSize = 11.sp)
                        },
                        placeholder = { Text("e.g., Yuzin, Buddy, Dost") },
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
                        label = { Text("Custom Wake Phrase", fontSize = 12.sp) },
                        placeholder = { Text("e.g., Hey Yuzin, Hey Buddy, Suno Dost") },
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

                    Spacer(modifier = Modifier.height(8.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WakePhraseDetector.presetWakePhrases().forEach { preset ->
                            val selected = wakePhraseInput.trim().equals(preset, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    wakePhraseInput = preset
                                    viewModel.setWakeWordPhrase(preset)
                                },
                                label = { Text(preset, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Battery Optimization Settings Helper (Play-policy compliant settings screen)
                    OutlinedButton(
                        onClick = {
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    context.startActivity(intent)
                                }
                            } catch (_: Exception) {
                                Toast.makeText(context, "Battery optimization settings unavailable", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = androidx.compose.ui.graphics.SolidColor(colors.primary.copy(alpha = 0.5f))
                        )
                    ) {
                        Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Battery Optimization Settings", fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 3: Spoken Audio Response Settings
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
                            checked = userProfile.spokenResponseEnabled &&
                                (userProfile.autoSpeakResponse || userProfile.voiceConversationEnabled),
                            onCheckedChange = { enabled ->
                                viewModel.toggleAutoSpeakResponse(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("auto_speak_switch")
                        )
                    }

                    HorizontalDivider(
                        color = colors.outline.copy(alpha = 0.4f),
                        modifier = Modifier.padding(vertical = 10.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Spoken Reminder Announcements", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Warmly announce due reminders aloud (respects Quiet Hours & DND)", color = colors.textSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = userProfile.spokenRemindersEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setSpokenRemindersEnabled(enabled)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.primary),
                            modifier = Modifier.testTag("toggle_spoken_reminders")
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Primary Language Cadence", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Full support for English, Hindi & Hinglish; best-effort responses in additional languages based on device voice packs.",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val languages = listOf("English", "Hindi", "Hinglish", "Spanish", "French", "Japanese", "German")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        languages.forEach { lang ->
                            val isSelected = userProfile.primaryLanguage.equals(lang, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectLanguage(lang) },
                                label = { Text(lang, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lang_chip_${lang.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Voice Presentation", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    val genders = listOf("Feminine", "Masculine", "Neutral")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        genders.forEach { g ->
                            val isSelected = userProfile.voiceGender.equals(g, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectVoicePresentation(g) },
                                label = { Text(g, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                ),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Natural Voice Selection", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Active: $activeVoiceQualityLabel",
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = userProfile.voiceName.isBlank(),
                            onClick = { viewModel.clearSpecificVoice() },
                            label = { Text("Auto (Best Natural)", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                selectedLabelColor = colors.primary
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("voice_picker_auto")
                        )
                        availableVoices.take(8).forEach { voice ->
                            val isSelected = userProfile.voiceName == voice.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectSpecificVoice(voice.id, voice.presentation) },
                                label = { Text("${voice.presentation} • ${voice.quality}", fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_picker_${voice.id}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Speaking Speed", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            String.format(java.util.Locale.US, "%.2fx", userProfile.speakingSpeed),
                            color = colors.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Slider(
                        value = userProfile.speakingSpeed.coerceIn(0.7f, 1.5f),
                        onValueChange = { viewModel.setSpeakingSpeed(it) },
                        valueRange = 0.7f..1.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.primary,
                            activeTrackColor = colors.primary,
                            inactiveTrackColor = colors.outline
                        ),
                        modifier = Modifier.testTag("speaking_speed_slider")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("Speech Synthesis Engine", color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        "Cloud Neural uses GOOGLE_CLOUD_TTS_API_KEY when configured and falls back cleanly to Device System speech.",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            TtsEngineMode.DEVICE_SYSTEM to "Device System",
                            TtsEngineMode.NEURAL_CLOUD to "Cloud Neural"
                        ).forEach { (mode, label) ->
                            val isSelected = userProfile.ttsEngineMode.equals(mode.name, ignoreCase = true)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setTtsEngineMode(mode) },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = colors.primary
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tts_engine_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            if (isSpeaking) {
                                viewModel.stopSpeech()
                            } else {
                                val sample = if (userProfile.primaryLanguage.equals("Hindi", true)) {
                                    "नमस्ते, मैं ${userProfile.aiNickname} हूँ। मेरी आवाज़ अब बिल्कुल साफ़ और सहज है, बताइए मैं आपकी क्या मदद करूँ?"
                                } else if (userProfile.primaryLanguage.equals("Hinglish", true)) {
                                    "Hey, main ${userProfile.aiNickname} hoon! Voice bilkul clear aur natural lag rahi hai na? Batao kya help karun."
                                } else {
                                    "Hi! I'm ${userProfile.aiNickname}. Everything sounds clear and natural, and I'm ready whenever you are."
                                }
                                viewModel.replaySpeech(sample)
                                Toast.makeText(context, "Playing speech output...", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("test_voice_btn"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSpeaking) "Speaking... Tap to Stop" else "Audition / Test Speech Voice", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = Intent("com.android.settings.TTS_SETTINGS")
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Could not open TTS settings", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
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
}
