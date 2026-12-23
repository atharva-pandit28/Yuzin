package com.example.domain.ai

import android.content.Context
import android.util.Log
import com.example.domain.research.ResearchSource
import com.example.domain.research.SourceEvaluationEngine
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Candidate
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed class GeminiStreamUpdate {
    data class Partial(
        val accumulatedText: String,
        val deltaText: String,
        val modelUsed: String
    ) : GeminiStreamUpdate()

    data class Completed(
        val result: GeminiDiagnosticResult
    ) : GeminiStreamUpdate()
}

data class GeminiOutput(
    val text: String,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val isGrounded: Boolean = false,
    val modelUsed: String = GeminiApiService.DEFAULT_MODEL,
    val usageMetrics: AiUsageMetrics = AiUsageMetrics(modelUsed = modelUsed),
    val rejectedSourceCount: Int = 0,
    val groundedClaimCount: Int = 0
)

data class GeminiDiagnosticResult(
    val isSuccess: Boolean,
    val text: String?,
    val diagnostic: AiDiagnostic,
    val modelUsed: String = GeminiApiService.DEFAULT_MODEL,
    val sources: List<ResearchSource> = emptyList(),
    val isGrounded: Boolean = false,
    val usageMetrics: AiUsageMetrics = AiUsageMetrics(modelUsed = modelUsed),
    val latencyMs: Long = 0L,
    val searchAttempted: Boolean = false,
    val searchToolSucceeded: Boolean = isGrounded,
    val rejectedSourceCount: Int = 0,
    val groundedClaimCount: Int = 0,
    val timeToFirstTokenMs: Long = 0L
)

open class GeminiApiService(private val context: Context? = null) {

    @Volatile
    var lastRuntimeDiagnostic: AiDiagnostic? = null
        protected set

    companion object {
        private const val TAG = "GeminiApiService"
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

        fun isNetworkAvailable(context: Context?): Boolean {
            if (context == null) return true
            return try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
                val network = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(network) ?: return false
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } catch (_: Exception) {
                true
            }
        }

        /**
         * Normalizes conversation history and appends [userMessage] cleanly:
         * - Drops blank entries
         * - Strips invalid leading model turns
         * - Merges adjacent turns with the same role
         * - Avoids duplicating [userMessage] when the DB history already ends with it
         */
        fun normalizeConversationContents(
            conversationHistory: List<Pair<String, String>>,
            userMessage: String
        ): List<Pair<String, String>> {
            val cleaned = mutableListOf<Pair<String, String>>()
            for ((sender, rawText) in conversationHistory.takeLast(12)) {
                val text = rawText.trim()
                if (text.isBlank()) continue
                val role = if (sender.equals("user", ignoreCase = true)) "user" else "model"
                if (cleaned.isEmpty() && role == "model") continue
                if (cleaned.isNotEmpty() && cleaned.last().first == role) {
                    val prev = cleaned.removeAt(cleaned.lastIndex)
                    cleaned.add(role to "${prev.second}\n$text")
                } else {
                    cleaned.add(role to text)
                }
            }

            val trimmedPrompt = userMessage.trim()
            if (trimmedPrompt.isNotBlank()) {
                val last = cleaned.lastOrNull()
                if (last == null || last.first != "user") {
                    cleaned.add("user" to trimmedPrompt)
                } else if (last.second != trimmedPrompt) {
                    cleaned[cleaned.lastIndex] = "user" to "${last.second}\n$trimmedPrompt"
                }
            }
            return cleaned
        }

        private fun collectCauseChainText(ex: Throwable?): String {
            if (ex == null) return ""
            val sb = StringBuilder()
            var cur: Throwable? = ex
            var depth = 0
            while (cur != null && depth < 6) {
                sb.append(' ').append(cur.javaClass.name).append(' ').append(cur.message.orEmpty())
                cur = cur.cause
                depth++
            }
            return sb.toString()
        }

