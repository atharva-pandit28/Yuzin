package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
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
import com.example.domain.speech.HindiVoiceAvailability
import com.example.domain.speech.NeuralCloudTtsProvider
import com.example.domain.speech.TtsEngineMode
import com.example.domain.speech.TtsInitState
import com.example.ui.theme.*
import com.example.ui.viewmodel.ButtonTestStatus
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceLanguageScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val userProfile by viewModel.userProfile.collectAsState()
    val availableVoices by viewModel.ttsService.availableVoices.collectAsState()
    val hindiStatus by viewModel.ttsService.hindiVoiceStatus.collectAsState()
    val isSpeaking by viewModel.ttsService.isSpeaking.collectAsState()
    val engineMode by viewModel.ttsService.engineMode.collectAsState()
    val statusNotice by viewModel.ttsService.statusNotice.collectAsState()
    val engineInitState by viewModel.ttsService.engineInitState.collectAsState()
    val defaultEngine by viewModel.ttsService.defaultEngine.collectAsState()
    val lastPlaybackStatus by viewModel.ttsService.lastPlaybackStatus.collectAsState()
    val buttonStatuses by viewModel.buttonTestStatuses.collectAsState()
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Text("Voice & Language", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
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
            val isCloudKeyConfigured = viewModel.ttsService.hasNeuralApiKey()

            // Active Engine Status Card
            Surface(
                color = if (isCloudKeyConfigured) YuzinSurfaceElevated else YuzinSurface,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isCloudKeyConfigured) YuzinCyanPrimary.copy(alpha = 0.5f) else YuzinSurfaceBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("active_engine_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isCloudKeyConfigured) Icons.Default.CloudDone else Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = if (isCloudKeyConfigured) YuzinCyanPrimary else YuzinWarning,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isCloudKeyConfigured) "Google Cloud Neural2" else "Android Device TTS",
                                color = YuzinTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (isCloudKeyConfigured) YuzinCyanPrimary.copy(alpha = 0.15f)
                                        else YuzinSuccess.copy(alpha = 0.15f)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (isCloudKeyConfigured) "ACTIVE • CLOUD" else "ACTIVE • FREE & OFFLINE",
                                    color = if (isCloudKeyConfigured) YuzinCyanPrimary else YuzinSuccess,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isCloudKeyConfigured)
                                "Cloud credentials active. High-fidelity Neural2 speech enabled."
                            else
                                "GOOGLE_CLOUD_TTS_API_KEY is not configured. Yuzin is using your device's native speech engine at zero cost.",
                            color = YuzinTextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Engine Selector Card
            SectionTitle("Speech Synthesis Engine")
            Text(
                "Choose between studio-quality Neural2 speech and offline system TTS.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isNeuralSelected = engineMode == TtsEngineMode.NEURAL_CLOUD
                OutlinedButton(
                    onClick = { viewModel.setTtsEngineMode(TtsEngineMode.NEURAL_CLOUD) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("engine_neural_cloud"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isNeuralSelected) YuzinCyanPrimary.copy(alpha = 0.15f) else Color.Transparent
                    ),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (isNeuralSelected) YuzinCyanPrimary else YuzinSurfaceBorder
                        )
                    ),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = if (isNeuralSelected) YuzinCyanPrimary else YuzinTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "Neural Studio",
                                color = if (isNeuralSelected) YuzinCyanPrimary else YuzinTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            if (isCloudKeyConfigured) "Google Neural2" else "Needs Cloud Key",
                            color = YuzinTextMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                val isDeviceSelected = engineMode == TtsEngineMode.DEVICE_SYSTEM
                OutlinedButton(
                    onClick = { viewModel.setTtsEngineMode(TtsEngineMode.DEVICE_SYSTEM) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("engine_device_system"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isDeviceSelected) YuzinCyanPrimary.copy(alpha = 0.15f) else Color.Transparent
                    ),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (isDeviceSelected) YuzinCyanPrimary else YuzinSurfaceBorder
                        )
                    ),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = if (isDeviceSelected) YuzinCyanPrimary else YuzinTextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "Device TTS",
                                color = if (isDeviceSelected) YuzinCyanPrimary else YuzinTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                        }
                        Text("Offline / Local", color = YuzinTextMuted, fontSize = 10.sp)
                    }
                }
            }

            if (statusNotice != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = YuzinSurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinWarning.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = YuzinWarning, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(statusNotice ?: "", color = YuzinTextSecondary, fontSize = 11.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // A/B Voice Audition & Comparison Section
            SectionTitle("Audition & Compare Voices")
            Text(
                "Listen to the difference between Neural2 natural speech and Device TTS in English and Hindi.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )
            if (!isCloudKeyConfigured) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(YuzinSurfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = YuzinWarning,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "Cloud key not configured in Secrets: Neural audition buttons will preview using Device TTS.",
                        color = YuzinTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "English: \"Hey, I'm Yuzin. What's on your mind today?\"",
                        color = YuzinTextSecondary,
                        fontSize = 11.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuditionButton(
                            buttonId = "compare_neural_en",
                            title = "✨ Neural EN",
                            icon = Icons.Default.AutoAwesome,
                            accentColor = YuzinCyanPrimary,
                            containerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            status = buttonStatuses["compare_neural_en"] ?: ButtonTestStatus(),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.testAuditionButton(
                                    buttonId = "compare_neural_en",
                                    text = "Hey, I'm Yuzin. What's on your mind today?",
                                    forceEngineMode = TtsEngineMode.NEURAL_CLOUD
                                )
                            }
                        )

                        AuditionButton(
                            buttonId = "compare_device_en",
                            title = "📱 Device EN",
                            icon = Icons.Default.PhoneAndroid,
                            accentColor = YuzinTextPrimary,
                            containerColor = YuzinSurfaceElevated,
                            status = buttonStatuses["compare_device_en"] ?: ButtonTestStatus(),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.testAuditionButton(
                                    buttonId = "compare_device_en",
                                    text = "Hey, I'm Yuzin. What's on your mind today?",
                                    forceEngineMode = TtsEngineMode.DEVICE_SYSTEM
                                )
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        "Hindi: \"नमस्ते! मैं युज़िन हूँ, तुम्हारा दोस्त। बताओ, आज क्या चल रहा है?\"",
                        color = YuzinTextSecondary,
                        fontSize = 11.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AuditionButton(
                            buttonId = "compare_neural_hi",
                            title = "✨ Neural Hindi",
                            icon = Icons.Default.AutoAwesome,
                            accentColor = YuzinVioletGlow,
                            containerColor = YuzinVioletGlow.copy(alpha = 0.2f),
                            status = buttonStatuses["compare_neural_hi"] ?: ButtonTestStatus(),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val hindiSample = "नमस्ते! मैं युज़िन हूँ, तुम्हारा दोस्त। बताओ, आज क्या नया चल रहा है?"
                                viewModel.testAuditionButton(
                                    buttonId = "compare_neural_hi",
                                    text = hindiSample,
                                    forceEngineMode = TtsEngineMode.NEURAL_CLOUD
                                )
                            }
                        )

                        AuditionButton(
                            buttonId = "compare_device_hi",
                            title = "📱 Device Hindi",
                            icon = Icons.Default.PhoneAndroid,
                            accentColor = YuzinTextPrimary,
                            containerColor = YuzinSurfaceElevated,
                            status = buttonStatuses["compare_device_hi"] ?: ButtonTestStatus(),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val hindiSample = "नमस्ते! मैं युज़िन हूँ, तुम्हारा दोस्त। बताओ, आज क्या नया चल रहा है?"
                                viewModel.testAuditionButton(
                                    buttonId = "compare_device_hi",
                                    text = hindiSample,
                                    forceEngineMode = TtsEngineMode.DEVICE_SYSTEM
                                )
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live Diagnostics and Cloud Preview Audio Notice Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audio_diagnostics_card"),
                colors = CardDefaults.cardColors(containerColor = YuzinSurfaceElevated),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (engineInitState) {
                                TtsInitState.READY -> Icons.Default.CheckCircle
                                TtsInitState.INITIALIZING -> Icons.Default.Refresh
                                TtsInitState.FAILED -> Icons.Default.Warning
                            },
                            contentDescription = null,
                            tint = when (engineInitState) {
                                TtsInitState.READY -> YuzinSuccess
                                TtsInitState.INITIALIZING -> YuzinCyanPrimary
                                TtsInitState.FAILED -> YuzinWarning
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Audio Engine: " + when (engineInitState) {
                                TtsInitState.READY -> "Ready ($defaultEngine)"
                                TtsInitState.INITIALIZING -> "Initializing TTS..."
                                TtsInitState.FAILED -> "Unavailable in Container"
                            },
                            color = YuzinTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Last Event: $lastPlaybackStatus",
                        color = YuzinTextSecondary,
                        fontSize = 11.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = YuzinSurfaceBorder, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = YuzinCyanPrimary,
                            modifier = Modifier.size(15.dp).padding(top = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                "Why Cloud Preview May Be Silent:",
                                color = YuzinCyanPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "Google AI Studio preview streams Android over WebRTC. Cloud containers frequently lack Google Speech Services (TTS data packs) or virtual audio routing to browser tabs. Voice testing is completely independent of microphone permissions. For audible playback, export the APK to a physical Android phone or run via Android Studio emulator.",
                                color = YuzinTextMuted,
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Curated Neural Voices Section
            SectionTitle("Curated Neural Voices")
            Text(
                "Natural neural speech models tailored for Hindi, Indian English, and Hinglish.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            NeuralCloudTtsProvider.CuratedVoices.forEach { voice ->
                val isSelected = userProfile.voiceName == voice.voiceId
                val isHindi = voice.languageCode == "hi-IN"
                val isIndianEnglish = voice.languageCode == "en-IN"

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            viewModel.selectSpecificVoice(voice.voiceId, voice.gender)
                            val testPhrase = if (isHindi) {
                                "नमस्ते, मैं ${voice.displayName.substringBefore(" ")} हूँ।"
                            } else {
                                "Hey, I'm ${voice.displayName.substringBefore(" ")}, your personal AI friend."
                            }
                            viewModel.testVoice(testPhrase)
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) YuzinSurfaceElevated else YuzinSurface
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (isSelected) YuzinCyanPrimary else YuzinSurfaceBorder
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    voice.displayName,
                                    color = if (isSelected) YuzinCyanPrimary else YuzinTextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val tagText = when {
                                    isHindi -> "HINDI"
                                    isIndianEnglish -> "HINGLISH"
                                    else -> "EN"
                                }
                                val tagColor = when {
                                    isHindi -> YuzinVioletGlow
                                    isIndianEnglish -> YuzinCyanPrimary
                                    else -> YuzinTextMuted
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(tagColor.copy(alpha = 0.2f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                ) {
                                    Text(tagText, color = tagColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                voice.description,
                                color = YuzinTextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        if (isSelected) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = YuzinCyanPrimary, modifier = Modifier.size(20.dp))
                        } else {
                            Icon(Icons.Default.PlayCircleOutline, contentDescription = "Preview", tint = YuzinTextMuted, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Voice Presentation
            SectionTitle("Voice Presentation")
            Text(
                "Filter voice profile style and vocal resonance.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Neutral", "Masculine", "Feminine").forEach { gender ->
                    val isSelected = userProfile.voiceGender == gender
                    OutlinedButton(
                        onClick = { viewModel.selectVoicePresentation(gender) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_presentation_$gender"),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSelected) YuzinCyanPrimary.copy(alpha = 0.2f) else Color.Transparent
                        ),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = androidx.compose.ui.graphics.SolidColor(
                                if (isSelected) YuzinCyanPrimary else YuzinSurfaceBorder
                            )
                        )
                    ) {
                        Text(gender, color = if (isSelected) YuzinCyanPrimary else YuzinTextPrimary, fontSize = 13.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Speed & Pitch sliders
            SectionTitle("Speaking Cadence & Pitch")
            SliderWithLabel(
                label = "Speaking Speed (${String.format("%.1fx", userProfile.speakingSpeed)})",
                value = userProfile.speakingSpeed,
                valueRange = 0.8f..1.3f,
                onValueChange = { viewModel.updateProfile(userProfile.copy(speakingSpeed = it)) }
            )

            SliderWithLabel(
                label = "Voice Pitch (${String.format("%.1fx", userProfile.speakingPitch)})",
                value = userProfile.speakingPitch,
                valueRange = 0.85f..1.2f,
                onValueChange = { viewModel.updateProfile(userProfile.copy(speakingPitch = it)) }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Language Settings
            SectionTitle("Language & Code-Switching")
            Text(
                "Primary conversation language. Yuzin automatically adapts speech recognition and synthesis.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            val languages = listOf("English", "Hindi", "Hinglish", "Spanish", "French", "German", "Japanese")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { lang ->
                    FilterChip(
                        selected = userProfile.primaryLanguage == lang,
                        onClick = { viewModel.selectLanguage(lang) },
                        label = { Text(lang) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                            selectedLabelColor = YuzinCyanPrimary
                        ),
                        modifier = Modifier.testTag("lang_chip_$lang")
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Hindi Voice Diagnostic Status Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    when (hindiStatus) {
                        HindiVoiceAvailability.AVAILABLE -> YuzinCyanPrimary.copy(alpha = 0.5f)
                        HindiVoiceAvailability.MISSING_DATA -> YuzinWarning.copy(alpha = 0.5f)
                        else -> YuzinSurfaceBorder
                    }
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (hindiStatus) {
                                HindiVoiceAvailability.AVAILABLE -> Icons.Default.CheckCircle
                                HindiVoiceAvailability.MISSING_DATA -> Icons.Default.Info
                                else -> Icons.AutoMirrored.Filled.HelpOutline
                            },
                            contentDescription = null,
                            tint = when (hindiStatus) {
                                HindiVoiceAvailability.AVAILABLE -> YuzinCyanPrimary
                                HindiVoiceAvailability.MISSING_DATA -> YuzinWarning
                                else -> YuzinTextMuted
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (hindiStatus) {
                                HindiVoiceAvailability.AVAILABLE -> "Device Hindi Speech (hi-IN) Ready"
                                HindiVoiceAvailability.MISSING_DATA -> "Device Hindi Voice Data Notice"
                                else -> "Device Hindi Voice Engine Status"
                            },
                            color = YuzinTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = when (hindiStatus) {
                            HindiVoiceAvailability.AVAILABLE ->
                                "Local Android TTS engine has Hindi (hi-IN) data installed. When offline, fallback speech will use on-device Indian vocal models."
                            HindiVoiceAvailability.MISSING_DATA ->
                                "Device offline Hindi voice pack is not installed yet. When using Neural Studio mode, Google Cloud Neural2 handles Hindi online without needing device packs."
                            else ->
                                "Device engine supports dynamic Devanagari routing. Neural Studio mode provides high-definition audio."
                        },
                        color = YuzinTextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Audio Playback Controls
            SectionTitle("Audio Playback Controls")
            SwitchRow(
                title = "Spoken Responses",
                subtitle = "Yuzin speaks responses out loud",
                checked = userProfile.spokenResponseEnabled,
                onCheckedChange = { viewModel.updateProfile(userProfile.copy(spokenResponseEnabled = it)) }
            )

            SwitchRow(
                title = "Auto-play Speech",
                subtitle = "Automatically read incoming replies",
                checked = userProfile.autoSpeakResponse,
                onCheckedChange = { viewModel.updateProfile(userProfile.copy(autoSpeakResponse = it)) }
            )

            SwitchRow(
                title = "Graceful Interruption",
                subtitle = "Instantly stop speaking when you tap mic or speak",
                checked = userProfile.interruptWhileSpeaking,
                onCheckedChange = { viewModel.updateProfile(userProfile.copy(interruptWhileSpeaking = it)) }
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = YuzinCyanPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun SliderWithLabel(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, color = YuzinTextPrimary, fontSize = 13.sp)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = YuzinCyanPrimary,
                activeTrackColor = YuzinCyanPrimary,
                inactiveTrackColor = YuzinSurfaceBorder
            )
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = YuzinTextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = YuzinTextSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = YuzinCyanPrimary,
                checkedTrackColor = YuzinCyanPrimary.copy(alpha = 0.3f)
            )
        )
    }
}

@Composable
private fun AuditionButton(
    buttonId: String,
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    containerColor: Color,
    status: ButtonTestStatus,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(modifier = modifier) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = containerColor),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(buttonId)
        ) {
            Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(title, color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            when (status.phase) {
                TestButtonPhase.IDLE -> {
                    Text(
                        "• Ready to test",
                        color = YuzinTextMuted,
                        fontSize = 10.sp
                    )
                }
                TestButtonPhase.REQUESTING -> {
                    Text(
                        "⏳ ${status.message}",
                        color = YuzinCyanPrimary,
                        fontSize = 10.sp
                    )
                }
                TestButtonPhase.STARTED -> {
                    Text(
                        "🔊 ${status.message}",
                        color = YuzinSuccess,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                TestButtonPhase.DONE -> {
                    Text(
                        "✓ ${status.message}",
                        color = YuzinSuccess,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TestButtonPhase.ERROR -> {
                    Text(
                        "⚠️ ${status.message}",
                        color = YuzinWarning,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 2
                    )
                }
            }
        }
    }
}
