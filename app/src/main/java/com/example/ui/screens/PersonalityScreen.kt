package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PersonalityProfile
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonalityScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToVoice: () -> Unit = {}
) {
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    val activeGearLabel = when (userProfile.conversationGear.uppercase()) {
        "FRIEND" -> "Friend Mode"
        "ASSISTANT" -> "Assistant Mode"
        "DEBATE" -> "Debate Mode"
        else -> "Adaptive Mode"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Personality & Gears",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("personality_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("personality_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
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
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                // Active Personality Summary Card
                YuzinSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.testTag("personality_active_summary_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Active Profile",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$activeGearLabel • ${userProfile.currentPresetName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        YuzinBadge(
                            label = userProfile.adaptivePacing,
                            selected = true
                        )
                    }

                    Text(
                        text = "Tone: ${userProfile.conversationTone} • Language: ${userProfile.primaryLanguage} (${userProfile.codeSwitchingStyle})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Speak Replies Automatically",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Voice (${userProfile.voiceGender}) in ${userProfile.primaryLanguage}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = userProfile.autoSpeakResponse,
                            onCheckedChange = { viewModel.toggleAutoSpeakResponse(it) },
                            modifier = Modifier.testTag("personality_voice_reply_switch")
                        )
                    }

                    YuzinOutlinedButton(
                        onClick = onNavigateToVoice,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("personality_open_voice_btn")
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Configure Voice & Language (${userProfile.primaryLanguage})")
                    }
                }

                // Future Turns Notice
                YuzinStatusBanner(
                    title = "Applies to future replies only",
                    message = "Changing gears, presets, or sliders updates upcoming turns and never rewrites past messages.",
                    severity = YuzinBannerSeverity.INFO,
                    modifier = Modifier.testTag("personality_future_turns_note")
                )

                // Section 1: Conversation Gears
                YuzinSectionHeader(
                    title = "Conversation Gears",
                    subtitle = "Choose how Yuzin behaves during conversations. Adaptive Mode automatically switches gears based on your question."
                )

                val gears = listOf(
                    Triple("ADAPTIVE", "Adaptive Mode", "Automatically switches between Friend, Assistant, and Debate based on what you ask."),
                    Triple("FRIEND", "Friend Mode", "Casual, funny, and relaxed companion. Enjoys banter, jokes, and everyday talk without formality."),
                    Triple("ASSISTANT", "Assistant Mode", "Direct, knowledgeable, and practical. Delivers crisp, accurate answers without extra small talk."),
                    Triple("DEBATE", "Debate Mode", "Thoughtful sparring partner. Analyzes assumptions, challenges logic, and gives reasoned counterarguments.")
                )

                Column(verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
                    gears.forEach { (key, title, desc) ->
                        val isSelected = userProfile.conversationGear.equals(key, ignoreCase = true)
                        Surface(
                            shape = YuzinComponentShapes.Card,
                            color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(YuzinComponentShapes.Card)
                                .clickable { viewModel.setConversationGear(key) }
                                .testTag("gear_card_$key")
                        ) {
                            Row(
                                modifier = Modifier.padding(YuzinTheme.spacing.sm),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { viewModel.setConversationGear(key) }
                                )
                                Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Section 2: Personality Presets
                YuzinSectionHeader(
                    title = "Personality Presets",
                    subtitle = "Quick starting points across humor, directness, empathy, and depth."
                )

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(PersonalityProfile.Presets) { preset ->
                        val isSelected = userProfile.currentPresetName == preset.name
                        Surface(
                            shape = YuzinComponentShapes.Card,
                            color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 0.75.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .width(210.dp)
                                .heightIn(min = 84.dp)
                                .clip(YuzinComponentShapes.Card)
                                .clickable { viewModel.applyPreset(preset) }
                                .testTag("preset_${preset.name.replace(" ", "_")}")
                        ) {
                            Column(
                                modifier = Modifier.padding(YuzinTheme.spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xxs)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = preset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Active",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = preset.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Section 3: Fine-Tuning Sliders
                YuzinSectionHeader(
                    title = "Fine-Tuning Sliders",
                    subtitle = "Dial in each personality dimension independently."
                )

                Column(verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
                    PersonalitySlider(
                        title = "Humor & Wit",
                        value = userProfile.humor,
                        onValueChange = { viewModel.updatePersonalitySlider("humor", it) },
                        lowLabel = "Dry & Serious",
                        highLabel = "Playful Banter"
                    )
                    PersonalitySlider(
                        title = "Directness",
                        value = userProfile.directness,
                        onValueChange = { viewModel.updatePersonalitySlider("directness", it) },
                        lowLabel = "Gentle & Tactful",
                        highLabel = "Straight Truth"
                    )
                    PersonalitySlider(
                        title = "Debate & Challenge",
                        value = userProfile.debate,
                        onValueChange = { viewModel.updatePersonalitySlider("debate", it) },
                        lowLabel = "Agreeable",
                        highLabel = "Devil's Advocate"
                    )
                    PersonalitySlider(
                        title = "Emotional Support",
                        value = userProfile.emotionalSupport,
                        onValueChange = { viewModel.updatePersonalitySlider("emotionalSupport", it) },
                        lowLabel = "Pragmatic",
                        highLabel = "Deep Empathy"
                    )
                    PersonalitySlider(
                        title = "Verbosity",
                        value = userProfile.verbosity,
                        onValueChange = { viewModel.updatePersonalitySlider("verbosity", it) },
                        lowLabel = "Concise",
                        highLabel = "Detailed"
                    )
                    PersonalitySlider(
                        title = "Sarcasm & Cheek",
                        value = userProfile.sarcasm,
                        onValueChange = { viewModel.updatePersonalitySlider("sarcasm", it) },
                        lowLabel = "Earnest",
                        highLabel = "Sharp Wit",
                        testTag = "slider_sarcasm"
                    )
                    PersonalitySlider(
                        title = "Dark Humor",
                        value = userProfile.darkHumor,
                        onValueChange = { viewModel.updatePersonalitySlider("darkHumor", it) },
                        lowLabel = "Lighthearted Only",
                        highLabel = "Dry & Edgy",
                        testTag = "slider_dark_humor"
                    )
                }

                // Section 4: Adaptive Style & Web Grounding
                YuzinSectionHeader(
                    title = "Adaptive Style & Web Grounding",
                    subtitle = "Control tone, response length, language switching, and web lookup behavior."
                )

                YuzinSurfaceCard {
                    Text(
                        text = "Conversation Tone",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val tones = listOf(
                        "Playful & Witty",
                        "Balanced Companion",
                        "Thoughtful & Philosophical",
                        "Direct & Challenging",
                        "Gentle & Supportive"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tones.forEach { tone ->
                            val selected = userProfile.conversationTone.equals(tone, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setConversationTone(tone) },
                                label = { Text(tone, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("tone_chip_${tone.lowercase().replace(" ", "_").replace("&", "and")}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "Response Pacing",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Concise", "Balanced", "In-Depth").forEach { pacing ->
                            val selected = userProfile.adaptivePacing.equals(pacing, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setAdaptivePacing(pacing) },
                                label = { Text(pacing, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pacing_chip_${pacing.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "Language Switching Style",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Natural", "Pure Language", "Casual Slang").forEach { style ->
                            val selected = userProfile.codeSwitchingStyle.equals(style, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setCodeSwitchingStyle(style) },
                                label = { Text(style, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("code_switch_chip_${style.lowercase().replace(" ", "_")}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "Web Research Grounding",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Controls when Yuzin fetches fresh web sources to back up live answers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("AUTO" to "Auto", "ALWAYS" to "Always", "OFF" to "Off").forEach { (mode, label) ->
                            val selected = userProfile.researchMode.equals(mode, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.setResearchMode(mode) },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("research_mode_$mode")
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
private fun PersonalitySlider(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    lowLabel: String,
    highLabel: String,
    testTag: String? = null
) {
    YuzinSurfaceCard(contentPadding = YuzinTheme.spacing.sm) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${(value * 100).toInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = lowLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = highLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