        /**
         * Safely inspects an exception or pair of exceptions from model attempts and maps to
         * a strongly-typed, user-safe diagnostic classification.
         */
        fun classifyException(
            primaryEx: Throwable?,
            fallbackEx: Throwable? = null,
            isConfigured: Boolean = true
        ): AiDiagnostic {
            if (!isConfigured) {
                return AiDiagnostic.firebaseNotInitialized(
                    "FirebaseApp is not initialized. Ensure app/google-services.json is present."
                )
            }

            val ex = fallbackEx ?: primaryEx
            val rawMsg = ex?.message.orEmpty()
            val safeMsg = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(rawMsg)
            val combined = collectCauseChainText(ex).lowercase()

            return when {
                ex is TimeoutCancellationException || ex is SocketTimeoutException ||
                combined.contains("sockettimeoutexception") || combined.contains("timed out") || combined.contains("timeout") -> {
                    AiDiagnostic.requestTimeout("AI generation exceeded the execution window: ${safeMsg.ifBlank { "Timeout" }}")
                }
                ex is UnknownHostException || ex is ConnectException ||
                combined.contains("unknownhostexception") || combined.contains("connectexception") ||
                combined.contains("unable to resolve host") || combined.contains("network error") ||
                combined.contains("connection refused") || combined.contains("failed to connect") ||
                combined.contains("no address associated") || combined.contains("network is unreachable") ||
                combined.contains("connection reset") || combined.contains("connection closed") ||
                combined.contains("sslhandshake") -> {
                    AiDiagnostic.networkFailure("Device could not reach Firebase AI endpoints: ${safeMsg.ifBlank { "Network unreachable" }}")
                }
                combined.contains("appcheck") || combined.contains("app check") ||
                combined.contains("app_check") || combined.contains("attestation") -> {
                    AiDiagnostic.appCheckFailure(
                        "Firebase rejected request due to App Check verification (HTTP 403): ${safeMsg.ifBlank { "App Check token invalid" }}"
                    )
                }
                combined.contains("429") || combined.contains("resource has been exhausted") ||
                combined.contains("resource_exhausted") || combined.contains("too many requests") ||
                combined.contains("quota") || combined.contains("rate limit") -> {
                    AiDiagnostic.quotaExceeded("Quota or rate limits exceeded on Firebase project (HTTP 429): $safeMsg")
                }
                combined.contains("api key") || combined.contains("api_key") ||
                combined.contains("api_key_service_blocked") ||
                combined.contains("service_disabled") || combined.contains("has not been used in project") ||
                combined.contains("billing") || combined.contains("401") ||
                combined.contains("unauthenticated") || combined.contains("unauthorized") ||
                combined.contains("developer_error") || combined.contains("permission_denied") -> {
                    val code = when {
                        combined.contains("401") -> 401
                        combined.contains("403") -> 403
                        combined.contains("400") -> 400
                        else -> null
                    }
                    AiDiagnostic.configOrAuthFailure(
                        details = "Firebase AI Logic authorization or project API configuration failed: ${safeMsg.ifBlank { "Check Firebase AI Logic & SHA config" }}",
                        statusCode = code
                    )
                }
                combined.contains("403") || combined.contains("forbidden") -> {
                    AiDiagnostic.appCheckFailure(
                        "Firebase rejected request due to App Check verification or project restrictions (HTTP 403): ${safeMsg.ifBlank { "Access forbidden" }}"
                    )
                }
                combined.contains("404") || combined.contains("not found") ||
                combined.contains("invalidmodel") || combined.contains("model not found") ||
                combined.contains("is not supported for generatecontent") -> {
                    AiDiagnostic.modelUnavailable(
                        model = DEFAULT_MODEL,
                        details = "Model $DEFAULT_MODEL / $FALLBACK_MODEL not found or not deployed on Firebase backend (HTTP 404): $safeMsg",
                        statusCode = 404
                    )
                }
                combined.contains("400") || combined.contains("invalid_argument") || combined.contains("bad request") -> {
                    AiDiagnostic.configOrAuthFailure(
                        details = "Firebase AI Logic rejected request payload or configuration (HTTP 400): ${safeMsg.ifBlank { "Bad request" }}",
                        statusCode = 400
                    )
                }
                combined.contains("503") || combined.contains("502") || combined.contains("500") ||
                combined.contains("504") || combined.contains("service unavailable") ||
                combined.contains("serverexception") || combined.contains("backend error") ||
                combined.contains("internal error") || combined.contains("overloaded") -> {
                    val code = when {
                        combined.contains("503") -> 503
                        combined.contains("502") -> 502
                        combined.contains("504") -> 504
                        combined.contains("500") -> 500
                        else -> 503
                    }
                    AiDiagnostic.serviceUnavailable(
                        model = DEFAULT_MODEL,
                        details = "Temporary Firebase AI backend error (HTTP $code): ${safeMsg.ifBlank { "Service unavailable" }}",
                        statusCode = code
                    )
                }
                combined.contains("empty") || combined.contains("no candidates") -> {
                    AiDiagnostic.emptyResponse(DEFAULT_MODEL)
                }
                else -> {
                    AiDiagnostic.unknownFailure(
                        model = DEFAULT_MODEL,
                        details = safeMsg.ifBlank { "Unexpected Firebase AI Logic exception" }
                    )
                }
            }
        }

