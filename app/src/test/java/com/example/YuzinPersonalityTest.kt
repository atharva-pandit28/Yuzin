package com.example

import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.AiResponse
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.PersonalityPromptBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class YuzinPersonalityTest {

    @Test
    fun testDefaultPersonalityValues() {
        val profile = UserProfile()
        assertEquals(0.70f, profile.humor, 0.01f)
        assertEquals(0.50f, profile.sarcasm, 0.01f)
        assertEquals(0.70f, profile.directness, 0.01f)
        assertEquals(0.60f, profile.debate, 0.01f)
        assertEquals("Balanced", profile.adaptivePacing)
        assertEquals("Playful & Witty", profile.conversationTone)
        assertEquals("Natural", profile.codeSwitchingStyle)
    }

    @Test
    fun testStandardArchetypePresets() {
        val presets = PersonalityProfile.Presets
        val presetNames = presets.map { it.name }

        assertTrue("Contains Balanced Companion", presetNames.contains("Balanced Companion"))
        assertTrue("Contains Playful & Witty", presetNames.contains("Playful & Witty"))
        assertTrue("Contains Thoughtful & Philosophical", presetNames.contains("Thoughtful & Philosophical"))
        assertTrue("Contains Direct & Candid", presetNames.contains("Direct & Candid"))
        assertTrue("Contains Gentle & Supportive", presetNames.contains("Gentle & Supportive"))

        // Check Playful & Witty traits
        val playful = presets.first { it.name == "Playful & Witty" }.profile
        assertTrue("Playful has high humor", playful.humor >= 0.85f)
        assertTrue("Playful is casual", playful.formality <= 0.25f)

        // Check Thoughtful & Philosophical traits
        val thoughtful = presets.first { it.name == "Thoughtful & Philosophical" }.profile
        assertTrue("Thoughtful has high curiosity", thoughtful.curiosity >= 0.85f)
        assertTrue("Thoughtful has low sarcasm", thoughtful.sarcasm <= 0.25f)

        // Check Gentle & Supportive traits
        val gentle = presets.first { it.name == "Gentle & Supportive" }.profile
        assertTrue("Gentle has high emotional support", gentle.emotionalSupport >= 0.9f)
        assertTrue("Gentle has low to zero sarcasm", gentle.sarcasm <= 0.15f)
    }

    @Test
    fun testPromptBuilderAntiClicheAndEthicalGuardrails() {
        val profile = UserProfile(userName = "Aarav", aiNickname = "Yuzin")
        val personality = PersonalityProfile.Default
        val prompt = PersonalityPromptBuilder.buildSystemPrompt(profile, personality, emptyList(), isDistress = false)

        // Anti-cliche enforcement
        assertTrue("Forbids Certainly cliché", prompt.contains("Certainly!"))
        assertTrue("Forbids As an AI cliché", prompt.contains("As an AI language model"))
        assertTrue("Forbids corporate assistance ending", prompt.contains("Is there anything else I can assist you with"))

        // Respectful disagreement and truthfulness
        assertTrue("Directs not to be a sycophant", prompt.contains("Do NOT be a sycophant"))
        assertTrue("Directs to admit uncertainty", prompt.contains("Admit uncertainty freely"))

        // Digital authenticity
        assertTrue("Forbids claiming biological consciousness", prompt.contains("NEVER claim to have human biological consciousness"))

        // Anti-dependence
        assertTrue("Forbids emotional dependence manipulation", prompt.contains("Never manipulate Aarav into emotional dependence"))
    }

    @Test
    fun testDistressDetectionInEnglishAndHindi() {
        // English distress triggers
        assertTrue("Detects depressed", PersonalityPromptBuilder.isDistressContext("I feel so depressed and hopeless today"))
        assertTrue("Detects panic attack", PersonalityPromptBuilder.isDistressContext("I am having a breakdown and crying"))
        assertTrue("Detects suicidal thoughts", PersonalityPromptBuilder.isDistressContext("I just want to end it all"))

        // Hindi distress triggers
        assertTrue("Detects Hindi grief", PersonalityPromptBuilder.isDistressContext("मैं बहुत दुखी हूँ और रोना आ रहा है"))
        assertTrue("Detects Hindi despair", PersonalityPromptBuilder.isDistressContext("जीने का मन नहीं कर रहा सब खत्म"))

        // Non-distress everyday talk
        assertFalse("Normal joke request", PersonalityPromptBuilder.isDistressContext("Tell me a funny joke about space"))
        assertFalse("Casual coding question", PersonalityPromptBuilder.isDistressContext("How do I debug Room database migrations in Android?"))
    }

    @Test
    fun testDistressSuppressesHumorAndActivatesCrisisSafety() {
        val profile = UserProfile(userName = "Rohan")
        val personality = PersonalityProfile(
            humor = 0.95f,
            sarcasm = 0.90f,
            darkHumor = 0.80f,
            directness = 0.90f,
            debate = 0.85f,
            emotionalSupport = 0.20f
        )

        val prompt = PersonalityPromptBuilder.buildSystemPrompt(profile, personality, emptyList(), isDistress = true)

        // Sarcasm and humor must be clamped to 0.0 in distress
        assertTrue("Humor clamped to 0.0 in distress", prompt.contains("Humor: 0.0"))
        assertTrue("Sarcasm clamped to 0.0 in distress", prompt.contains("Sarcasm: 0.0"))
        assertTrue("Emotional support raised to 1.0 in distress", prompt.contains("Emotional Support: 1.0"))
        assertTrue("Contains distress override banner", prompt.contains("CRITICAL DISTRESS CONTEXT DETECTED"))
        assertTrue("References 988 or emergency services", prompt.contains("988"))
    }

    @Test
    fun testMemoryPartitioningInPrompt() {
        val profile = UserProfile(userName = "Meera", memoryEnabled = true)
        val memories = listOf(
            MemoryItem(id = 1, category = "Goal", content = "Run a half marathon in November", confidence = "Confirmed"),
            MemoryItem(id = 2, category = "Preference", content = "Prefers concise, punchy answers", confidence = "Inferred")
        )

        val prompt = PersonalityPromptBuilder.buildSystemPrompt(profile, PersonalityProfile.Default, memories)

        assertTrue("Contains Confirmed section", prompt.contains("Confirmed Facts & Goals:"))
        assertTrue("Lists confirmed marathon goal", prompt.contains("[Goal] Run a half marathon in November"))
        assertTrue("Contains Inferred section", prompt.contains("Inferred Style Preferences"))
        assertTrue("Lists inferred concise preference", prompt.contains("[Preference] Prefers concise, punchy answers"))
    }

    @Test
    fun testLocalFallbackDistressResponseProvidesComfort() {
        val profile = UserProfile(userName = "Karan", primaryLanguage = "English")
        val personality = PersonalityProfile(sarcasm = 0.95f, directness = 0.95f)

        // Mock empty GeminiApiService
        val fakeGemini = GeminiApiService()
        val engine = ConversationEngine(fakeGemini)

        val response = runBlocking {
            engine.getResponse(
                userMessage = "I am feeling so depressed and hopeless today",
                profile = profile,
                personality = personality,
                memories = emptyList(),
                recentMessages = emptyList()
            )
        }

        // Must not contain sarcastic roasts
        assertFalse("Must not roast in distress", response.replyText.contains("brutal honesty", ignoreCase = true))
        assertFalse("Must not joke in distress", response.replyText.contains("entropy", ignoreCase = true))
        assertTrue("Contains compassionate comfort", response.replyText.contains("I hear you, Karan") || response.replyText.contains("988"))
    }

    @Test
    fun testLanguageToneDirectivesForHindiAndHinglish() {
        val hindiProfile = UserProfile(primaryLanguage = "Hindi")
        val hindiPrompt = PersonalityPromptBuilder.buildSystemPrompt(hindiProfile, PersonalityProfile.Default, emptyList())
        assertTrue("Hindi prompt uses tum or tu", hindiPrompt.contains("'तुम' (tum)"))
        assertTrue("Hindi prompt forbids stiff aap", hindiPrompt.contains("NEVER stiff corporate 'आप'"))

        val hinglishProfile = UserProfile(primaryLanguage = "Hinglish")
        val hinglishPrompt = PersonalityPromptBuilder.buildSystemPrompt(hinglishProfile, PersonalityProfile.Default, emptyList())
        assertTrue("Hinglish mentions Arre yaar", hinglishPrompt.contains("Arre yaar"))
    }
}
