package com.example.domain.ai

import android.content.Context
import android.util.Log
import com.example.domain.research.ResearchSource
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Candidate
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class GeminiOutput(
    val text: String,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val isGrounded: Boolean = false,
    val modelUsed: String = GeminiApiService.DEFAULT_MODEL
)

data class GeminiDiagnosticResult(
    val isSuccess: Boolean,
    val text: String?,
    val diagnostic: AiDiagnostic,
    val modelUsed: String = GeminiApiService.DEFAULT_MODEL,
    val sources: List<ResearchSource> = emptyList(),
    val isGrounded: Boolean = false
)

class GeminiApiService(private val context: Context? = null) {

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
            val causeMsg = ex?.cause?.message.orEmpty()
            val combined = "$rawMsg $causeMsg ${ex?.javaClass?.name}".lowercase()

            return when {
                ex is TimeoutCancellationException || combined.contains("timed out") || combined.contains("timeout") -> {
                    AiDiagnostic.requestTimeout("AI generation exceeded the 60-second execution window: ${safeMsg.ifBlank { "Timeout" }}")
                }
                ex is UnknownHostException || ex is ConnectException || ex is SocketTimeoutException ||
                combined.contains("unable to resolve host") || combined.contains("network error") ||
                combined.contains("connection refused") -> {
                    AiDiagnostic.networkFailure("Device could not reach Firebase AI endpoints: ${safeMsg.ifBlank { "Network unreachable" }}")
                }
                combined.contains("appcheck") || combined.contains("app check") ||
                combined.contains("403") || combined.contains("forbidden") ||
                combined.contains("permission_denied") || combined.contains("unauthenticated") -> {
                    AiDiagnostic.appCheckFailure("Firebase rejected request due to App Check or permission restrictions (HTTP 403 / AppCheck token invalid).")
                }
                combined.contains("429") || combined.contains("resource has been exhausted") || combined.contains("quota") || combined.contains("rate limit") -> {
                    AiDiagnostic.quotaExceeded("Quota or rate limits exceeded on Firebase project (HTTP 429): $safeMsg")
                }
                combined.contains("404") || combined.contains("not found") ||
                combined.contains("invalidmodel") || combined.contains("model not found") -> {
                    AiDiagnostic.modelUnavailable(
                        model = DEFAULT_MODEL,
                        details = "Model $DEFAULT_MODEL / $FALLBACK_MODEL not found or not deployed on Firebase backend (HTTP 404): $safeMsg",
                        statusCode = 404
                    )
                }
                combined.contains("empty") -> {
                    AiDiagnostic.emptyResponse(DEFAULT_MODEL)
                }
                else -> {
                    AiDiagnostic(
                        code = AiDiagnosticCode.MODEL_UNAVAILABLE,
                        summary = "AI Logic Generation Error",
                        technicalDetails = safeMsg.ifBlank { "Unknown Firebase AI Logic exception" },
                        actionableGuidance = "Verify Firebase project status, billing, and App Check configuration.",
                        isLiveGemini = false,
                        modelAttempted = DEFAULT_MODEL
                    )
                }
            }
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
     * Inspects Firebase runtime setup on demand with context awareness.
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

        val app = try { FirebaseApp.getInstance() } catch (_: Exception) { null }
        val projectId = app?.options?.projectId ?: "unknown"