        /**
         * Identifies transient server/timeout hiccups suitable for a single bounded backoff retry.
         * Never retries App Check 403, Auth 401, Bad Request 400, Quota 429, or Cancellation.
         */
        fun isTransientRetryableException(ex: Throwable?): Boolean {
            if (ex == null || ex is kotlinx.coroutines.CancellationException) {
                return ex is TimeoutCancellationException
            }
            if (ex is SocketTimeoutException) return true
            val msg = "${ex.message.orEmpty()} ${ex.cause?.message.orEmpty()}".lowercase()
            if (msg.contains("403") || msg.contains("401") || msg.contains("400") ||
                msg.contains("404") || msg.contains("429") || msg.contains("app check") ||
                msg.contains("quota") || msg.contains("permission_denied") ||
                msg.contains("billing")
            ) {
                return false
            }
            return msg.contains("503") || msg.contains("502") || msg.contains("500") ||
                msg.contains("unavailable") || msg.contains("temporarily") ||
                msg.contains("internal error") || msg.contains("timed out") ||
                (ex is IOException && ex !is UnknownHostException)
        }
    }

    /**
     * Checks if Firebase AI Logic is configured and initialized.
     * Firebase AI Logic authenticates using Firebase App Check and service credentials,
     * without embedding private API keys inside the Android application binary.
     */
    fun isConfigured(ctx: Context? = context): Boolean {
        return try {
            if (ctx != null) {
                FirebaseApp.getApps(ctx).isNotEmpty()
            } else {
                FirebaseApp.getApps(FirebaseApp.getInstance().applicationContext).isNotEmpty()
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Inspects Firebase runtime setup on demand without misreporting untested initialization as live-verified AI.
     */
    fun getDetailedStatus(ctx: Context? = context): AiDiagnostic {
        if (!isConfigured(ctx)) {
            val hasRes = if (ctx != null) {
                val resId = ctx.resources.getIdentifier("google_app_id", "string", ctx.packageName)
                resId != 0
            } else false

            return if (!hasRes) {
                AiDiagnostic.firebaseNotInitialized(
                    "google-services.json was missing or not processed during APK build. The required google_app_id resource is absent."
                )
            } else {
                AiDiagnostic.firebaseNotInitialized(
                    "FirebaseApp has not been initialized in this process."
                )
            }
        }

        if (!isNetworkAvailable(ctx)) {
            return AiDiagnostic.networkFailure("Device network is currently offline.")
        }

        val appCheck = com.example.util.AppCheckStatusTracker.latestStatus
        if (appCheck.providerName == "RELEASE_MISSING_SITE_KEY" || appCheck.providerName == "INIT_ERROR") {
            return AiDiagnostic.appCheckFailure(
                "App Check provider reported ${appCheck.providerName}."
            )
        }

        val last = lastRuntimeDiagnostic
        if (last != null) {
            return last
        }

        val app = try { FirebaseApp.getInstance() } catch (_: Exception) { null }
        val projectId = app?.options?.projectId ?: "unknown"
        return AiDiagnostic(
            code = AiDiagnosticCode.OFFLINE_LOCAL_MODE,
            summary = "Firebase Ready (Awaiting Live AI Check)",
            technicalDetails = "Firebase project $projectId initialized (App Check: ${appCheck.providerName}). No live Gemini call has verified connectivity yet.",
            actionableGuidance = "Send a message or tap Retry to test live Gemini connectivity.",
            isLiveGemini = false
        )
    }

    /**
     * Backwards-compatible check. Returns true when the secure Firebase AI service is ready.
     */
    fun hasValidApiKey(): Boolean {
        return isConfigured(context)
    }

    /**
     * Generates content with a full Phase 18 ModelGenerationProfile, extracting UsageMetadata,
     * applying selective transient backoff retries, and preserving subclass fakes cleanly.
     */
    open suspend fun generateContentWithProfile(
        context: Context? = this.context,
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        profile: ModelGenerationProfile
    ): GeminiDiagnosticResult {
        if (this::class.java != GeminiApiService::class.java) {
            return generateContentWithDiagnostics(
                context = context,
                systemInstruction = systemInstruction,
                conversationHistory = conversationHistory,
                userMessage = userMessage,
                enableSearch = profile.enableSearch
            )
        }
        return executeProfileRequest(
            context = context,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            userMessage = userMessage,
            profile = profile
        )
    }

    /**
     * Progressive streaming wrapper around Firebase AI Logic `generateContentStream`.
     * Preserves test subclasses and automatically falls back to unary `executeProfileRequest`
     * on non-fatal streaming incompatibilities or when search fallback is needed.
     */
    open fun generateContentStreamWithProfile(
        context: Context? = this.context,
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        profile: ModelGenerationProfile
    ): Flow<GeminiStreamUpdate> = flow<GeminiStreamUpdate> {
        if (this::class.java != GeminiApiService::class.java) {
            val res = generateContentWithProfile(
                context = context,
                systemInstruction = systemInstruction,
                conversationHistory = conversationHistory,
                userMessage = userMessage,
                profile = profile
            )
            emit(GeminiStreamUpdate.Completed(res))
            return@flow
        }

        val startedMs = System.currentTimeMillis()
        if (!isConfigured(context)) {
            val diag = classifyException(null, null, isConfigured = false)
            lastRuntimeDiagnostic = diag
            emit(
                GeminiStreamUpdate.Completed(
                    GeminiDiagnosticResult(
                        isSuccess = false,
                        text = null,
                        diagnostic = diag,
                        modelUsed = profile.modelName
                    )
                )
            )
            return@flow
        }

        if (!isNetworkAvailable(context)) {
            val diag = AiDiagnostic.networkFailure("No active network connection detected. Engaging local knowledge engine immediately.")
            lastRuntimeDiagnostic = diag
            emit(
                GeminiStreamUpdate.Completed(
                    GeminiDiagnosticResult(
                        isSuccess = false,
                        text = null,
                        diagnostic = diag,
                        modelUsed = profile.modelName
                    )
                )
            )
            return@flow
        }

        val normalizedTurns = normalizeConversationContents(conversationHistory, userMessage)
        val contents = normalizedTurns.map { (role, text) ->
            content(role) { text(text) }
        }

        val primaryModel = profile.modelName
        val accumulated = StringBuilder()
        var lastResponse: GenerateContentResponse? = null
        var streamingError: Throwable? = null
        var firstChunkAtMs = 0L

        val effectivePrimaryThinking = profile.thinkingLevel
            ?: ModelConfigRegistry.recommendedThinkingLevelFor(primaryModel)
        val streamTimeoutMs = profile.timeoutMs.coerceIn(10_000L, 40_000L)

        try {
            val model = Firebase.ai.generativeModel(
                modelName = primaryModel,
                systemInstruction = if (systemInstruction.isNotBlank()) {
                    content { text(systemInstruction) }
                } else null,
                generationConfig = generationConfig {
                    this.temperature = profile.temperature
                    this.topP = profile.topP
                    this.maxOutputTokens = profile.maxOutputTokens
                    if (effectivePrimaryThinking != null) {
                        this.thinkingConfig = thinkingConfig {
                            this.thinkingLevel = effectivePrimaryThinking
                            this.includeThoughts = false
                        }
                    }
                },
                tools = if (profile.enableSearch) listOf(Tool.googleSearch()) else null
            )

            withTimeout(streamTimeoutMs) {
                model.generateContentStream(contents).collect { chunk ->
                    lastResponse = chunk
                    val delta = chunk.text.orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        val visiblePartial = accumulated.toString()
                            .replace(Regex("""\[MEMORY:[^\]]*\]?$""", RegexOption.IGNORE_CASE), "")
                            .trimEnd()
                        if (visiblePartial.isNotEmpty()) {
                            if (firstChunkAtMs == 0L) {
                                firstChunkAtMs = System.currentTimeMillis()
                            }
                            emit(
                                GeminiStreamUpdate.Partial(
                                    accumulatedText = visiblePartial,
                                    deltaText = delta,
                                    modelUsed = primaryModel
                                )
                            )
                        }
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            if (ce is TimeoutCancellationException) {
                streamingError = ce
            } else {
                throw ce
            }
        } catch (e: Exception) {
            streamingError = e
        }

        val fullText = accumulated.toString()
        val lastChunk = lastResponse
        if (streamingError == null && fullText.isNotBlank() && lastChunk != null) {
            val parsedFinal = parseGenerateContentResponse(lastChunk, primaryModel)
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val ttft = if (firstChunkAtMs > 0L) (firstChunkAtMs - startedMs).coerceAtLeast(1L) else latency
            val liveDiag = AiDiagnostic.liveSuccess(primaryModel)
            lastRuntimeDiagnostic = liveDiag
            val sources = parsedFinal?.sources.orEmpty()
            val usage = parsedFinal?.usageMetrics?.copy(
                latencyMs = latency,
                timeToFirstTokenMs = ttft,
                modelUsed = primaryModel
            ) ?: AiUsageMetrics(
                modelUsed = primaryModel,
                latencyMs = latency,
                timeToFirstTokenMs = ttft,
                isEstimated = true
            )
            emit(
                GeminiStreamUpdate.Completed(
                    GeminiDiagnosticResult(
                        isSuccess = true,
                        text = fullText,
                        diagnostic = liveDiag,
                        modelUsed = primaryModel,
                        sources = sources,
                        isGrounded = sources.isNotEmpty(),
                        usageMetrics = usage,
                        latencyMs = latency,
                        searchAttempted = profile.enableSearch,
                        searchToolSucceeded = profile.enableSearch && (parsedFinal?.isGrounded == true || parsedFinal?.searchQueries?.isNotEmpty() == true),
                        rejectedSourceCount = parsedFinal?.rejectedSourceCount ?: 0,
                        groundedClaimCount = parsedFinal?.groundedClaimCount ?: 0,
                        timeToFirstTokenMs = ttft
                    )
                )
            )
            return@flow
        }

        // If streaming failed on clear App Check 403 / Auth 401/403 / Quota 429 / Network error, surface immediately without redundant calls
        val streamDiag = streamingError?.let { classifyException(it, null, isConfigured = true) }
        val isNonTransientAuthConfig = streamDiag?.code == AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE &&
            streamDiag.httpStatusCode in setOf(401, 403)
        if (streamDiag != null && (
                streamDiag.code in setOf(
                    AiDiagnosticCode.APP_CHECK_FAILURE,
                    AiDiagnosticCode.QUOTA_EXCEEDED,
                    AiDiagnosticCode.NETWORK_FAILURE
                ) || isNonTransientAuthConfig
            )
        ) {
            lastRuntimeDiagnostic = streamDiag
            emit(
                GeminiStreamUpdate.Completed(
                    GeminiDiagnosticResult(
                        isSuccess = false,
                        text = null,
                        diagnostic = streamDiag,
                        modelUsed = primaryModel,
                        latencyMs = System.currentTimeMillis() - startedMs,
                        searchAttempted = profile.enableSearch,
                        searchToolSucceeded = false
                    )
                )
            )
            return@flow
        }

        // Fall back to full unary failover/unsearched/fallback-model pipeline
        val fallbackResult = executeProfileRequest(
            context = context,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            userMessage = userMessage,
            profile = profile
        )
        emit(GeminiStreamUpdate.Completed(fallbackResult))
    }.flowOn(Dispatchers.IO)

    /**
     * Explicit lightweight connectivity probe for Safe Diagnostics UI verification.
     * Never misreports success on failure; updates [lastRuntimeDiagnostic].
     */
    open suspend fun runLiveConnectivityProbe(context: Context? = this.context): GeminiDiagnosticResult {
        if (context != null && isConfigured(context) && isNetworkAvailable(context)) {
            try {
                com.example.util.probeAppCheckTokenStatus(context)
            } catch (_: Exception) {
                // Keep probe resilient if FirebaseAppCheck is unavailable in unit-test environments.
            }
        }
        val probeProfile = ModelGenerationProfile(
            modelName = FALLBACK_MODEL,
            fallbackModelName = DEFAULT_MODEL,
            tierUsed = ModelTier.FAST_LITE,
            temperature = 0.0f,
            topP = 0.9f,
            maxOutputTokens = 256,
            thinkingLevel = ModelConfigRegistry.recommendedThinkingLevelFor(FALLBACK_MODEL),
            enableSearch = false,
            timeoutMs = 20_000L
        )
        return generateContentWithProfile(
            context = context,
            systemInstruction = "Connectivity test only. Reply with the single word READY.",
            conversationHistory = emptyList(),
            userMessage = "Connectivity probe: reply READY.",
            profile = probeProfile
        )
    }

    /**
     * Generates content with diagnostics, returning both output and safe diagnostic metadata.
     */
    open suspend fun generateContentWithDiagnostics(
        context: Context? = this.context,
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        enableSearch: Boolean = false
    ): GeminiDiagnosticResult {
        val defaultProfile = ModelGenerationProfile(
            modelName = DEFAULT_MODEL,
            fallbackModelName = FALLBACK_MODEL,
            tierUsed = ModelTier.BALANCED_FLASH,
            temperature = if (enableSearch) 0.3f else 0.75f,
            topP = 0.95f,
            maxOutputTokens = 1600,
            thinkingLevel = ModelConfigRegistry.recommendedThinkingLevelFor(DEFAULT_MODEL),
            enableSearch = enableSearch,
            timeoutMs = 35_000L
        )
        return executeProfileRequest(
            context = context,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            userMessage = userMessage,
            profile = defaultProfile
        )
    }

    private suspend fun executeProfileRequest(
        context: Context?,
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        profile: ModelGenerationProfile
    ): GeminiDiagnosticResult {
        return withContext(Dispatchers.IO) {
            val startedMs = System.currentTimeMillis()
            if (!isConfigured(context)) {
                val diag = classifyException(null, null, isConfigured = false)
                lastRuntimeDiagnostic = diag
                return@withContext GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = diag,
                    modelUsed = profile.modelName
                )
            }

            if (!isNetworkAvailable(context)) {
                val diag = AiDiagnostic.networkFailure("No active network connection detected. Engaging local knowledge engine immediately.")
                lastRuntimeDiagnostic = diag
                return@withContext GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = diag,
                    modelUsed = profile.modelName
                )
            }

            val normalizedTurns = normalizeConversationContents(conversationHistory, userMessage)
            val contents = normalizedTurns.map { (role, text) ->
                content(role) { text(text) }
            }

            val primaryModel = profile.modelName
            val fallbackModel = profile.fallbackModelName
            val enableSearch = profile.enableSearch
            val effectivePrimaryThinking = profile.thinkingLevel
                ?: ModelConfigRegistry.recommendedThinkingLevelFor(primaryModel)
            val effectiveFallbackThinking = ModelConfigRegistry.recommendedThinkingLevelFor(fallbackModel)
            val primaryTimeoutMs = profile.timeoutMs.coerceIn(10_000L, 40_000L)
            val fallbackTimeoutMs = minOf(profile.timeoutMs, 30_000L).coerceAtLeast(10_000L)

            // 1. Try Primary Model (with single jittered retry for transient server/timeout errors)
            var primaryResult = invokeModelWithTimeout(
                modelName = primaryModel,
                systemInstruction = systemInstruction,
                enableSearch = enableSearch,
                contents = contents,
                temperature = profile.temperature,
                topP = profile.topP,
                maxOutputTokens = profile.maxOutputTokens,
                thinkingLevel = effectivePrimaryThinking,
                timeoutMs = primaryTimeoutMs
            )

            // Only strip thinkingConfig if the server explicitly reports thinkingConfig is unsupported
            val firstEx = primaryResult.exceptionOrNull()
            if (primaryResult.isFailure && effectivePrimaryThinking != null &&
                firstEx?.message.orEmpty().lowercase().let { it.contains("thinking") }
            ) {
                primaryResult = invokeModelWithTimeout(
                    modelName = primaryModel,
                    systemInstruction = systemInstruction,
                    enableSearch = enableSearch,
                    contents = contents,
                    temperature = profile.temperature,
                    topP = profile.topP,
                    maxOutputTokens = profile.maxOutputTokens,
                    thinkingLevel = null,
                    timeoutMs = primaryTimeoutMs
                )
            } else if (primaryResult.isFailure && isTransientRetryableException(firstEx)) {
                delay(450L)
                primaryResult = invokeModelWithTimeout(
                    modelName = primaryModel,
                    systemInstruction = systemInstruction,
                    enableSearch = enableSearch,
                    contents = contents,
                    temperature = profile.temperature,
                    topP = profile.topP,
                    maxOutputTokens = profile.maxOutputTokens,
                    thinkingLevel = effectivePrimaryThinking,
                    timeoutMs = primaryTimeoutMs
                )
            }

            if (primaryResult.isSuccess) {
                val out = primaryResult.getOrNull()
                if (out != null && out.text.isNotBlank()) {
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val liveDiag = AiDiagnostic.liveSuccess(primaryModel)
                    lastRuntimeDiagnostic = liveDiag
                    return@withContext GeminiDiagnosticResult(
                        isSuccess = true,
                        text = out.text,
                        diagnostic = liveDiag,
                        modelUsed = primaryModel,
                        sources = out.sources,
                        isGrounded = out.isGrounded,
                        usageMetrics = out.usageMetrics.copy(
                            latencyMs = latency,
                            timeToFirstTokenMs = latency,
                            modelUsed = primaryModel
                        ),
                        latencyMs = latency,
                        searchAttempted = enableSearch,
                        searchToolSucceeded = enableSearch,
                        rejectedSourceCount = out.rejectedSourceCount,
                        groundedClaimCount = out.groundedClaimCount,
                        timeToFirstTokenMs = latency
                    )
                }
            }

            val primaryEx = primaryResult.exceptionOrNull()
            val primaryDiag = classifyException(primaryEx, null, isConfigured = true)
            val safePrimaryMsg = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(primaryEx?.message.orEmpty())
            Log.w(TAG, "Primary model ($primaryModel, search=$enableSearch) failed [${primaryDiag.code}]: $safePrimaryMsg")

            // Do not hammer endpoints or mask clear project/auth/network/quota failures
            val isNonTransientAuthConfig = primaryDiag.code == AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE &&
                primaryDiag.httpStatusCode in setOf(401, 403)
            if (primaryDiag.code in setOf(
                    AiDiagnosticCode.APP_CHECK_FAILURE,
                    AiDiagnosticCode.QUOTA_EXCEEDED,
                    AiDiagnosticCode.NETWORK_FAILURE
                ) || isNonTransientAuthConfig
            ) {
                val enrichedDiag = if (primaryDiag.code == AiDiagnosticCode.APP_CHECK_FAILURE) {
                    val ac = com.example.util.AppCheckStatusTracker.latestStatus
                    val ctxMeta = " [provider=${ac.providerName}, source=${ac.tokenSource}, tokenState=${ac.tokenAcquisitionState}, err=${ac.tokenAcquisitionError}, project=${ac.firebaseProjectId}]"
                    primaryDiag.copy(technicalDetails = primaryDiag.technicalDetails + ctxMeta)
                } else {
                    primaryDiag
                }
                lastRuntimeDiagnostic = enrichedDiag
                return@withContext GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = enrichedDiag,
                    modelUsed = primaryModel,
                    latencyMs = System.currentTimeMillis() - startedMs,
                    searchAttempted = enableSearch,
                    searchToolSucceeded = false
                )
            }

            // If search grounding failed (e.g., unsupported tool on project/model), retry primary without search
            var secondaryEx: Throwable? = null
            if (enableSearch) {
                val primaryUnsearched = invokeModelWithTimeout(
                    modelName = primaryModel,
                    systemInstruction = systemInstruction,
                    enableSearch = false,
                    contents = contents,
                    temperature = profile.temperature,
                    topP = profile.topP,
                    maxOutputTokens = profile.maxOutputTokens,
                    thinkingLevel = effectivePrimaryThinking,
                    timeoutMs = primaryTimeoutMs
                )
                if (primaryUnsearched.isSuccess) {
                    val out = primaryUnsearched.getOrNull()
                    if (out != null && out.text.isNotBlank()) {
                        val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                        val liveDiag = AiDiagnostic.liveSuccess(primaryModel)
                        lastRuntimeDiagnostic = liveDiag
                        return@withContext GeminiDiagnosticResult(
                            isSuccess = true,
                            text = out.text,
                            diagnostic = liveDiag,
                            modelUsed = primaryModel,
                            sources = emptyList(),
                            isGrounded = false,
                            usageMetrics = out.usageMetrics.copy(latencyMs = latency, modelUsed = primaryModel),
                            latencyMs = latency,
                            searchAttempted = true,
                            searchToolSucceeded = false
                        )
                    }
                } else {
                    secondaryEx = primaryUnsearched.exceptionOrNull()
                }
            }

            // 2. Try Fallback Model (e.g. gemini-3.5-flash-lite or gemini-3.8-flash) with explicit supported thinkingLevel
            val fallbackResult = invokeModelWithTimeout(
                modelName = fallbackModel,
                systemInstruction = systemInstruction,
                enableSearch = enableSearch,
                contents = contents,
                temperature = profile.temperature,
                topP = profile.topP,
                maxOutputTokens = profile.maxOutputTokens,
                thinkingLevel = effectiveFallbackThinking,
                timeoutMs = fallbackTimeoutMs
            )
            if (fallbackResult.isSuccess) {
                val out = fallbackResult.getOrNull()
                if (out != null && out.text.isNotBlank()) {
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val liveDiag = AiDiagnostic.liveSuccess(fallbackModel)
                    lastRuntimeDiagnostic = liveDiag
                    return@withContext GeminiDiagnosticResult(
                        isSuccess = true,
                        text = out.text,
                        diagnostic = liveDiag,
                        modelUsed = fallbackModel,
                        sources = out.sources,
                        isGrounded = out.isGrounded,
                        usageMetrics = out.usageMetrics.copy(
                            latencyMs = latency,
                            timeToFirstTokenMs = latency,
                            modelUsed = fallbackModel
                        ),
                        latencyMs = latency,
                        searchAttempted = enableSearch,
                        searchToolSucceeded = enableSearch,
                        rejectedSourceCount = out.rejectedSourceCount,
                        groundedClaimCount = out.groundedClaimCount,
                        timeToFirstTokenMs = latency
                    )
                }
            }

            var fallbackEx = fallbackResult.exceptionOrNull()
            if (enableSearch && fallbackEx != null) {
                val fallbackUnsearched = invokeModelWithTimeout(
                    modelName = fallbackModel,
                    systemInstruction = systemInstruction,
                    enableSearch = false,
                    contents = contents,
                    temperature = profile.temperature,
                    topP = profile.topP,
                    maxOutputTokens = profile.maxOutputTokens,
                    thinkingLevel = effectiveFallbackThinking,
                    timeoutMs = fallbackTimeoutMs
                )
                if (fallbackUnsearched.isSuccess) {
                    val out = fallbackUnsearched.getOrNull()
                    if (out != null && out.text.isNotBlank()) {
                        val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                        val liveDiag = AiDiagnostic.liveSuccess(fallbackModel)
                        lastRuntimeDiagnostic = liveDiag
                        return@withContext GeminiDiagnosticResult(
                            isSuccess = true,
                            text = out.text,
                            diagnostic = liveDiag,
                            modelUsed = fallbackModel,
                            sources = emptyList(),
                            isGrounded = false,
                            usageMetrics = out.usageMetrics.copy(latencyMs = latency, modelUsed = fallbackModel),
                            latencyMs = latency,
                            searchAttempted = true,
                            searchToolSucceeded = false
                        )
                    }
                } else {
                    fallbackEx = fallbackUnsearched.exceptionOrNull()
                }
            }

            val finalEx = fallbackEx ?: secondaryEx ?: primaryEx
            val safeFinalMsg = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(finalEx?.message.orEmpty())
            Log.e(TAG, "Firebase AI generation failed on models ($primaryModel -> $fallbackModel): ${finalEx?.javaClass?.simpleName}: $safeFinalMsg")

            val diag = classifyException(primaryEx, fallbackEx ?: secondaryEx, isConfigured = true)
            lastRuntimeDiagnostic = diag
            GeminiDiagnosticResult(
                isSuccess = false,
                text = null,
                diagnostic = diag,
                modelUsed = primaryModel,
                latencyMs = System.currentTimeMillis() - startedMs,
                searchAttempted = enableSearch,
                searchToolSucceeded = false
            )
        }
    }

    suspend fun generateContentWithDiagnostics(
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        enableSearch: Boolean = false
    ): GeminiDiagnosticResult = generateContentWithDiagnostics(
        context = this.context,
        systemInstruction = systemInstruction,
        conversationHistory = conversationHistory,
        userMessage = userMessage,
        enableSearch = enableSearch
    )

    /**
     * Standard generateContent returning a Result.
     */
    suspend fun generateContent(
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        enableSearch: Boolean = false
    ): Result<GeminiOutput> {
        val result = generateContentWithDiagnostics(
            context = this.context,
            systemInstruction = systemInstruction,
            conversationHistory = conversationHistory,
            userMessage = userMessage,
            enableSearch = enableSearch
        )
        return if (result.isSuccess && !result.text.isNullOrBlank()) {
            Result.success(
                GeminiOutput(
                    text = result.text,
                    sources = result.sources,
                    isGrounded = result.isGrounded,
                    modelUsed = result.modelUsed,
                    usageMetrics = result.usageMetrics
                )
            )
        } else {
            Result.failure(Exception("${result.diagnostic.summary}: ${result.diagnostic.technicalDetails}"))
        }
    }

    private suspend fun invokeModelWithTimeout(
        modelName: String,
        systemInstruction: String,
        enableSearch: Boolean,
        contents: List<Content>,
        temperature: Float = if (enableSearch) 0.3f else 0.75f,
        topP: Float = 0.95f,
        maxOutputTokens: Int = 1600,
        thinkingLevel: ThinkingLevel? = null,
        timeoutMs: Long = 60_000L
    ): Result<GeminiOutput> {
        return try {
            val model = Firebase.ai.generativeModel(
                modelName = modelName,
                systemInstruction = if (systemInstruction.isNotBlank()) {
                    content { text(systemInstruction) }
                } else null,
                generationConfig = generationConfig {
                    this.temperature = temperature
                    this.topP = topP
                    this.maxOutputTokens = maxOutputTokens
                    if (thinkingLevel != null) {
                        this.thinkingConfig = thinkingConfig {
                            this.thinkingLevel = thinkingLevel
                            this.includeThoughts = false
                        }
                    }
                },
                tools = if (enableSearch) listOf(Tool.googleSearch()) else null
            )

            val response: GenerateContentResponse = withTimeout(timeoutMs) {
                model.generateContent(contents)
            }

            val parsedOutput = parseGenerateContentResponse(response, modelName)
            if (parsedOutput != null && parsedOutput.text.isNotBlank()) {
                Result.success(parsedOutput)
            } else {
                Result.failure(Exception("Model $modelName returned an empty response"))
            }
        } catch (tce: TimeoutCancellationException) {
            Result.failure(tce)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseGenerateContentResponse(response: GenerateContentResponse, modelName: String = DEFAULT_MODEL): GeminiOutput? {
        val replyText = response.text.orEmpty()
        val candidate = response.candidates.firstOrNull() ?: return null

        val extraction = extractDetailedGroundingMetadata(candidate)
        val usage = response.usageMetadata
        val usageMetrics = if (usage != null) {
            AiUsageMetrics(
                promptTokens = usage.promptTokenCount,
                candidateTokens = usage.candidatesTokenCount ?: 0,
                thoughtsTokens = usage.thoughtsTokenCount,
                cachedTokens = usage.cachedContentTokenCount,
                totalTokens = usage.totalTokenCount,
                modelUsed = response.modelVersion?.takeIf { it.isNotBlank() } ?: modelName,
                isEstimated = false
            )
        } else {
            AiUsageMetrics(modelUsed = modelName, isEstimated = true)
        }

        return GeminiOutput(
            text = replyText,
            sources = extraction.sources,
            searchQueries = extraction.searchQueries,
            isGrounded = extraction.sources.isNotEmpty(),
            modelUsed = modelName,
            usageMetrics = usageMetrics,
            rejectedSourceCount = extraction.rejectedCount,
            groundedClaimCount = extraction.groundedClaimCount
        )
    }

    data class GroundingExtractionResult(
        val sources: List<ResearchSource>,
        val searchQueries: List<String>,
        val rejectedCount: Int = 0,
        val groundedClaimCount: Int = 0
    )

    fun extractGroundingMetadata(candidate: Candidate): Pair<List<ResearchSource>, List<String>> {
        val result = extractDetailedGroundingMetadata(candidate)
        return result.sources to result.searchQueries
    }

    fun extractDetailedGroundingMetadata(candidate: Candidate): GroundingExtractionResult {
        val groundingMetadata = candidate.groundingMetadata ?: return GroundingExtractionResult(emptyList(), emptyList())
        val rawSources = mutableListOf<ResearchSource>()
        val searchQueries = mutableListOf<String>()

        groundingMetadata.webSearchQueries?.forEach { q ->
            if (q.isNotBlank()) searchQueries.add(q)
        }

        val claimsByChunkIndex = mutableMapOf<Int, MutableList<String>>()
        var supportCount = 0
        groundingMetadata.groundingSupports?.forEach { support ->
            val segText = support.segment?.text?.trim().orEmpty()
            val indices = support.groundingChunkIndices.orEmpty()
            if (segText.isNotBlank() && indices.isNotEmpty()) {
                supportCount++
                indices.forEach { idx ->
                    claimsByChunkIndex.getOrPut(idx) { mutableListOf() }.add(segText)
                }
            }
        }

        groundingMetadata.groundingChunks?.forEachIndexed { idx, chunk ->
            val web = chunk.web
            if (web != null) {
                val uri = web.uri?.trim().orEmpty()
                val title = web.title?.trim().orEmpty()
                val domain = web.domain?.trim().orEmpty().ifBlank { ResearchSource.extractDomain(uri) }
                val claims = claimsByChunkIndex[idx]?.distinct()?.take(3).orEmpty()
                if (uri.isNotBlank()) {
                    rawSources.add(
                        ResearchSource(
                            title = title.ifBlank { domain.ifBlank { "Web Source" } },
                            url = uri,
                            snippet = claims.firstOrNull().orEmpty(),
                            domain = domain,
                            supportedClaims = claims
                        )
                    )
                }
            }
        }

        val filtered = SourceEvaluationEngine.validateAndFilterSources(rawSources, rejectPlaceholders = true)
        return GroundingExtractionResult(
            sources = filtered.validSources,
            searchQueries = searchQueries,
            rejectedCount = filtered.rejectedUrls.size,
            groundedClaimCount = supportCount
        )
    }

    fun parseCandidateResponse(jsonResponse: JSONObject, modelName: String = DEFAULT_MODEL): GeminiOutput? {
        val candidates = jsonResponse.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null

        val candidate = candidates.getJSONObject(0)
        val content = candidate.optJSONObject("content")
        val parts = content?.optJSONArray("parts")
        val replyText = if (parts != null && parts.length() > 0) {
            parts.getJSONObject(0).optString("text", "")
        } else ""

        val groundingMetadata = candidate.optJSONObject("groundingMetadata")
        val rawSources = mutableListOf<ResearchSource>()
        val searchQueries = mutableListOf<String>()
        var supportCount = 0

        if (groundingMetadata != null) {
            val queriesJson = groundingMetadata.optJSONArray("webSearchQueries")
            if (queriesJson != null) {
                for (i in 0 until queriesJson.length()) {
                    val q = queriesJson.optString(i)
                    if (q.isNotBlank()) searchQueries.add(q)
                }
            }

            val claimsByChunkIndex = mutableMapOf<Int, MutableList<String>>()
            val supportsJson = groundingMetadata.optJSONArray("groundingSupports")
            if (supportsJson != null) {
                for (i in 0 until supportsJson.length()) {
                    val sup = supportsJson.optJSONObject(i) ?: continue
                    val segText = sup.optJSONObject("segment")?.optString("text", "")?.trim().orEmpty()
                    val indices = sup.optJSONArray("groundingChunkIndices")
                    if (segText.isNotBlank() && indices != null && indices.length() > 0) {
                        supportCount++
                        for (j in 0 until indices.length()) {
                            val idx = indices.optInt(j, -1)
                            if (idx >= 0) {
                                claimsByChunkIndex.getOrPut(idx) { mutableListOf() }.add(segText)
                            }
                        }
                    }
                }
            }

            val chunksJson = groundingMetadata.optJSONArray("groundingChunks")
            if (chunksJson != null) {
                for (i in 0 until chunksJson.length()) {
                    val chunk = chunksJson.getJSONObject(i)
                    val web = chunk.optJSONObject("web")
                    if (web != null) {
                        val uri = web.optString("uri", "").trim()
                        val title = web.optString("title", "").trim()
                        val pubDate = web.optString("publicationDate", "").takeIf { it.isNotBlank() }
                        val domain = web.optString("domain", "").trim().ifBlank { ResearchSource.extractDomain(uri) }
                        val claims = claimsByChunkIndex[i]?.distinct()?.take(3).orEmpty()
                        val snippet = web.optString("snippet", "").trim().ifBlank { claims.firstOrNull().orEmpty() }
                        if (uri.isNotBlank()) {
                            rawSources.add(
                                ResearchSource(
                                    title = title.ifBlank { domain.ifBlank { "Web Source" } },
                                    url = uri,
                                    snippet = snippet,
                                    domain = domain,
                                    publicationDate = pubDate,
                                    supportedClaims = claims
                                )
                            )
                        }
                    }
                }
            }
        }

        val filtered = SourceEvaluationEngine.validateAndFilterSources(rawSources, rejectPlaceholders = true)
        return GeminiOutput(
            text = replyText,
            sources = filtered.validSources,
            searchQueries = searchQueries,
            isGrounded = filtered.validSources.isNotEmpty(),
            modelUsed = modelName,
            rejectedSourceCount = filtered.rejectedUrls.size,
            groundedClaimCount = supportCount
        )
    }
}
