package com.example

import com.example.domain.backend.BackendContextLimitsDto
import com.example.domain.backend.BackendContextTurnDto
import com.example.domain.backend.BackendCredentialProvider
import com.example.domain.backend.BackendGenerateRequestDto
import com.example.domain.backend.DefaultYuzinBackendClient
import com.example.domain.backend.EndpointValidationResult
import com.example.domain.backend.YuzinBackendConfig
import com.example.domain.backend.YuzinBackendResult
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.Executors

class YuzinPhase29BackendIntegrationTest {

    private class FakeCredentialProvider(
        private val idToken: String? = "fake-firebase-id-token",
        private val appCheckToken: String? = "fake-app-check-token",
        private val throwOnCall: Throwable? = null
    ) : BackendCredentialProvider {
        override suspend fun getFirebaseIdToken(forceRefresh: Boolean): String? {
            throwOnCall?.let { throw it }
            return idToken
        }

        override suspend fun getAppCheckToken(forceRefresh: Boolean): String? {
            throwOnCall?.let { throw it }
            return appCheckToken
        }
    }

    @Test
    fun configValidation_enforcesHttpsAndHonestUnconfiguredDefault() {
        val unconfigured = YuzinBackendConfig()
        assertFalse(unconfigured.isConfigured())
        val unconfResult = unconfigured.validateEndpoint()
        assertTrue(unconfResult is EndpointValidationResult.Invalid && unconfResult.isUnconfigured)

        val plainRemote = YuzinBackendConfig(baseUrl = "http://api.example.com")
        assertFalse(plainRemote.isConfigured())

        val loopback = YuzinBackendConfig(baseUrl = "http://127.0.0.1:8080")
        assertTrue(loopback.isConfigured())
        assertEquals(
            "http://127.0.0.1:8080/",
            (loopback.validateEndpoint() as EndpointValidationResult.Valid).normalizedBaseUrl
        )

        val httpsRemote = YuzinBackendConfig(baseUrl = "https://backend.example.com")
        assertTrue(httpsRemote.isConfigured())
    }

    @Test
    fun unconfiguredAndOfflineAndSignedOut_failGracefullyWithoutNetworkCalls() = runTest {
        val unconfClient = DefaultYuzinBackendClient(
            config = YuzinBackendConfig(baseUrl = ""),
            credentials = FakeCredentialProvider()
        )
        assertTrue(unconfClient.checkHealth() is YuzinBackendResult.NotConfigured)
        assertTrue(unconfClient.listProviders() is YuzinBackendResult.NotConfigured)

        val offlineClient = DefaultYuzinBackendClient(
            config = YuzinBackendConfig(baseUrl = "https://backend.example.com"),
            credentials = FakeCredentialProvider(),
            isNetworkOnline = { false }
        )
        assertTrue(offlineClient.checkReadiness() is YuzinBackendResult.Offline)
        assertTrue(offlineClient.listProviders() is YuzinBackendResult.Offline)

        val signedOutClient = DefaultYuzinBackendClient(
            config = YuzinBackendConfig(baseUrl = "https://backend.example.com"),
            credentials = FakeCredentialProvider(idToken = null),
            isNetworkOnline = { true }
        )
        val unauth = signedOutClient.listProviders()
        assertTrue(unauth is YuzinBackendResult.Unauthorized)
        assertEquals("MISSING_FIREBASE_SESSION", (unauth as YuzinBackendResult.Unauthorized).code)
    }

    @Test(expected = CancellationException::class)
    fun coroutineCancellation_isPropagatedWithoutSwallowing() = runTest {
        val client = DefaultYuzinBackendClient(
            config = YuzinBackendConfig(baseUrl = "https://backend.example.com"),
            credentials = FakeCredentialProvider(throwOnCall = CancellationException("cancelled"))
        )
        client.listProviders()
    }

