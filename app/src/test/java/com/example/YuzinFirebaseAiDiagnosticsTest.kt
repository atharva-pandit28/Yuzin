package com.example

import com.example.data.model.ConversationMessage
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import com.example.domain.ai.*
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.net.ConnectException
import java.net.UnknownHostException
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuzinFirebaseAiDiagnosticsTest {

    @Test
    fun testAllDiagnosticCodesExist() {
        val expectedCodes = listOf(
            AiDiagnosticCode.LIVE_SUCCESS,
            AiDiagnosticCode.FIREBASE_NOT_INITIALIZED,
            AiDiagnosticCode.APP_CHECK_FAILURE,
            AiDiagnosticCode.NETWORK_FAILURE,
            AiDiagnosticCode.MODEL_UNAVAILABLE,
            AiDiagnosticCode.QUOTA_EXCEEDED,
            AiDiagnosticCode.REQUEST_TIMEOUT,
            AiDiagnosticCode.EMPTY_RESPONSE,
            AiDiagnosticCode.OFFLINE_LOCAL_MODE
        )
        for (code in expectedCodes) {
            assertNotNull(AiDiagnosticCode.valueOf(code.name))
        }
    }

    @Test
    fun testAiDiagnosticJsonSerialization() {
        val diagnostic = AiDiagnostic(
            code = AiDiagnosticCode.APP_CHECK_FAILURE,
            summary = "App Check Failed",
            technicalDetails = "HTTP 403 Forbidden: App Check token invalid on physical device",
            actionableGuidance = "Register device debug token in Firebase Console under App Check debug tokens.",
            isLiveGemini = false,
            modelAttempted = "gemini-3.8-flash",
            httpStatusCode = 403
        )

        val json = diagnostic.toJson()
        assertTrue(json.contains("APP_CHECK_FAILURE"))
        assertTrue(json.contains("403"))

        val parsed = AiDiagnostic.fromJson(json)
        assertNotNull(parsed)
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, parsed?.code)
        assertEquals("App Check Failed", parsed?.summary)
        assertEquals(403, parsed?.httpStatusCode)
        assertFalse(parsed?.isLiveGemini ?: true)
    }

    @Test
    fun testClassifyExceptionUninitialized() {
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = null,
            fallbackEx = null,
            isConfigured = false
        )
        assertEquals(AiDiagnosticCode.FIREBASE_NOT_INITIALIZED, diagnostic.code)
        assertFalse(diagnostic.isLiveGemini)
        assertTrue(diagnostic.technicalDetails.contains("google-services.json", ignoreCase = true))
    }

    @Test
    fun testClassifyExceptionTimeout() {
        val timeoutEx = Exception("Timed out waiting for 60000 ms")
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = timeoutEx,
            isConfigured = true
        )
        assertEquals(AiDiagnosticCode.REQUEST_TIMEOUT, diagnostic.code)
        assertFalse(diagnostic.isLiveGemini)
    }

    @Test
    fun testClassifyExceptionNetwork() {
        val netEx = UnknownHostException("Unable to resolve host generativelanguage.googleapis.com")
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = netEx,
            isConfigured = true
        )
        assertEquals(AiDiagnosticCode.NETWORK_FAILURE, diagnostic.code)
        assertFalse(diagnostic.isLiveGemini)

        val connEx = ConnectException("Connection refused")
        val diag2 = GeminiApiService.classifyException(primaryEx = connEx, isConfigured = true)
        assertEquals(AiDiagnosticCode.NETWORK_FAILURE, diag2.code)
    }

    @Test
    fun testClassifyExceptionAppCheck403() {
        val ex = Exception("FirebaseException: 403 Forbidden - App Check token is invalid or missing")
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = ex,
            isConfigured = true
        )
        assertEquals(AiDiagnosticCode.APP_CHECK_FAILURE, diagnostic.code)
        assertFalse(diagnostic.isLiveGemini)
        assertTrue(diagnostic.actionableGuidance.contains("App Check", ignoreCase = true))
    }

    @Test
    fun testClassifyExceptionModelNotFound404() {
        val ex = Exception("404 Not Found: Model gemini-3.8-flash does not exist or has not been deployed to this project")
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = ex,
            isConfigured = true
        )
        assertEquals(AiDiagnosticCode.MODEL_UNAVAILABLE, diagnostic.code)
        assertEquals(404, diagnostic.httpStatusCode)
        assertFalse(diagnostic.isLiveGemini)
    }

    @Test
    fun testClassifyExceptionRateLimit429() {
        val ex = Exception("429 Resource has been exhausted: Quota exceeded for project")
        val diagnostic = GeminiApiService.classifyException(
            primaryEx = ex,
            isConfigured = true
        )
        assertEquals(AiDiagnosticCode.QUOTA_EXCEEDED, diagnostic.code)
        assertEquals(429, diagnostic.httpStatusCode)
        assertFalse(diagnostic.isLiveGemini)
        assertTrue(diagnostic.summary.contains("Quota", ignoreCase = true))
    }

    @Test
    fun testLiveSuccessDiagnostic() {
        val diagnostic = AiDiagnostic.liveSuccess("gemini-3.8-flash")
        assertEquals(AiDiagnosticCode.LIVE_SUCCESS, diagnostic.code)
        assertTrue(diagnostic.isLiveGemini)
        assertEquals("gemini-3.8-flash", diagnostic.modelAttempted)
    }

    @Test
    fun testConversationMessageDiagnosticFields() {
        val message = ConversationMessage(
            sessionId = "test-session",
            sender = "yuzin",
            text = "Hello! I am ready.",
            isLiveGemini = false,
            aiDiagnosticJson = AiDiagnostic.offlineLocalMode().toJson()
        )

        assertFalse(message.isLiveGemini)
        assertTrue(message.aiDiagnosticJson.contains("OFFLINE_LOCAL_MODE"))
    }

    @Test
    fun testLocalFallbackWhenOfflinePreservesKnowledgeAndAnswers() = runBlocking {
        val mockService = GeminiApiService()
        val engine = ConversationEngine(mockService)
        val profile = UserProfile(userName = "Atharva", primaryLanguage = "English")
        val personality = PersonalityProfile()

        val response = engine.getResponse(
            userMessage = "Explain quantum computing simply",
            profile = profile,
            personality = personality,
            memories = emptyList(),
            recentMessages = emptyList()
        )

        // When unconfigured or offline, engine cleanly falls back
        assertFalse("Must be marked as offline/fallback", response.isLiveGemini)
        assertNotNull(response.diagnostic)
        // Must contain real knowledge, not deflections
        assertTrue("Must explain quantum principles", response.replyText.contains("superposition", ignoreCase = true) || response.replyText.contains("qubit", ignoreCase = true))
        assertFalse("Must NOT contain canned deflection", response.replyText.contains("practical way mein kaise leke jaane", ignoreCase = true))
        assertFalse("Must NOT contain next step deflection", response.replyText.contains("Next step kya plan", ignoreCase = true))
    }
}
