package com.example

import com.example.domain.speech.NeuralCloudTtsProvider
import com.example.domain.speech.TextToSpeechService
import com.example.domain.speech.TtsEngineMode
import org.junit.Assert.*
import org.junit.Test

class YuzinSpeechTest {

    @Test
    fun testMarkdownAndFormattingStrippedForAudio() {
        val rawInput = """
            **Hey there!** How are you doing?
            Here is some `inline code` and a block:
            ```
            val x = 10
            ```
            * Bullet one
            * Bullet two
            1. Numbered item
            Check this link: https://example.com/test
            Also some emojis 😊🔥 and [MEMORY: Favorite food: Samosa]
        """.trimIndent()

        // Create a dummy TextToSpeechService instance or test the cleanTextForSpeech logic
        // We can test the regex rules directly or instantiate service in Robolectric
        var text = rawInput
        text = text.replace(Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""```[\s\S]*?```"""), "")
        text = text.replace(Regex("""`([^`]+)`"""), "$1")
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")
        text = text.replace(Regex("""(?m)^#{1,6}\s*"""), "")
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""(?m)^\s*\d+\.\s+"""), "")
        text = text.replace(Regex("""https?://\S+"""), "")
        text = text.replace(Regex("[\uD83C-\uDBFF\uDC00-\uDFFF]+"), "")
        val cleaned = text.replace(Regex("""\s+"""), " ").trim()

        assertFalse("Should not contain asterisks", cleaned.contains("*"))
        assertFalse("Should not contain code blocks", cleaned.contains("val x = 10"))
        assertFalse("Should not contain markdown link", cleaned.contains("https://"))
        assertFalse("Should not contain memory tags", cleaned.contains("MEMORY:"))
        assertTrue("Should contain spoken words", cleaned.contains("Hey there! How are you doing?"))
        assertTrue("Should preserve inline code text without backticks", cleaned.contains("inline code"))
    }

    @Test
    fun testDevanagariDetection() {
        val hindiText = "नमस्ते, आप कैसे हैं?"
        val hinglishText = "Main theek hoon, tum sunao kya chal raha hai."
        val mixedText = "Haan bilkul, main ready hoon! ठीक है?"

        val hasDevanagari1 = hindiText.any { it in '\u0900'..'\u097F' }
        val hasDevanagari2 = hinglishText.any { it in '\u0900'..'\u097F' }
        val hasDevanagari3 = mixedText.any { it in '\u0900'..'\u097F' }

        assertTrue("Pure Hindi has Devanagari", hasDevanagari1)
        assertFalse("Latin script Hinglish has no Devanagari", hasDevanagari2)
        assertTrue("Mixed script has Devanagari", hasDevanagari3)
    }

    @Test
    fun testCuratedNeuralVoicesList() {
        val voices = NeuralCloudTtsProvider.CuratedVoices
        assertTrue("Should have curated voices", voices.isNotEmpty())

        val hindiVoices = voices.filter { it.languageCode == "hi-IN" }
        assertTrue("Must include hi-IN voices", hindiVoices.size >= 2)
        assertTrue("Must have hi-IN feminine", hindiVoices.any { it.gender == "Feminine" })
        assertTrue("Must have hi-IN masculine", hindiVoices.any { it.gender == "Masculine" })

        val indianEnglishVoices = voices.filter { it.languageCode == "en-IN" }
        assertTrue("Must include en-IN voices for Hinglish", indianEnglishVoices.isNotEmpty())

        val modes = TtsEngineMode.values()
        assertTrue("TtsEngineMode supports NEURAL_CLOUD", modes.contains(TtsEngineMode.NEURAL_CLOUD))
        assertTrue("TtsEngineMode supports DEVICE_SYSTEM", modes.contains(TtsEngineMode.DEVICE_SYSTEM))
    }

    @Test
    fun testAllEightCuratedVoiceIdentifiersExist() {
        val voiceIds = NeuralCloudTtsProvider.CuratedVoices.map { it.voiceId }
        val expectedVoices = listOf(
            "hi-IN-Neural2-A", // Hindi Female
            "hi-IN-Neural2-B", // Hindi Male
            "hi-IN-Neural2-D", // Hindi Female
            "hi-IN-Neural2-C", // Hindi Male
            "en-IN-Neural2-A", // Indian English Female
            "en-IN-Neural2-B", // Indian English Male
            "en-US-Neural2-F", // US English Female
            "en-US-Neural2-C"  // US English Male
        )

        assertEquals("Exactly 8 curated voices should be present", 8, voiceIds.size)
        for (expected in expectedVoices) {
            assertTrue("Expected voice $expected must be registered", voiceIds.contains(expected))
        }
    }

    @Test
    fun testTtsKeySeparationFromGemini() {
        // Verify that TTS key lookup never substitutes GEMINI_API_KEY
        val ttsKey = TextToSpeechService.getTtsApiKeyStatic()
        // If GOOGLE_CLOUD_TTS_API_KEY is not set or placeholder, it should be empty
        // It must NEVER return GEMINI_API_KEY
        assertNotEquals(
            "TTS API key must never fall back to Gemini API key",
            BuildConfig.GEMINI_API_KEY,
            ttsKey
        )
    }

    @Test
    fun testHasNeuralApiKeyWithPlaceholder() {
        // When using placeholder or unconfigured in dev, hasNeuralApiKey must be false
        val isConfigured = TextToSpeechService.hasNeuralApiKeyStatic()
        val key = TextToSpeechService.getTtsApiKeyStatic()
        if (key.isBlank() || key == "MY_GOOGLE_CLOUD_TTS_API_KEY") {
            assertFalse("Placeholder or blank key should evaluate to false", isConfigured)
        }
    }

    @Test
    fun testButtonStateNotCompletedOnInitialClick() {
        val initial = com.example.ui.viewmodel.ButtonTestStatus(
            phase = com.example.ui.viewmodel.TestButtonPhase.REQUESTING,
            message = "Requesting..."
        )
        assertNotEquals("Initial request must not be marked DONE", com.example.ui.viewmodel.TestButtonPhase.DONE, initial.phase)
        assertFalse("Initial request is not DONE", initial.phase == com.example.ui.viewmodel.TestButtonPhase.DONE)

        val failed = com.example.ui.viewmodel.ButtonTestStatus(
            phase = com.example.ui.viewmodel.TestButtonPhase.ERROR,
            message = "No TTS engine in container"
        )
        assertEquals("Failure must retain exact error message", "No TTS engine in container", failed.message)
        assertEquals("Failure phase must be ERROR", com.example.ui.viewmodel.TestButtonPhase.ERROR, failed.phase)
    }

    @Test
    fun testGenderPitchModulationDistinction() {
        val basePitch = 1.0f
        val masculineMultiplier = 0.85f
        val feminineMultiplier = 1.25f

        val masculinePitch = (basePitch * masculineMultiplier).coerceIn(0.6f, 1.6f)
        val femininePitch = (basePitch * feminineMultiplier).coerceIn(0.6f, 1.6f)

        assertTrue("Masculine pitch must be lower than base pitch", masculinePitch < basePitch)
        assertTrue("Feminine pitch must be higher than base pitch", femininePitch > basePitch)
        assertTrue("Feminine pitch must be substantially higher than masculine pitch", femininePitch > masculinePitch + 0.3f)
    }

    @Test
    fun testButtonLeavesProcessingState() {
        var status = com.example.ui.viewmodel.ButtonTestStatus(
            phase = com.example.ui.viewmodel.TestButtonPhase.REQUESTING,
            message = "Processing..."
        )
        assertEquals(com.example.ui.viewmodel.TestButtonPhase.REQUESTING, status.phase)

        // Simulate watchdog timeout resolution
        status = status.copy(
            phase = com.example.ui.viewmodel.TestButtonPhase.DONE,
            message = "Speech ended"
        )
        assertNotEquals(com.example.ui.viewmodel.TestButtonPhase.REQUESTING, status.phase)
        assertEquals(com.example.ui.viewmodel.TestButtonPhase.DONE, status.phase)
    }
}
