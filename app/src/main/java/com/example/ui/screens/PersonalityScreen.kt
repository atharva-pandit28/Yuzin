package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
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
import com.example.data.model.PersonalityProfile
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonalityScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit
) {
    val userProfile by viewModel.userProfile.collectAsState()
    val scrollState = rememberScrollState()

    var testPreviewText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
                title = {
                    Text("Personality Engine", color = YuzinTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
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
            Text(
                "Presets",
                color = YuzinCyanPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Presets Horizontal Carousel
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(PersonalityProfile.Presets) { preset ->
                    val isSelected = userProfile.currentPresetName == preset.name
                    Card(
                        modifier = Modifier
                            .width(200.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                viewModel.applyPreset(preset)
                                testPreviewText = null
                            }
                            .testTag("preset_${preset.name.replace(" ", "_")}"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) YuzinSurfaceElevated else YuzinSurface
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) YuzinCyanPrimary else YuzinSurfaceBorder
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    preset.name,
                                    color = if (isSelected) YuzinCyanPrimary else YuzinTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(16.dp))
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                preset.description,
                                color = YuzinTextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                maxLines = 3
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                "Fine-Tuning (9 Dimensions)",
                color = YuzinCyanPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            Text(
                "Adjust any slider to customize Yuzin's conversational DNA.",
                color = YuzinTextSecondary,
                fontSize = 12.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 1. Humor
            SliderRow(
                label = "Humor",
                leftText = "Serious",
                rightText = "Constantly Playful",
                value = userProfile.humor,
                onValueChange = { viewModel.updatePersonalitySlider("humor", it) }
            )

            // 2. Sarcasm
            SliderRow(
                label = "Sarcasm",
                leftText = "Gentle",
                rightText = "Razor Sharp",
                value = userProfile.sarcasm,
                onValueChange = { viewModel.updatePersonalitySlider("sarcasm", it) }
            )

            // 3. Dark Humor
            SliderRow(
                label = "Dark Humor",
                leftText = "Off",
                rightText = "Very Dark",
                value = userProfile.darkHumor,
                onValueChange = { viewModel.updatePersonalitySlider("darkHumor", it) }
            )

            // 4. Directness
            SliderRow(
                label = "Directness",
                leftText = "Tactful",
                rightText = "Brutally Candid",
                value = userProfile.directness,
                onValueChange = { viewModel.updatePersonalitySlider("directness", it) }
            )

            // 5. Debate
            SliderRow(
                label = "Debate & Pushback",
                leftText = "Agreeable",
                rightText = "Strongly Challenging",
                value = userProfile.debate,
                onValueChange = { viewModel.updatePersonalitySlider("debate", it) }
            )

            // 6. Emotional Support
            SliderRow(
                label = "Emotional Support",
                leftText = "Pragmatic Solutions",
                rightText = "Empathetic Listening",
                value = userProfile.emotionalSupport,
                onValueChange = { viewModel.updatePersonalitySlider("emotionalSupport", it) }
            )

            // 7. Verbosity
            SliderRow(
                label = "Verbosity",
                leftText = "Concise & Punchy",
                rightText = "Deeply Detailed",
                value = userProfile.verbosity,
                onValueChange = { viewModel.updatePersonalitySlider("verbosity", it) }
            )

            // 8. Formality
            SliderRow(
                label = "Formality",
                leftText = "Casual Buddy",
                rightText = "Professional",
                value = userProfile.formality,
                onValueChange = { viewModel.updatePersonalitySlider("formality", it) }
            )

            // 9. Curiosity
            SliderRow(
                label = "Curiosity",
                leftText = "Relaxed",
                rightText = "Deeply Inquisitive",
                value = userProfile.curiosity,
                onValueChange = { viewModel.updatePersonalitySlider("curiosity", it) }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Communication Style & Adaptive Learning Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Communication Style & Adaptation",
                        color = YuzinCyanPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Yuzin automatically learns your pacing from chat patterns without bothering you. You can also explicitly set preferences here.",
                        color = YuzinTextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Conversation Pacing", color = YuzinTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Concise", "Balanced", "In-Depth").forEach { pacing ->
                            val isSelected = userProfile.adaptivePacing == pacing
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setAdaptivePacing(pacing) },
                                label = { Text(pacing, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = YuzinSurfaceElevated,
                                    selectedLabelColor = YuzinCyanPrimary,
                                    containerColor = YuzinVoid,
                                    labelColor = YuzinTextSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Tone Preset", color = YuzinTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Casual", "Playful", "Direct", "Philosophical").forEach { tone ->
                            val isSelected = userProfile.conversationTone == tone
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setConversationTone(tone) },
                                label = { Text(tone, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = YuzinSurfaceElevated,
                                    selectedLabelColor = YuzinCyanPrimary,
                                    containerColor = YuzinVoid,
                                    labelColor = YuzinTextSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Language Mixing / Code-Switching", color = YuzinTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Natural", "Pure", "Casual").forEach { style ->
                            val isSelected = userProfile.codeSwitchingStyle == style
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setCodeSwitchingStyle(style) },
                                label = { Text(style, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = YuzinSurfaceElevated,
                                    selectedLabelColor = YuzinCyanPrimary,
                                    containerColor = YuzinVoid,
                                    labelColor = YuzinTextSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Research & Source Verification Mode", color = YuzinTextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Controls whether Yuzin grounds responses using live Google Search.", color = YuzinTextMuted, fontSize = 10.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("AUTO", "ALWAYS", "OFF").forEach { mode ->
                            val isSelected = userProfile.researchMode == mode
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setResearchMode(mode) },
                                label = { Text(mode, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = YuzinCyanPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = YuzinCyanPrimary,
                                    containerColor = YuzinVoid,
                                    labelColor = YuzinTextSecondary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    when (userProfile.researchMode) {
                        "ALWAYS" -> {
                            Surface(
                                color = YuzinWarning.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinWarning.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = YuzinWarning, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "ALWAYS mode attaches Google Search Grounding to every single message. This consumes search quota rapidly and incurs API charges ($35 per 1,000 grounded queries) on billed accounts.",
                                        color = YuzinWarning,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                        "OFF" -> {
                            Text(
                                "Search Grounding disabled. Yuzin responds purely from internal model weights with zero external search requests or quota usage.",
                                color = YuzinTextMuted,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        else -> {
                            Text(
                                "AUTO (Default): Searches only when fresh facts, scientific evidence, or breaking news are detected. Preserves quota on conversational chat.",
                                color = YuzinTextSecondary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Safety & Ethical Safeguards Note
            Surface(
                color = YuzinSurface.copy(alpha = 0.5f),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "🛡️ Contextual Safety: Teasing, sarcasm, and debate are automatically suspended when emotional distress, crisis, or grief is sensed.",
                        color = YuzinTextMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Test personality preview
            Button(
                onClick = {
                    val sample = generatePreviewVoice(userProfile)
                    testPreviewText = sample
                    viewModel.testVoice(sample)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("preview_personality_button"),
                colors = ButtonDefaults.buttonColors(containerColor = YuzinSurfaceElevated)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = YuzinCyanPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Hear Yuzin in this Personality", color = YuzinTextPrimary)
            }

            if (testPreviewText != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = YuzinSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinSurfaceBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Yuzin says:", color = YuzinCyanPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("\"$testPreviewText\"", color = YuzinTextPrimary, fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    leftText: String,
    rightText: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = YuzinTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text("${(value * 100).toInt()}%", color = YuzinCyanPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }

        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = YuzinCyanPrimary,
                activeTrackColor = YuzinCyanPrimary,
                inactiveTrackColor = YuzinSurfaceBorder
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(leftText, color = YuzinTextMuted, fontSize = 10.sp)
            Text(rightText, color = YuzinTextMuted, fontSize = 10.sp)
        }
    }
}

private fun generatePreviewVoice(profile: com.example.data.model.UserProfile): String {
    return when {
        profile.sarcasm > 0.7f && profile.directness > 0.7f ->
            "Let's be real: you set my sarcasm to high, so don't expect polite nodding. What flawed idea are we dissecting today?"
        profile.debate > 0.8f ->
            "I'm ready to poke holes in whatever theory you're holding onto. Bring your best arguments."
        profile.humor > 0.8f ->
            "Finally, someone with good taste in digital companions. What chaos are we creating today?"
        profile.emotionalSupport > 0.8f ->
            "I'm right here with you. Tell me whatever's on your mind — no pressure, just listening."
        else ->
            "I'm calibrated to your wavelength. Speak your mind whenever you're ready."
    }
}
