package com.example

import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.ConversationEngine
import com.example.domain.ai.GeminiApiService
import com.example.domain.speech.TextToSpeechService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun personalityPresets_areValid() {
        assertEquals(7, PersonalityProfile.Presets.size)
        val sarcastic = PersonalityProfile.SarcasticBestFriend
        assertTrue(sarcastic.sarcasm >= 0.8f)
        assertTrue(sarcastic.humor >= 0.8f)

        val honest = PersonalityProfile.BrutallyHonest
        assertEquals(1.0f, honest.directness, 0.01f)
    }

    @Test
    fun userProfile_toPersonalityProfile_preservesValues() {
        val profile = UserProfile(
            humor = 0.9f,
            sarcasm = 0.8f,
            darkHumor = 0.5f,
            directness = 0.95f
        )
        val personality = profile.toPersonalityProfile()
        assertEquals(0.9f, personality.humor, 0.01f)
        assertEquals(0.8f, personality.sarcasm, 0.01f)
        assertEquals(0.5f, personality.darkHumor, 0.01f)
        assertEquals(0.95f, personality.directness, 0.01f)
    }

    @Test
    fun conversationEngine_systemPrompt_includesUserNameAndMemories() {
        val engine = ConversationEngine(GeminiApiService())
        val user = UserProfile(userName = "Jordan", aiNickname = "Yuzin")
        val personality = PersonalityProfile.IntellectualRival
        val memories = listOf(
            MemoryItem(category = "Goal", content = "Build a rocket", confidence = "Confirmed")
        )

        val prompt = engine.buildSystemPrompt(user, personality, memories)
        assertTrue(prompt.contains("Jordan"))
        assertTrue(prompt.contains("Yuzin"))
        assertTrue(prompt.contains("Build a rocket"))
        assertTrue(prompt.contains("CONFIGURED PERSONALITY TUNING"))
    }

    @Test
    fun conversationEngine_hindiPrompt_includesColloquialInstructions() {
        val engine = ConversationEngine(GeminiApiService())
        val hindiProfile = UserProfile(userName = "रोहन", primaryLanguage = "Hindi")
        val prompt = engine.buildSystemPrompt(hindiProfile, PersonalityProfile.SarcasticBestFriend, emptyList())

        assertTrue(prompt.contains("बोलचाल की हिंदुस्तानी"))
        assertTrue(prompt.contains("DO NOT output markdown asterisks"))
    }

    @Test
    fun conversationEngine_hindiFallback_returnsDevanagari() = runBlocking {
        val engine = ConversationEngine(GeminiApiService())
        val hindiProfile = UserProfile(userName = "रोहन", primaryLanguage = "Hindi")
        val response = engine.getResponse(
            userMessage = "नमस्ते युज़िन, क्या हाल है?",
            profile = hindiProfile,
            personality = PersonalityProfile.ChillFriend,
            memories = emptyList(),
            recentMessages = emptyList()
        )

        assertTrue(response.replyText.isNotEmpty())
        assertTrue(response.replyText.any { it in '\u0900'..'\u097F' })
    }
}
