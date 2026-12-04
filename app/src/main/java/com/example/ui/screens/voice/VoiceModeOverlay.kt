package com.example.ui.screens.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.components.YuzinOrb
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

/**
 * Full-screen immersive Voice Mode Overlay built atop Yuzin's existing SpeechRecognitionService,
 * TextToSpeechService, ConversationEngine, and YuzinOrb 2.0.
 */
@Composable
fun VoiceModeOverlay(
    viewModel: YuzinViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val speechState by viewModel.speechState.collectAsStateWithLifecycle()
    val recognizedTranscriptPreview by viewModel.recognizedTranscriptPreview.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val micPermissionDeniedPermanently by viewModel.micPermissionDeniedPermanently.collectAsStateWithLifecycle()
    val audioOutputRoute by viewModel.ttsService.audioOutputRoute.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val semantic = YuzinTheme.colors
    val reducedMotion = YuzinTheme.motion.reducedMotion
    val yuzinName = profile.aiNickname.ifBlank { "Yuzin" }
    val isVoiceOutputEnabled = profile.spokenResponseEnabled && profile.autoSpeakResponse
    val latestUserText = remember(messages) {
        messages.lastOrNull { it.sender == "user" && it.text.isNotBlank() }?.text
    }
    val latestAssistantText = remember(messages) {
        messages.lastOrNull { it.sender == "yuzin" && it.text.isNotBlank() }?.text
    }

    var hasRequestedMicPermission by remember { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: true
        viewModel.onMicrophonePermissionResult(
            granted = isGranted,
            shouldShowRationale = if (hasRequestedMicPermission) showRationale else true
        )
    }

    val startListeningWithPermissionCheck: () -> Unit = {
        val isGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (isGranted) {
            viewModel.clearMicPermissionError()
            viewModel.clearError()
            if (isSpeaking) {
                viewModel.interruptSpeaking()
            }
            viewModel.startVoiceInput()
        } else {
            hasRequestedMicPermission = true
            viewModel.onMicrophonePermissionRequested()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleOrbTap: () -> Unit = {
        when (orbState) {
            OrbState.IDLE, OrbState.CANCELLED -> startListeningWithPermissionCheck()
            OrbState.LISTENING -> viewModel.stopVoiceInput()
            OrbState.SPEAKING -> viewModel.interruptSpeaking()
            OrbState.ERROR -> {
                if (micPermissionDeniedPermanently) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                } else {
                    startListeningWithPermissionCheck()
                }
            }
            OrbState.REQUESTING_PERMISSION,
            OrbState.INITIALIZING,
            OrbState.PROCESSING -> Unit
        }
    }

    val hasError = orbState == OrbState.ERROR ||
        speechState is SpeechRecognitionState.Error ||
        !errorMessage.isNullOrBlank()

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .testTag("voice_mode_overlay")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            VoiceOverlayTopBar(
                yuzinName = yuzinName,
                languageLabel = profile.primaryLanguage.ifBlank { "English" },
                audioOutputRoute = audioOutputRoute,
                onClose = onClose
            )

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val windowSize = resolveYuzinWindowSize(maxWidth)
                val horizontalPadding = YuzinTheme.spacing.screenHorizontalPadding(windowSize)

                if (windowSize == YuzinWindowSize.EXPANDED) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = horizontalPadding, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            YuzinOrb(
                                state = orbState,
                                audioLevelFlow = viewModel.audioLevel,
                                size = 232.dp,
                                onClick = handleOrbTap
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            StateIndicatorBadge(
                                state = orbState,
                                errorMessage = errorMessage,
                                speechState = speechState
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            VoiceOrbHintText(orbState = orbState, isSpeaking = isSpeaking)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = 520.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                        ) {
                            VoiceOverlayErrorCard(
                                visible = hasError,
                                errorMessage = errorMessage ?: (speechState as? SpeechRecognitionState.Error)?.message,
                                micPermissionDeniedPermanently = micPermissionDeniedPermanently,
                                reducedMotion = reducedMotion,
                                onRetry = startListeningWithPermissionCheck,
                                onOpenSettings = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                },
                                onDismiss = { viewModel.clearError() }
                            )
                            VoiceLiveTranscriptCard(
                                orbState = orbState,
                                speechState = speechState,
                                liveTranscriptFlow = viewModel.liveTranscript,
                                recognizedTranscriptPreview = recognizedTranscriptPreview,
                                lastUserMessageText = latestUserText
                            )
                            VoiceAssistantPreviewCard(
                                yuzinName = yuzinName,
                                isThinking = isThinking,
                                isSpeaking = isSpeaking,
                                audioOutputRoute = audioOutputRoute,
                                streamingTextFlow = viewModel.streamingAssistantText,
                                latestAssistantText = latestAssistantText
                            )
                        }
                    }
                } else {
                    val orbSize = if (windowSize == YuzinWindowSize.MEDIUM) 216.dp else 188.dp
                    val maxContentWidth = if (windowSize == YuzinWindowSize.MEDIUM) 640.dp else 560.dp

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = horizontalPadding, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = maxContentWidth)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Spacer(modifier = Modifier.height(8.dp))

                            YuzinOrb(
                                state = orbState,
                                audioLevelFlow = viewModel.audioLevel,
                                size = orbSize,
                                onClick = handleOrbTap
                            )

                            StateIndicatorBadge(
                                state = orbState,
                                errorMessage = errorMessage,
                                speechState = speechState
                            )

                            VoiceOrbHintText(orbState = orbState, isSpeaking = isSpeaking)

                            VoiceOverlayErrorCard(
                                visible = hasError,
                                errorMessage = errorMessage ?: (speechState as? SpeechRecognitionState.Error)?.message,
                                micPermissionDeniedPermanently = micPermissionDeniedPermanently,
                                reducedMotion = reducedMotion,
                                onRetry = startListeningWithPermissionCheck,
                                onOpenSettings = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                },
                                onDismiss = { viewModel.clearError() }
                            )

                            VoiceLiveTranscriptCard(
                                orbState = orbState,
                                speechState = speechState,
                                liveTranscriptFlow = viewModel.liveTranscript,
                                recognizedTranscriptPreview = recognizedTranscriptPreview,
                                lastUserMessageText = latestUserText
                            )

                            VoiceAssistantPreviewCard(
                                yuzinName = yuzinName,
                                isThinking = isThinking,
                                isSpeaking = isSpeaking,
                                audioOutputRoute = audioOutputRoute,
                                streamingTextFlow = viewModel.streamingAssistantText,
                                latestAssistantText = latestAssistantText
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                VoiceOverlayControlsBar(
                    orbState = orbState,
                    speechState = speechState,
                    isSpeaking = isSpeaking,
                    isThinking = isThinking,
                    isVoiceOutputEnabled = isVoiceOutputEnabled,
                    hasRecoverableError = hasError,
                    micPermissionDeniedPermanently = micPermissionDeniedPermanently,
                    onStartListening = startListeningWithPermissionCheck,
                    onStopListening = { viewModel.stopVoiceInput() },
                    onCancelVoiceOperation = {
                        viewModel.cancelVoiceInput()
                        if (isThinking) {
                            viewModel.stopAiGeneration()
                        }
                    },
                    onInterruptSpeaking = { viewModel.interruptSpeaking() },
                    onToggleVoiceOutput = {
                        val next = !isVoiceOutputEnabled
                        viewModel.toggleAutoSpeakResponse(next)
                        Toast.makeText(
                            context,
                            if (next) "Spoken responses ON" else "Voice output muted",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onRetry = startListeningWithPermissionCheck,
                    onReturnToChat = onClose
                )
            }
        }
    }
}

