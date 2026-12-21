package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SettingsVoice
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.proactive.ProactiveManager
import com.example.domain.speech.HindiVoiceAvailability
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.TtsInitState
import com.example.domain.wake.QuickActivationHelper
import com.example.domain.wake.WakePhraseDetector
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import java.util.Locale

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
    val scheme = MaterialTheme.colorScheme
    val semantic = YuzinTheme.colors

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val hindiStatus by viewModel.ttsService.hindiVoiceStatus.collectAsStateWithLifecycle()
    val ttsInitState by viewModel.ttsService.engineInitState.collectAsStateWithLifecycle()
    val audioOutputRoute by viewModel.ttsService.audioOutputRoute.collectAsStateWithLifecycle()
    val activeVoiceQualityLabel by viewModel.ttsService.activeVoiceQualityLabel.collectAsStateWithLifecycle()
    val availableVoices by viewModel.ttsService.availableVoices.collectAsStateWithLifecycle()
    val speechState by viewModel.speechState.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val spokenBehavior by viewModel.spokenResponseBehavior.collectAsStateWithLifecycle()
    val inspectBeforeSend by viewModel.inspectTranscriptBeforeSend.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val wakeStatus by WakePhraseManager.status.collectAsStateWithLifecycle()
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
            Toast.makeText(
                context,
                "Notification permission is required for persistent notification shortcuts",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val isVoiceCapturing = speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.Listening ||
        speechState is SpeechRecognitionState.Processing
    val hasAssistantMessages = remember(messages) {
        messages.any { it.sender == "yuzin" && it.text.isNotBlank() }
    }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = scheme.primaryContainer,
        selectedLabelColor = scheme.onPrimaryContainer
    )

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.surface),
                title = {
                    Text(
                        text = "Voice & Language",
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("voice_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("voice_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onSurface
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
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md)
            ) {
                // Section 0: Voice Conversation Mode & Quick Controls
                Text(
                    text = "Voice Conversation Mode",
                    color = scheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Speak naturally with automatic spoken responses, or keep Voice Mode OFF for silent text chat.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = YuzinComponentShapes.Card,
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Voice Conversation Mode",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (userProfile.voiceConversationEnabled) {
                                        "ON — Voice input auto-sends and replies speak aloud"
                                    } else {
                                        "OFF — Silent text chat unless Replay is tapped"
                                    },
                                    color = if (userProfile.voiceConversationEnabled) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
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
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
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
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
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
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_screen_mic_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(
                                    imageVector = if (isVoiceCapturing) Icons.Default.MicOff else Icons.Default.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isVoiceCapturing) "Cancel Mic" else "Speak Now",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { viewModel.replayLastResponse() },
                                enabled = hasAssistantMessages && !isSpeaking,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_screen_replay_last_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Replay Last",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { viewModel.stopSpeech() },
                                enabled = isSpeaking,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .testTag("voice_screen_stop_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop Speaking", modifier = Modifier.size(16.dp))
                            }
                        }

                        HorizontalDivider(
                            color = scheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Inspect transcript before sending",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (inspectBeforeSend) {
                                        "ON — Places recognized speech in the composer to review or edit"
                                    } else {
                                        "OFF — Tap-to-talk sends recognized speech automatically"
                                    },
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Switch(
                                checked = inspectBeforeSend,
                                onCheckedChange = { viewModel.setInspectTranscriptBeforeSend(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
                                modifier = Modifier.testTag("review_voice_transcript_switch")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.lg))

                // Section 1: Quick Activation, Shortcuts & Notification Controls
                Text(
                    text = "Quick Activation & Privacy Controls",
                    color = scheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose how you quickly launch Talk to Yuzin. All automatic microphone features default to OFF.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = YuzinComponentShapes.Card,
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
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
                                Text(
                                    text = "Start listening automatically when Yuzin opens",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (userProfile.autoListenOnOpen) {
                                        "ON — Starts mic once when app enters foreground"
                                    } else {
                                        "OFF — Only listens when you tap Mic or Talk to Yuzin"
                                    },
                                    color = if (userProfile.autoListenOnOpen) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = userProfile.autoListenOnOpen,
                                onCheckedChange = { enabled ->
                                    viewModel.setAutoListenOnOpen(enabled)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
                                modifier = Modifier.testTag("auto_listen_switch")
                            )
                        }

                        HorizontalDivider(
                            color = scheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )

                        // Notification shortcut
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Persistent Notification Shortcut",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (userProfile.notificationShortcutEnabled) {
                                        "ON — Shows Talk to Yuzin, Open Chat & Stop actions"
                                    } else {
                                        "OFF — No persistent quick-access notification"
                                    },
                                    color = if (userProfile.notificationShortcutEnabled) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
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
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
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
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("pin_shortcut_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Home Shortcut",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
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
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("add_qs_tile_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Quick Tile",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Stop Listening Immediately control
                        Button(
                            onClick = {
                                viewModel.stopAllListeningImmediately()
                                Toast.makeText(context, "All listening stopped & background mic disabled", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("stop_listening_now_btn"),
                            shape = YuzinComponentShapes.Chip,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semantic.error,
                                contentColor = scheme.onError
                            )
                        ) {
                            Icon(Icons.Default.MicOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Stop Listening Immediately",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.lg))

                // Section 2: Wake Phrase & Background Listening
                Text(
                    text = "Custom Wake Phrase & Background Listening",
                    color = scheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Customize your personal activation phrase and nickname while keeping Yuzin as the product identity.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = YuzinComponentShapes.Card,
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        // Honest architecture disclosure
                        Surface(
                            shape = YuzinComponentShapes.Chip,
                            color = scheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Uses Android SpeechRecognizer while background listening is enabled (not a dedicated low-power offline DSP wake engine). Expect higher battery use and an ongoing microphone notification; no ambient audio is uploaded to Gemini.",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall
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
                                Text(
                                    text = "Wake Phrase Matching",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (userProfile.wakeWordEnabled) "Enabled for configured phrases" else "Disabled",
                                    color = if (userProfile.wakeWordEnabled) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = userProfile.wakeWordEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.setWakeWordEnabled(enabled)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
                                modifier = Modifier.testTag("wake_word_switch")
                            )
                        }

                        HorizontalDivider(
                            color = scheme.outlineVariant,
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
                                Text(
                                    text = "Background Listening Service",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = statusSummary,
                                    color = if (userProfile.backgroundListeningEnabled) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = userProfile.backgroundListeningEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.setBackgroundListeningEnabled(enabled)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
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
                            label = { Text("Assistant Nickname (Preference)") },
                            supportingText = {
                                Text("Optional personal nickname (does not change product name Yuzin)")
                            },
                            placeholder = { Text("e.g., Yuzin, Buddy, Dost") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("nickname_input"),
                            shape = YuzinComponentShapes.Chip,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = scheme.primary,
                                unfocusedBorderColor = scheme.outlineVariant,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface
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
                            label = { Text("Custom Wake Phrase") },
                            placeholder = { Text("e.g., Hey Yuzin, Hey Buddy, Suno Dost") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wake_phrase_input"),
                            shape = YuzinComponentShapes.Chip,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = scheme.primary,
                                unfocusedBorderColor = scheme.outlineVariant,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface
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
                                    label = { Text(preset, style = MaterialTheme.typography.labelMedium) },
                                    colors = chipColors,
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = YuzinComponentShapes.Chip,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.primary),
                            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Battery Optimization Settings",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.lg))

                // Section 3: Spoken Audio Response Settings
                Text(
                    text = "Voice Output & Speech Synthesis",
                    color = scheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = YuzinComponentShapes.Card,
                    color = scheme.surface,
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Speak AI Responses Automatically",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Yuzin reads its response aloud after answering",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = userProfile.spokenResponseEnabled &&
                                    (userProfile.autoSpeakResponse || userProfile.voiceConversationEnabled),
                                onCheckedChange = { enabled ->
                                    viewModel.toggleAutoSpeakResponse(enabled)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
                                modifier = Modifier.testTag("auto_speak_switch")
                            )
                        }

                        HorizontalDivider(
                            color = scheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Spoken Reminder Announcements",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Warmly announce due reminders aloud (respects Quiet Hours & DND)",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(
                                checked = userProfile.spokenRemindersEnabled,
                                onCheckedChange = { enabled ->
                                    viewModel.setSpokenRemindersEnabled(enabled)
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = scheme.primary),
                                modifier = Modifier.testTag("toggle_spoken_reminders")
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Primary Language Cadence",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Full support for English, Hindi & Hinglish; best-effort responses in additional languages based on device voice packs.",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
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
                                    label = { Text(lang, style = MaterialTheme.typography.labelMedium) },
                                    colors = chipColors,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("lang_chip_${lang.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Voice Presentation",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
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
                                    label = { Text(g, style = MaterialTheme.typography.labelMedium) },
                                    colors = chipColors,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Natural Voice Selection",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Active: $activeVoiceQualityLabel",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = userProfile.voiceName.isBlank(),
                                onClick = { viewModel.clearSpecificVoice() },
                                label = { Text("Auto (Best Natural)", style = MaterialTheme.typography.labelSmall) },
                                colors = chipColors,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("voice_picker_auto")
                            )
                            availableVoices.take(8).forEach { voice ->
                                val isSelected = userProfile.voiceName == voice.id
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.selectSpecificVoice(voice.id, voice.presentation) },
                                    label = {
                                        Text(
                                            text = "${voice.presentation} • ${voice.quality}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = chipColors,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("voice_picker_${voice.id}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = "Spoken Response Behavior",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = spokenBehavior.description,
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            com.example.domain.speech.SpokenResponseBehavior.entries.forEach { option ->
                                FilterChip(
                                    selected = spokenBehavior == option,
                                    onClick = { viewModel.setSpokenResponseBehavior(option) },
                                    label = { Text(option.displayLabel, style = MaterialTheme.typography.labelMedium) },
                                    colors = chipColors,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("spoken_behavior_${option.name.lowercase()}")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Speaking Speed",
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = String.format(Locale.US, "%.2fx", userProfile.speakingSpeed),
                                color = scheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = userProfile.speakingSpeed.coerceIn(0.7f, 1.5f),
                            onValueChange = { viewModel.setSpeakingSpeed(it) },
                            valueRange = 0.7f..1.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = scheme.primary,
                                activeTrackColor = scheme.primary,
                                inactiveTrackColor = scheme.outlineVariant
                            ),
                            modifier = Modifier.testTag("speaking_speed_slider")
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = "Speech Synthesis Engine",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Cloud Neural uses GOOGLE_CLOUD_TTS_API_KEY when configured and falls back cleanly to Device System speech.",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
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
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    colors = chipColors,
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("test_voice_btn"),
                            shape = YuzinComponentShapes.Chip,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary
                            )
                        ) {
                            Icon(if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isSpeaking) "Speaking... Tap to Stop" else "Audition / Test Speech Voice",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = YuzinComponentShapes.Chip,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSurfaceVariant),
                            border = BorderStroke(1.dp, scheme.outlineVariant)
                        ) {
                            Icon(Icons.Default.SettingsVoice, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Open Android Text-to-Speech Settings",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
