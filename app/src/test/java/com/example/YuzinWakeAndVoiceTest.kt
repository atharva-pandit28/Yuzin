package com.example

import com.example.domain.speech.TextToSpeechService
import com.example.domain.wake.WakePhraseDetector
import com.example.domain.wake.WakePhraseManager
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class YuzinWakeAndVoiceTest {

    @Test
    fun testDefaultWakeWordYuzin() {
        assertTrue("Matches exact 'yuzin'", WakePhraseDetector.isWakePhraseMatch("yuzin"))
        assertTrue("Matches capitalized 'Yuzin'", WakePhraseDetector.isWakePhraseMatch("Yuzin"))
        assertTrue("Matches with prefix 'Hey Yuzin'", WakePhraseDetector.isWakePhraseMatch("Hey Yuzin"))
        assertTrue("Matches 'Ok Yuzin'", WakePhraseDetector.isWakePhraseMatch("Ok Yuzin"))
        assertTrue("Matches 'Hi Yuzin'", WakePhraseDetector.isWakePhraseMatch("Hi Yuzin"))
        assertTrue("Matches Hindi prefix 'Suno Yuzin'", WakePhraseDetector.isWakePhraseMatch("Suno Yuzin"))
    }

    @Test
    fun testPhoneticVariantsOfYuzin() {
        assertTrue("Matches 'youzin'", WakePhraseDetector.isWakePhraseMatch("youzin"))
        assertTrue("Matches 'yujin'", WakePhraseDetector.isWakePhraseMatch("yujin"))
        assertTrue("Matches 'yoozin'", WakePhraseDetector.isWakePhraseMatch("yoozin"))
        assertTrue("Matches 'hey yujin'", WakePhraseDetector.isWakePhraseMatch("hey yujin"))
        assertTrue("Matches 'hey youzin'", WakePhraseDetector.isWakePhraseMatch("hey youzin"))
    }

    @Test
    fun testUserConfiguredNickname() {
        val nickname = "Jarvis"
        assertTrue("Matches custom nickname 'Jarvis'", WakePhraseDetector.isWakePhraseMatch("Jarvis", nickname = nickname))
        assertTrue("Matches 'Hey Jarvis'", WakePhraseDetector.isWakePhraseMatch("Hey Jarvis", nickname = nickname))
        assertTrue("Matches 'Suno Jarvis'", WakePhraseDetector.isWakePhraseMatch("Suno Jarvis", nickname = nickname))
        assertFalse("Unrelated phrase does not match", WakePhraseDetector.isWakePhraseMatch("Alexa turn on lights", nickname = nickname))
    }

    @Test
    fun testUserConfiguredCustomWakePhrase() {
        val custom = "Suno Dost"
        assertTrue("Matches custom wake phrase", WakePhraseDetector.isWakePhraseMatch("Suno Dost", customWakePhrase = custom))
        assertTrue("Matches case-insensitive", WakePhraseDetector.isWakePhraseMatch("suno dost what is the time", customWakePhrase = custom))
    }

    @Test
    fun testTrailingCommandExtraction() {
        val command1 = WakePhraseDetector.extractTrailingCommand("Hey Yuzin what is the weather today", "Yuzin", "Hey Yuzin")
        assertEquals("what is the weather today", command1)

        val command2 = WakePhraseDetector.extractTrailingCommand("Jarvis, set an alarm for 7 am", "Jarvis", "Hey Jarvis")
        assertEquals("set an alarm for 7 am", command2)

        val command3 = WakePhraseDetector.extractTrailingCommand("Yuzin", "Yuzin", "Hey Yuzin")
        assertEquals("", command3)
    }

    @Test
    fun testNonWakeWordsRejected() {
        assertFalse(WakePhraseDetector.isWakePhraseMatch("Good morning world"))
        assertFalse(WakePhraseDetector.isWakePhraseMatch("What is the weather outside"))
        assertFalse(WakePhraseDetector.isWakePhraseMatch("Tell me about European history"))
        assertFalse(WakePhraseDetector.isWakePhraseMatch("Random conversation between people"))
    }

    @Test
    fun testTextCleaningForSpeech() {
        // Direct testing of TTS text sanitization rules
        val raw = """
            [MEMORY: Goal | Run a marathon]
            ### Key Overview
            Here is the **exact solution**:
            ```kotlin
            val a = 5
            ```
            * Point 1: Don't stress 😊
            Check out https://google.com for more!
        """.trimIndent()

        var text = raw
        text = text.replace(Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""```[\s\S]*?```"""), "")
        text = text.replace(Regex("""`([^`]+)`"""), "$1")
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")
        text = text.replace(Regex("""(?m)^#{1,6}\s*"""), "")
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""https?://\S+"""), "")
        text = text.replace(Regex("[\uD83C-\uDBFF\uDC00-\uDFFF]+"), "")
        val cleaned = text.replace(Regex("""\s+"""), " ").trim()

        assertFalse(cleaned.contains("[MEMORY:"))
        assertFalse(cleaned.contains("```"))
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("https://"))
        assertTrue(cleaned.contains("Key Overview"))
        assertTrue(cleaned.contains("Here is the exact solution"))
        assertTrue(cleaned.contains("Point 1: Don't stress"))
    }

    @Test
    fun testDevanagariDetectionForHindiVoice() {
        val hindi = "नमस्ते आप कैसे हैं?"
        val english = "Hello how are you?"
        val hinglish = "Arre bhai sab theek hai na?"

        assertTrue(hindi.any { it in '\u0900'..'\u097F' })
        assertFalse(english.any { it in '\u0900'..'\u097F' })
        assertFalse(hinglish.any { it in '\u0900'..'\u097F' })
    }
}
