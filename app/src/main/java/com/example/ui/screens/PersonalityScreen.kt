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
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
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
    val colors = LocalYuzinColors.current

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Text("Personality & Gears", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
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
            // Section 1: Conversation Gears
            Text(
                "Conversation Gears",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Choose how Yuzin behaves during conversations. Adaptive Mode automatically switches gears based on your question.",
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            val gears = listOf(
                Triple("ADAPTIVE", "Adaptive Mode", "Automatically switches between Friend, Assistant, and Debate based on what you ask."),
                Triple("FRIEND", "Friend Mode", "Casual, funny, and relaxed companion. Enjoys banter, jokes, and everyday talk without corporate formality."),
                Triple("ASSISTANT", "Assistant Mode", "Direct, knowledgeable, and practical. Delivers crisp, accurate answers without unnecessary small talk."),
                Triple("DEBATE", "Debate Mode", "Thoughtful sparring partner. Analyzes assumptions, challenges logic, and provides reasoned counterarguments.")
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                gears.forEach { (key, title, desc) ->
                    val isSelected = userProfile.conversationGear.equals(key, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colors.surfaceElevated else colors.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) colors.primary else colors.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.setConversationGear(key) }
                            .testTag("gear_card_$key")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.setConversationGear(key) },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.primary)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(desc, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 2: Personality Presets
            Text(
                "Personality Presets",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(PersonalityProfile.Presets) { preset ->
                    val isSelected = userProfile.currentPresetName == preset.name
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colors.surfaceElevated else colors.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isSelected) colors.primary else colors.outline
                        ),
                        modifier = Modifier
                            .width(200.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.applyPreset(preset) }
                            .testTag("preset_${preset.name.replace(" ", "_")}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(preset.name, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                if (isSelected) {
                                    Icon(Icons.Default.Check, contentDescription = "Active", tint = colors.primary, modifier = Modifier.size(16.dp))
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(preset.description, color = colors.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Section 3: Fine-Tuning Sliders
            Text(
                "Fine-Tuning Sliders",
                color = colors.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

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
        }
    }
}

@Composable
private fun PersonalitySlider(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    lowLabel: String,
    highLabel: String
) {
    val colors = LocalYuzinColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("${(value * 100).toInt()}%", color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
            Slider(
                value = value,
                onValueChange = onValueChange,
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.outline
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(lowLabel, color = colors.textMuted, fontSize = 10.sp)
                Text(highLabel, color = colors.textMuted, fontSize = 10.sp)
            }
        }
    }
}