    @Test
    fun retrofitMoshiClient_executesHealthReadyProvidersUsageGenerateAndErrorMapping() = runTest {
        var lastAuthHeader: String? = null
        var lastAppCheckHeader: String? = null
        var lastGenerateBody: String = ""

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newSingleThreadExecutor()

        fun respond(ex: HttpExchange, status: Int, json: String, extraHeaders: Map<String, String> = emptyMap()) {
            val bytes = json.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            extraHeaders.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }

        server.createContext("/health") { ex ->
            respond(
                ex,
                200,
                """{"status":"ok","service":"yuzin-intelligence-backend","api_version":"v1","environment":"development"}"""
            )
        }
        server.createContext("/ready") { ex ->
            respond(
                ex,
                200,
                """{"ready":true,"status":"ready","checks":{"firebase_auth_verifier":{"ready":true,"detail":"ok"},"app_check":{"ready":true,"mode":"required","detail":"ok"},"providers":{"any_configured":false,"configured_count":0,"declared_count":2}},"reserved_extension_hooks":{"knowledge_retriever":"NOT_CONFIGURED"}}"""
            )
        }
        server.createContext("/v1/providers") { ex ->
            lastAuthHeader = ex.requestHeaders.getFirst("Authorization")
            lastAppCheckHeader = ex.requestHeaders.getFirst("X-Firebase-AppCheck")
            respond(
                ex,
                200,
                """{"contract_version":"v1","providers":[{"provider_id":"groq","display_name":"Groq Inference (Planned Phase 30)","configured":false,"status":"NOT_CONFIGURED","status_reason":"Planned Phase 30","default_model_id":"unconfigured","supported_models":[],"capabilities":{"text_generation":true,"streaming":true,"tool_calling":true,"structured_output":true,"usage_reporting":true,"max_context_window":131072}}]}"""
            )
        }
        server.createContext("/v1/usage") { ex ->
            respond(
                ex,
                200,
                """{"contract_version":"v1","owner_uid":"uid-test-1","date_key":"2026-12-07","month_key":"2026-12","daily_requests":2,"monthly_requests":12,"daily_tokens":340,"monthly_tokens":2200,"limits":{"daily_request_limit":250,"monthly_request_limit":5000,"daily_token_limit":120000,"monthly_token_limit":2000000},"provider_requests":{"stub_ai":2},"failure_counts":{}}"""
            )
        }
        server.createContext("/v1/conversations/generate") { ex ->
            lastGenerateBody = ex.requestBody.bufferedReader(Charsets.UTF_8).readText()
            when {
                lastGenerateBody.contains("trigger_429") -> respond(
                    ex,
                    429,
                    """{"error":{"code":"RATE_LIMIT_EXCEEDED","message":"Too many requests for AIzaSyLeakSecret987654321","request_id":"req-429","retryable":true}}""",
                    mapOf("Retry-After" to "42", "X-Request-Id" to "req-429")
                )
                lastGenerateBody.contains("trigger_403") -> respond(
                    ex,
                    403,
                    """{"error":{"code":"CONVERSATION_OWNERSHIP_VIOLATION","message":"Access denied for user@example.com","request_id":"req-403","retryable":false}}"""
                )
                else -> respond(
                    ex,
                    200,
                    """{"contract_version":"v1","conversation_id":"conv-android-1","request_id":"req-android-1","owner_uid":"uid-test-1","content":"Hello from backend foundation","role":"assistant","provider":{"provider_id":"stub_ai","model_id":"stub-v1","finish_reason":"stop"},"usage":{"prompt_tokens":5,"completion_tokens":7,"total_tokens":12,"latency_ms":14,"estimated_cost_usd":null,"tokens_reported_by_provider":true}}""",
                    mapOf("X-Request-Id" to "req-android-1")
                )
            }
        }
        server.start()
        try {
            val port = server.address.port
            val client = DefaultYuzinBackendClient(
                config = YuzinBackendConfig(baseUrl = "http://127.0.0.1:$port"),
                credentials = FakeCredentialProvider(
                    idToken = "id-tok-abc",
                    appCheckToken = "ac-tok-xyz"
                )
            )

            val health = client.checkHealth() as YuzinBackendResult.Success
            assertEquals("ok", health.data.status)
            assertEquals("v1", health.data.apiVersion)

            val ready = client.checkReadiness() as YuzinBackendResult.Success
            assertTrue(ready.data.ready)
            assertFalse(ready.data.checks.providers!!.anyConfigured)
            assertEquals(2, ready.data.checks.providers!!.declaredCount)

            val providers = client.listProviders() as YuzinBackendResult.Success
            assertEquals("Bearer id-tok-abc", lastAuthHeader)
            assertEquals("ac-tok-xyz", lastAppCheckHeader)
            assertEquals("groq", providers.data.providers.single().providerId)
            assertEquals("NOT_CONFIGURED", providers.data.providers.single().status)

            val usage = client.getUsageSummary() as YuzinBackendResult.Success
            assertEquals("uid-test-1", usage.data.ownerUid)
            assertEquals(250, usage.data.limits.dailyRequestLimit)

            val gen = client.generate(
                BackendGenerateRequestDto(
                    conversationId = "conv-android-1",
                    requestId = "req-android-1",
                    message = "Test message",
                    history = listOf(BackendContextTurnDto(role = "user", content = "Prior turn", timestampMs = 100L)),
                    contextLimits = BackendContextLimitsDto(maxHistoryTurns = 10, maxHistoryChars = 8000, maxOutputTokens = 800)
                )
            ) as YuzinBackendResult.Success
            assertEquals("Hello from backend foundation", gen.data.content)
            assertEquals("req-android-1", gen.requestId)
            assertTrue(lastGenerateBody.contains("\"conversation_id\":\"conv-android-1\""))
            assertTrue(lastGenerateBody.contains("\"max_history_turns\":10"))

            val rateLimited = client.generate(
                BackendGenerateRequestDto(
                    conversationId = "conv-android-1",
                    requestId = "req-429",
                    message = "trigger_429"
                )
            ) as YuzinBackendResult.RateLimited
            assertEquals(42, rateLimited.retryAfterSeconds)
            assertFalse(rateLimited.message.contains("AIzaSyLeakSecret987654321"))

            val forbidden = client.generate(
                BackendGenerateRequestDto(
                    conversationId = "conv-android-1",
                    requestId = "req-403",
                    message = "trigger_403"
                )
            ) as YuzinBackendResult.Forbidden
            assertEquals("CONVERSATION_OWNERSHIP_VIOLATION", forbidden.code)
            assertFalse(forbidden.message.contains("user@example.com"))
        } finally {
            server.stop(0)
        }
    }
}
