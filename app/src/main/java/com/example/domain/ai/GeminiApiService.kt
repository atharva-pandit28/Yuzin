package com.example.domain.ai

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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class GeminiOutput(
    val text: String,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val isGrounded: Boolean = false
)

class GeminiApiService {

    companion object {
        private const val TAG = "GeminiApiService"
        const val DEFAULT_MODEL = "gemini-3.8-flash"
        const val FALLBACK_MODEL = "gemini-2.5-flash"
    }

    /**
     * Checks if Firebase AI Logic is configured and initialized.
     * Firebase AI Logic authenticates using Firebase App Check and service credentials,
     * without embedding private API keys inside the Android application binary.
     */
    fun isConfigured(): Boolean {
        return try {
            FirebaseApp.getApps(FirebaseApp.getInstance().applicationContext).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Backwards-compatible check. Returns true when the secure Firebase AI service is ready.
     */
    fun hasValidApiKey(): Boolean {
        return isConfigured()
    }

    /**
     * Generates content using Firebase AI Logic and the official Gemini 3.8 Flash model
     * (falling back gracefully to Gemini 2.5 Flash if needed).
     * When enableSearch is true, attaches Tool.googleSearch() for live search grounding.
     */
    suspend fun generateContent(
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>, // sender ("user" or "model"), text
        userMessage: String,
        enableSearch: Boolean = false
    ): Result<GeminiOutput> {
        return withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext Result.failure(
                    IllegalStateException("Firebase AI Logic is not initialized on this device")
                )
            }

            val contents = mutableListOf<Content>()
            // Append recent conversation history
            conversationHistory.takeLast(10).forEach { (sender, text) ->
                val role = if (sender == "user") "user" else "model"
                contents.add(content(role) { text(text) })
            }
            // Append current user message
            contents.add(content("user") { text(userMessage) })

            // 1. Try Primary Model: gemini-3.8-flash
            val primaryResult = invokeModelWithTimeout(DEFAULT_MODEL, systemInstruction, enableSearch, contents)
            if (primaryResult.isSuccess) {
                return@withContext primaryResult
            }

            Log.w(TAG, "Primary model ($DEFAULT_MODEL) failed: ${primaryResult.exceptionOrNull()?.message}. Retrying with $FALLBACK_MODEL...")

            // 2. Try Fallback Model: gemini-2.5-flash
            val fallbackResult = invokeModelWithTimeout(FALLBACK_MODEL, systemInstruction, enableSearch, contents)
            if (fallbackResult.isSuccess) {
                return@withContext fallbackResult
            }

            Log.e(TAG, "Firebase AI generation failed on both models", fallbackResult.exceptionOrNull())
            fallbackResult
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

            val parsedOutput = parseGenerateContentResponse(response)
            if (parsedOutput != null && parsedOutput.text.isNotBlank()) {
                Result.success(parsedOutput)
            } else {
                Result.failure(Exception("Model $modelName returned an empty response"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Parses the strongly-typed GenerateContentResponse from Firebase AI Logic.
     */
    fun parseGenerateContentResponse(response: GenerateContentResponse): GeminiOutput? {
        val replyText = response.text.orEmpty()
        val candidate = response.candidates.firstOrNull() ?: return null

        val (sources, searchQueries) = extractGroundingMetadata(candidate)

        return GeminiOutput(
            text = replyText,
            sources = sources,
            searchQueries = searchQueries,
            isGrounded = sources.isNotEmpty() // Gated strictly: true only if genuine sources exist!
        )
    }

    /**
     * Extracts grounding chunks and web search queries from the candidate's metadata.
     */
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

    /**
     * Pure JSON candidate response parser for unit testing and schema compatibility.
     */
    fun parseCandidateResponse(jsonResponse: JSONObject): GeminiOutput? {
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
            isGrounded = sources.isNotEmpty()
        )
    }
}
