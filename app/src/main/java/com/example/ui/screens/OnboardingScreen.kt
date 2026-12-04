package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AuthState
import com.example.data.model.PersonalityProfile
import com.example.ui.components.OrbState
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.components.YuzinOrb
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    viewModel: YuzinViewModel,
    onFinished: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    val totalSteps = 9

    val context = LocalContext.current
    val activityContext = remember(context) {
        var cur: Context = context
        while (cur is ContextWrapper && cur !is Activity) {
            cur = cur.baseContext
        }
        cur
    }
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val buttonStatuses by viewModel.buttonTestStatuses.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsStateWithLifecycle()

    var userNameInput by rememberSaveable { mutableStateOf(userProfile.userName) }
    var aiNicknameInput by rememberSaveable { mutableStateOf(userProfile.aiNickname) }
    var languageChoice by rememberSaveable { mutableStateOf(userProfile.primaryLanguage) }
    var selectedPresetName by rememberSaveable { mutableStateOf(userProfile.currentPresetName) }
    var sarcasmLevel by rememberSaveable { mutableFloatStateOf(userProfile.sarcasm) }
    var debateChoice by rememberSaveable { mutableStateOf("Challenge me with reasoned arguments") }
    var interestsInput by rememberSaveable { mutableStateOf(userProfile.interests) }
    var initialSecretNote by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = step > 1) {
        step--
    }

    val scrollState = rememberScrollState()
    val semantic = YuzinTheme.colors
    val reducedMotion = YuzinTheme.motion.reducedMotion

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .padding(horizontal = YuzinTheme.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))

            // Progress bar, step indicator & Skip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    LinearProgressIndicator(
                        progress = { step.toFloat() / totalSteps },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(YuzinComponentShapes.Pill),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Step $step of $totalSteps",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.width(YuzinTheme.spacing.md))

                TextButton(
                    onClick = {
                        viewModel.completeOnboarding()
                        onFinished()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("skip_onboarding_button")
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

                if (step == 1) {
                    YuzinBrandLogo(height = 44.dp)
                } else {
                    YuzinOrb(
                        state = OrbState.IDLE,
                        size = 104.dp
                    )
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))

                AnimatedContent(
                    targetState = step,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (slideInHorizontally { width -> width / 3 } + fadeIn(YuzinMotion.standardTween(false))) togetherWith
                                (slideOutHorizontally { width -> -width / 3 } + fadeOut(YuzinMotion.standardTween(false)))
                        }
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
                                    question = "Welcome to Yuzin",
                                    subtext = "Your calm personal AI companion — organized chats, private memories, and optional voice when you want it."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))

                                // Theme Selection right at welcome
                                YuzinSurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    contentPadding = YuzinTheme.spacing.sm,
                                    modifier = Modifier.testTag("onboarding_theme_card")
                                ) {
                                    Text(
                                        text = "Choose your look",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val themeChoices = listOf(
                                            Triple("SYSTEM", "System", Icons.Rounded.BrightnessAuto),
                                            Triple("DARK", "Dark", Icons.Rounded.DarkMode),
                                            Triple("LIGHT", "Light", Icons.Rounded.LightMode)
                                        )
                                        themeChoices.forEach { (mode, label, icon) ->
                                            val selected = userProfile.themeMode.equals(mode, ignoreCase = true)
                                            Surface(
                                                onClick = { viewModel.setThemeMode(mode) },
                                                shape = YuzinComponentShapes.Chip,
                                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(
                                                    width = if (selected) 1.5.dp else 0.75.dp,
                                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .clip(YuzinComponentShapes.Chip)
                                                    .testTag("onboarding_theme_$mode")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Center
                                                ) {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = null,
                                                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))

                                OutlinedTextField(
                                    value = userNameInput,
                                    onValueChange = { userNameInput = it },
                                    label = { Text("What should I call you?") },
                                    placeholder = {
                                        Text(
                                            text = "Your name or nickname",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    singleLine = true,
                                    shape = YuzinComponentShapes.Card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("onboarding_user_name_input"),
                                    colors = onboardingOutlinedFieldColors()
                                )

                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

                                val isSigningIn = authState is AuthState.SigningIn
                                OutlinedButton(
                                    onClick = { viewModel.signInWithGoogle(activityContext) },
                                    enabled = !isSigningIn,
                                    shape = YuzinComponentShapes.Card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("onboarding_google_signin_btn"),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    if (isSigningIn) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Signing in…",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.AccountCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Already have an account? Sign in with Google",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                if (!accountStatusMessage.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = accountStatusMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            2 -> {
                                StepHeader(
                                    question = "Do you want to give me a nickname,",
                                    subtext = "or should I stay Yuzin?"
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                                OutlinedTextField(
                                    value = aiNicknameInput,
                                    onValueChange = { aiNicknameInput = it },
                                    placeholder = {
                                        Text(
                                            text = "e.g. Yuzin, Zee, Echo",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    singleLine = true,
                                    shape = YuzinComponentShapes.Card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("onboarding_ai_nickname_input"),
                                    colors = onboardingOutlinedFieldColors()
                                )
                            }

                            3 -> {
                                StepHeader(
                                    question = "What language do you usually think and speak in?",
                                    subtext = "Full support for English, Hindi & Hinglish, plus best-effort support for more languages anytime."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                                val languages = listOf("English", "Hindi", "Hinglish", "Spanish", "French", "Japanese", "German")
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    languages.forEach { lang ->
                                        FilterChip(
                                            selected = languageChoice == lang,
                                            onClick = { languageChoice = lang },
                                            label = { Text(lang) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        )
                                    }
                                }
                            }

                            4 -> {
                                StepHeader(
                                    question = "What kind of voice should I have?",
                                    subtext = "Pick a presentation and audition playback. Microphone permission is only requested later when you tap Speak."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf("Neutral", "Masculine", "Feminine").forEach { gender ->
                                        val isSelected = userProfile.voiceGender == gender
                                        OutlinedButton(
                                            onClick = { viewModel.selectVoicePresentation(gender) },
                                            shape = YuzinComponentShapes.Card,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                            ),
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                                            )
                                        ) {
                                            Text(
                                                text = gender,
                                                color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))

                                val previewStatus = buttonStatuses["onboarding_preview"]
                                FilledTonalButton(
                                    onClick = { viewModel.testVoice() },
                                    shape = YuzinComponentShapes.Card,
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        contentColor = MaterialTheme.colorScheme.primary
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
                                            TestButtonPhase.REQUESTING -> "Preparing preview…"
                                            TestButtonPhase.STARTED -> "Playing ${userProfile.voiceGender} voice…"
                                            TestButtonPhase.DONE -> "${userProfile.voiceGender} voice ready"
                                            TestButtonPhase.ERROR -> previewStatus.message
                                            else -> ""
                                        },
                                        color = when (previewStatus.phase) {
                                            TestButtonPhase.ERROR -> semantic.warning
                                            TestButtonPhase.DONE -> semantic.success
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }

                            5 -> {
                                StepHeader(
                                    question = "What kind of companion are you looking for?",
                                    subtext = "Choose a vibe to start. You can fine-tune every slider later in Settings."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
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
                                        shape = YuzinComponentShapes.Card,
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                                        ),
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 0.75.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .padding(YuzinTheme.spacing.sm)
                                                .heightIn(min = 48.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = preset.name,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = preset.description,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = MaterialTheme.typography.bodySmall
                                                )
                                            }
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            6 -> {
                                StepHeader(
                                    question = "How much sarcasm and wit can I get away with?",
                                    subtext = "From gentle support to sharp banter."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.lg))
                                Text(
                                    text = "Sarcasm Level: ${(sarcasmLevel * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Slider(
                                    value = sarcasmLevel,
                                    onValueChange = { sarcasmLevel = it },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary,
                                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                                    )
                                )
                                Text(
                                    text = when {
                                        sarcasmLevel < 0.3f -> "Gentle, warm, zero burns."
                                        sarcasmLevel < 0.7f -> "Playful teasing and witty comebacks."
                                        else -> "Sharp best-friend roasts."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }

                            7 -> {
                                StepHeader(
                                    question = "When we disagree...",
                                    subtext = "Do you want reasoned pushback, or mostly calm listening?"
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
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
                                        shape = YuzinComponentShapes.Card,
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                                        ),
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 0.75.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .padding(YuzinTheme.spacing.sm)
                                                .heightIn(min = 48.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = option,
                                                color = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            8 -> {
                                StepHeader(
                                    question = "What are a few things you're really into?",
                                    subtext = "Books, sci-fi, philosophy, indie games, coding, music…"
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                                OutlinedTextField(
                                    value = interestsInput,
                                    onValueChange = { interestsInput = it },
                                    placeholder = {
                                        Text(
                                            text = "e.g. Cinema, AI, Space, Coding, Music",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    shape = YuzinComponentShapes.Card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(110.dp),
                                    colors = onboardingOutlinedFieldColors()
                                )
                            }

                            9 -> {
                                StepHeader(
                                    question = "Anything you'd like me to keep in mind?",
                                    subtext = "Optional — you can also teach or pause memories anytime in Settings."
                                )
                                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                                OutlinedTextField(
                                    value = initialSecretNote,
                                    onValueChange = { initialSecretNote = it },
                                    placeholder = {
                                        Text(
                                            text = "A project you're working on, a big goal, or leave empty!",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    shape = YuzinComponentShapes.Card,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(110.dp),
                                    colors = onboardingOutlinedFieldColors()
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }

            Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

            // Navigation Back / Next / Meet Yuzin (pinned outside scroll)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 1) {
                    OutlinedButton(
                        onClick = { step-- },
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("onboarding_back_button"),
                        shape = YuzinComponentShapes.Pill,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Button(
                    onClick = {
                        if (step < totalSteps) {
                            step++
                        } else {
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
                    shape = YuzinComponentShapes.Pill
                ) {
                    Text(
                        text = if (step < totalSteps) "Next" else "Meet Yuzin",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
            }

            Spacer(modifier = Modifier.height(YuzinTheme.spacing.lg))
        }
    }
}

@Composable
private fun StepHeader(question: String, subtext: String) {
    Text(
        text = question,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = subtext,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun onboardingOutlinedFieldColors(): TextFieldColors {
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface
    )
}