@Composable
private fun VoiceOverlayTopBar(
    yuzinName: String,
    languageLabel: String,
    audioOutputRoute: String,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_overlay_top_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                YuzinBrandLogo(
                    height = 20.dp,
                    contentDescription = "Yuzin logo",
                    modifier = Modifier.testTag("voice_overlay_brand_logo")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$yuzinName Voice",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("voice_overlay_title")
                    )
                    Text(
                        text = "$languageLabel • $audioOutputRoute",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("voice_overlay_route_label")
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = YuzinComponentShapes.Pill,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("voice_overlay_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Return to text chat",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                thickness = 0.5.dp
            )
        }
    }
}

@Composable
private fun VoiceOrbHintText(
    orbState: OrbState,
    isSpeaking: Boolean
) {
    val hint = when {
        orbState == OrbState.REQUESTING_PERMISSION -> "Waiting for microphone permission…"
        orbState == OrbState.INITIALIZING -> "Getting microphone ready…"
        orbState == OrbState.LISTENING -> "Tap the orb or Stop Listening when you finish speaking"
        orbState == OrbState.PROCESSING -> "Working on your request…"
        isSpeaking || orbState == OrbState.SPEAKING -> "Tap the orb or Stop Speech to interrupt"
        orbState == OrbState.ERROR -> "Tap the orb or Retry to try voice input again"
        orbState == OrbState.CANCELLED -> "Voice turn cancelled — tap to start again"
        else -> "Tap the orb anytime to speak"
    }
    Text(
        text = hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("voice_overlay_orb_hint")
    )
}