        return AiDiagnostic(
            code = AiDiagnosticCode.LIVE_SUCCESS,
            summary = "Firebase Core Initialized",
            technicalDetails = "Connected to Firebase project: $projectId (package: ${app?.options?.applicationId ?: "active"}).",
            actionableGuidance = "Firebase core is ready for AI Logic requests.",
            isLiveGemini = true
        )
    }

    /**
     * Backwards-compatible check. Returns true when the secure Firebase AI service is ready.
     */
    fun hasValidApiKey(): Boolean {
        return isConfigured(context)
    }

    /**
     * Generates content with diagnostics, returning both output and safe diagnostic metadata.
     */
    suspend fun generateContentWithDiagnostics(
        context: Context? = this.context,
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>,
        userMessage: String,
        enableSearch: Boolean = false
    ): GeminiDiagnosticResult {
        return withContext(Dispatchers.IO) {
            if (!isConfigured(context)) {
                val diag = classifyException(null, null, isConfigured = false)
                return@withContext GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = diag,
                    modelUsed = DEFAULT_MODEL
                )
            }

            if (!isNetworkAvailable(context)) {
                val diag = AiDiagnostic.networkFailure("No active network connection detected. Engaging local knowledge engine immediately.")
                return@withContext GeminiDiagnosticResult(
                    isSuccess = false,
                    text = null,
                    diagnostic = diag,
                    modelUsed = DEFAULT_MODEL
                )
            }

            val contents = mutableListOf<Content>()
            conversationHistory.takeLast(10).forEach { (sender, text) ->
                val role = if (sender == "user") "user" else "model"
                contents.add(content(role) { text(text) })
            }
            contents.add(content("user") { text(userMessage) })

            // 1. Try Primary Model: gemini-3.8-flash
            val primaryResult = invokeModelWithTimeout(DEFAULT_MODEL, systemInstruction, enableSearch, contents)
            if (primaryResult.isSuccess) {
                val out = primaryResult.getOrNull()
                if (out != null && out.text.isNotBlank()) {
                    return@withContext GeminiDiagnosticResult(
                        isSuccess = true,
                        text = out.text,
                        diagnostic = AiDiagnostic.liveSuccess(DEFAULT_MODEL),
                        modelUsed = DEFAULT_MODEL,
                        sources = out.sources,
                        isGrounded = out.isGrounded
                    )
                }
            }

            val primaryEx = primaryResult.exceptionOrNull()
            val safePrimaryMsg = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(primaryEx?.message.orEmpty())
            Log.w(TAG, "Primary model ($DEFAULT_MODEL) failed: $safePrimaryMsg. Retrying with $FALLBACK_MODEL...")

            // 2. Try Fallback Model: gemini-3.5-flash-lite
            val fallbackResult = invokeModelWithTimeout(FALLBACK_MODEL, systemInstruction, enableSearch, contents)
            if (fallbackResult.isSuccess) {
                val out = fallbackResult.getOrNull()
                if (out != null && out.text.isNotBlank()) {
                    return@withContext GeminiDiagnosticResult(
                        isSuccess = true,
                        text = out.text,
                        diagnostic = AiDiagnostic.liveSuccess(FALLBACK_MODEL),
                        modelUsed = FALLBACK_MODEL,
                        sources = out.sources,
                        isGrounded = out.isGrounded
                    )
                }
            }

            val fallbackEx = fallbackResult.exceptionOrNull()
            val finalEx = fallbackEx ?: primaryEx
            val safeFinalMsg = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(finalEx?.message.orEmpty())
            Log.e(TAG, "Firebase AI generation failed on both models ($DEFAULT_MODEL, $FALLBACK_MODEL): ${finalEx?.javaClass?.simpleName}: $safeFinalMsg")

            val diag = classifyException(primaryEx, fallbackEx, isConfigured = true)
            GeminiDiagnosticResult(
                isSuccess = false,
                text = null,
                diagnostic = diag,
                modelUsed = DEFAULT_MODEL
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
                    modelUsed = result.modelUsed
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
        contents: List<Content>
    ): Result<GeminiOutput> {
        return try {
            val model = Firebase.ai.generativeModel(
                modelName = modelName,
                systemInstruction = if (systemInstruction.isNotBlank()) {
                    content { text(systemInstruction) }
                } else null,
                generationConfig = generationConfig {
                    temperature = if (enableSearch) 0.3f else 0.8f
                    topP = 0.95f
                },
                tools = if (enableSearch) listOf(Tool.googleSearch()) else null
            )

            val response: GenerateContentResponse = withTimeout(60_000L) {
                model.generateContent(contents)
            }

            val parsedOutput = parseGenerateContentResponse(response, modelName)
            if (parsedOutput != null && parsedOutput.text.isNotBlank()) {
                Result.success(parsedOutput)
            } else {
                Result.failure(Exception("Model $modelName returned an empty response"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseGenerateContentResponse(response: GenerateContentResponse, modelName: String = DEFAULT_MODEL): GeminiOutput? {
        val replyText = response.text.orEmpty()
        val candidate = response.candidates.firstOrNull() ?: return null

        val (sources, searchQueries) = extractGroundingMetadata(candidate)

        return GeminiOutput(
            text = replyText,
            sources = sources,
            searchQueries = searchQueries,
            isGrounded = sources.isNotEmpty(),
            modelUsed = modelName
        )
    }

    fun extractGroundingMetadata(candidate: Candidate): Pair<List<ResearchSource>, List<String>> {
        val groundingMetadata = candidate.groundingMetadata ?: return emptyList<ResearchSource>() to emptyList()
        val sources = mutableListOf<ResearchSource>()
        val searchQueries = mutableListOf<String>()

        groundingMetadata.webSearchQueries?.forEach { q ->
            if (q.isNotBlank()) searchQueries.add(q)
        }

        val seenUrls = mutableSetOf<String>()
        groundingMetadata.groundingChunks?.forEach { chunk ->
            val web = chunk.web
            if (web != null) {
                val uri = web.uri?.trim().orEmpty()
                val title = web.title?.trim().orEmpty()
                val domain = web.domain?.trim().orEmpty().ifBlank { ResearchSource.extractDomain(uri) }
                if (uri.isNotBlank() && seenUrls.add(uri)) {
                    sources.add(
                        ResearchSource(
                            title = title.ifBlank { domain.ifBlank { "Web Source" } },
                            url = uri,
                            domain = domain
                        )
                    )
                }
            }
        }

        return sources to searchQueries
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
        val sources = mutableListOf<ResearchSource>()
        val searchQueries = mutableListOf<String>()

        if (groundingMetadata != null) {
            val queriesJson = groundingMetadata.optJSONArray("webSearchQueries")
            if (queriesJson != null) {
                for (i in 0 until queriesJson.length()) {
                    val q = queriesJson.optString(i)
                    if (q.isNotBlank()) searchQueries.add(q)
                }
            }

            val chunksJson = groundingMetadata.optJSONArray("groundingChunks")
            if (chunksJson != null) {
                val seenUrls = mutableSetOf<String>()
                for (i in 0 until chunksJson.length()) {
                    val chunk = chunksJson.getJSONObject(i)
                    val web = chunk.optJSONObject("web")
                    if (web != null) {
                        val uri = web.optString("uri", "").trim()
                        val title = web.optString("title", "").trim()
                        if (uri.isNotBlank() && seenUrls.add(uri)) {
                            sources.add(
                                ResearchSource(
                                    title = title.ifBlank { ResearchSource.extractDomain(uri).ifBlank { "Web Source" } },
                                    url = uri,
                                    domain = ResearchSource.extractDomain(uri)
                                )
                            )
                        }
                    }
                }
            }
        }

        return GeminiOutput(
            text = replyText,
            sources = sources,
            searchQueries = searchQueries,
            isGrounded = sources.isNotEmpty(),
            modelUsed = modelName
        )
    }
}
