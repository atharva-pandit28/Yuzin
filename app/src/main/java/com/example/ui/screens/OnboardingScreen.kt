package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PersonalityProfile
import com.example.data.model.Preset
import com.example.data.model.UserProfile
import com.example.ui.components.OrbState
import com.example.ui.components.YuzinOrb
import com.example.ui.theme.*
import com.example.ui.viewmodel.ButtonTestStatus
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    viewModel: YuzinViewModel,
    onFinished: () -> Unit
) {
    var step by remember { mutableIntStateOf(1) }
    val totalSteps = 9

    val context = LocalContext.current
    val activityContext = remember(context) {
        var cur: Context = context
        while (cur is ContextWrapper && cur !is Activity) {
            cur = cur.baseContext
        }
        cur
    }
    val userProfile by viewModel.userProfile.collectAsState()
    val buttonStatuses by viewModel.buttonTestStatuses.collectAsState()
    val authState by viewModel.authState.collectAsState()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsState()

    var userNameInput by remember { mutableStateOf(userProfile.userName) }
    var aiNicknameInput by remember { mutableStateOf(userProfile.aiNickname) }
    var languageChoice by remember { mutableStateOf(userProfile.primaryLanguage) }
    var selectedPresetName by remember { mutableStateOf(userProfile.currentPresetName) }
    var sarcasmLevel by remember { mutableFloatStateOf(userProfile.sarcasm) }
    var debateChoice by remember { mutableStateOf("Challenge me with reasoned arguments") }
    var interestsInput by remember { mutableStateOf(userProfile.interests) }
    var initialSecretNote by remember { mutableStateOf("") }

    val scrollState = rememberScrollState()
    val colors = LocalYuzinColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Progress bar and Skip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LinearProgressIndicator(
                    progress = { step.toFloat() / totalSteps },
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = colors.primary,
                    trackColor = colors.surfaceElevated
                )

                Spacer(modifier = Modifier.width(16.dp))

                TextButton(
                    onClick = {
                        viewModel.completeOnboarding()
                        onFinished()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("skip_onboarding_button")
                ) {
                    Text("Skip", color = colors.textSecondary, fontSize = 14.sp)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                // Friendly Orb
                YuzinOrb(
                    state = OrbState.IDLE,
                    size = 120.dp
                )

                Spacer(modifier = Modifier.height(20.dp))

            // Step Content
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    slideInHorizontally { width -> width } + fadeIn() togetherWith
                            slideOutHorizontally { width -> -width } + fadeOut()
                },
                label = "onboarding_steps"
            ) { currentStep ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    when (currentStep) {
                        1 -> {
                            StepHeader(
                                question = "Hey, I'm Yuzin.",
                                subtext = "What should I call you?"
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            OutlinedTextField(
                                value = userNameInput,
                                onValueChange = { userNameInput = it },
                                placeholder = { Text("Your name or nickname", color = colors.textMuted) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboarding_user_name_input"),
                                colors = outlinedFieldColors()
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            val isSigningIn = authState is com.example.data.model.AuthState.SigningIn
                            OutlinedButton(
                                onClick = { viewModel.signInWithGoogle(activityContext) },
                                enabled = !isSigningIn,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("onboarding_google_signin_btn"),
                                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Signing in…", color = colors.primary, fontSize = 13.sp)
                                } else {
                                    Icon(
                                        Icons.Default.AccountCircle,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Already have an account? Sign in with Google",
                                        color = colors.textSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            if (!accountStatusMessage.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = accountStatusMessage.orEmpty(),
                                    color = colors.textSecondary,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        2 -> {
                            StepHeader(
                                question = "Do you want to give me a nickname,",
                                subtext = "or should I stay Yuzin?"
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            OutlinedTextField(
                                value = aiNicknameInput,
                                onValueChange = { aiNicknameInput = it },
                                placeholder = { Text("e.g. Yuzin, Zee, Echo", color = colors.textMuted) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("onboarding_ai_nickname_input"),
                                colors = outlinedFieldColors()
                            )
                        }

                        3 -> {
                            StepHeader(
                                question = "What language do you usually think and speak in?",
                                subtext = "We can use more than one or switch anytime."
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            val languages = listOf("English", "Hindi", "Hinglish", "Spanish", "French", "Japanese", "German")
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                languages.forEach { lang ->
                                    FilterChip(
                                        selected = languageChoice == lang,
                                        onClick = { languageChoice = lang },
                                        label = { Text(lang) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = colors.primary.copy(alpha = 0.2f),
                                            selectedLabelColor = colors.primary
                                        ),
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }

                        4 -> {
                            StepHeader(
                                question = "What kind of voice should I have?",
                                subtext = "Pick a presentation and give it a test listen."
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                listOf("Neutral", "Masculine", "Feminine").forEach { gender ->
                                    val isSelected = userProfile.voiceGender == gender
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.selectVoicePresentation(gender)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (isSelected) colors.secondary.copy(alpha = 0.2f) else Color.Transparent
                                        ),
                                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                            brush = androidx.compose.ui.graphics.SolidColor(
                                                if (isSelected) colors.secondary else colors.outline
                                            )
                                        )
                                    ) {
                                        Text(gender, color = if (isSelected) colors.secondary else colors.textPrimary)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            val previewStatus = buttonStatuses["onboarding_preview"]
                            FilledTonalButton(
                                onClick = { viewModel.testVoice() },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colors.surfaceElevated,
                                    contentColor = colors.primary
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("preview_voice_btn")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Preview ${userProfile.voiceGender} Voice")
                            }

                            if (previewStatus != null && previewStatus.phase != TestButtonPhase.IDLE) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = when (previewStatus.phase) {
                                        TestButtonPhase.REQUESTING -> "⏳ Processing preview..."
                                        TestButtonPhase.STARTED -> "🔊 Playing ${userProfile.voiceGender} voice..."
                                        TestButtonPhase.DONE -> "✓ ${userProfile.voiceGender} voice ready"
                                        TestButtonPhase.ERROR -> "⚠️ ${previewStatus.message}"
                                        else -> ""
                                    },
                                    color = when (previewStatus.phase) {
                                        TestButtonPhase.ERROR -> YuzinTheme.colors.warning
                                        TestButtonPhase.DONE -> YuzinTheme.colors.success
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        5 -> {
                            StepHeader(
                                question = "What kind of friend are you looking for?",
                                subtext = "Choose a vibe to start. You can fine-tune every slider later."
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            PersonalityProfile.Presets.take(5).forEach { preset ->
                                val isSelected = selectedPresetName == preset.name
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clickable {
                                            selectedPresetName = preset.name
                                            viewModel.applyPreset(preset)
                                            sarcasmLevel = preset.profile.sarcasm
                                        },
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) colors.surfaceElevated else colors.surface
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (isSelected) colors.primary else colors.outline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                preset.name,
                                                color = if (isSelected) colors.primary else colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 15.sp
                                            )
                                            Text(preset.description, color = colors.textSecondary, fontSize = 12.sp)
                                        }
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = colors.primary)
                                        }
                                    }
                                }
                            }
                        }

                        6 -> {
                            StepHeader(
                                question = "How much sarcasm and dark humor can I get away with?",
                                subtext = "From gentle support to razor-sharp banter."
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Text(
                                "Sarcasm Level: ${(sarcasmLevel * 100).toInt()}%",
                                color = colors.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Slider(
                                value = sarcasmLevel,
                                onValueChange = { sarcasmLevel = it },
                                valueRange = 0f..1f,
                                modifier = Modifier.fillMaxWidth(),
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.outline
                                )
                            )
                            Text(
                                text = when {
                                    sarcasmLevel < 0.3f -> "Gentle, wholesome, zero burns."
                                    sarcasmLevel < 0.7f -> "Playful teasing, witty comebacks."
                                    else -> "Brutally sarcastic best-friend roasts."
                                },
                                color = colors.textSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        7 -> {
                            StepHeader(
                                question = "When we disagree...",
                                subtext = "Do you want pushback and debate, or mostly listening?"
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            listOf(
                                "Challenge me with reasoned arguments",
                                "Mostly listen and support, debate only when I ask",
                                "A 50/50 mix: listen first, then give your candid take"
                            ).forEach { option ->
                                val isSelected = debateChoice == option
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp)
                                        .clickable { debateChoice = option },
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) colors.surfaceElevated else colors.surface
                                    ),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        if (isSelected) colors.secondary else colors.outline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            option,
                                            color = if (isSelected) colors.secondary else colors.textPrimary,
                                            fontSize = 14.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isSelected) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = colors.secondary)
                                        }
                                    }
                                }
                            }
                        }

                        8 -> {
                            StepHeader(
                                question = "What are a few things you're really into?",
                                subtext = "Books, sci-fi, philosophy, indie games, astrophysics, music..."
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            OutlinedTextField(
                                value = interestsInput,
                                onValueChange = { interestsInput = it },
                                placeholder = { Text("e.g. Cinema, AI, Space, Coding, Rock music", color = colors.textMuted) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp),
                                colors = outlinedFieldColors()
                            )
                        }

                        9 -> {
                            StepHeader(
                                question = "Anything you'd like me to know right now?",
                                subtext = "Or should we figure each other out as we go?"
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            OutlinedTextField(
                                value = initialSecretNote,
                                onValueChange = { initialSecretNote = it },
                                placeholder = { Text("A project you're working on, a big goal, or leave empty!", color = colors.textMuted) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp),
                                colors = outlinedFieldColors()
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Navigation Back / Next / Finish (pinned outside scroll)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 1) {
                    OutlinedButton(
                        onClick = { step-- },
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("onboarding_back_button"),
                        shape = RoundedCornerShape(27.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                    }
                }
                Button(
                    onClick = {
                        if (step < totalSteps) {
                            step++
                        } else {
                            // Map Step 7 disagreement preference cleanly to debate & tone
                            val (mappedDebate, mappedTone) = when {
                                debateChoice.startsWith("Challenge") -> 0.8f to "Direct & Challenging"
                                debateChoice.startsWith("Mostly listen") -> 0.2f to "Gentle & Supportive"
                                else -> 0.55f to "Balanced Companion"
                            }
                            val current = userProfile
                            val updated = current.copy(
                                userName = userNameInput.ifBlank { "Friend" },
                                aiNickname = aiNicknameInput.ifBlank { "Yuzin" },
                                primaryLanguage = languageChoice,
                                currentPresetName = selectedPresetName,
                                sarcasm = sarcasmLevel,
                                debate = mappedDebate,
                                conversationTone = mappedTone,
                                interests = interestsInput,
                                isOnboardingCompleted = true
                            )
                            viewModel.updateProfile(updated)

                            if (initialSecretNote.isNotBlank()) {
                                viewModel.addMemory(
                                    category = "Goal",
                                    content = initialSecretNote,
                                    confidence = "Confirmed"
                                )
                            }

                            onFinished()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("onboarding_continue_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(27.dp)
                ) {
                    Text(
                        text = if (step < totalSteps) "Next" else "Meet Yuzin",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StepHeader(question: String, subtext: String) {
    val colors = LocalYuzinColors.current
    Text(
        text = question,
        color = colors.textPrimary,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = subtext,
        color = colors.textSecondary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        lineHeight = 20.sp
    )
}

@Composable
private fun outlinedFieldColors(): TextFieldColors {
    val colors = LocalYuzinColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outline,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        focusedContainerColor = colors.surface,
        unfocusedContainerColor = colors.surface
    )
}
