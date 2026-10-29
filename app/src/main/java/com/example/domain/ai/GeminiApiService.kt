package com.example.domain.ai

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

import com.example.domain.research.ResearchSource

data class GeminiOutput(
    val text: String,
    val sources: List<ResearchSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val isGrounded: Boolean = false
)

class GeminiApiService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun hasValidApiKey(): Boolean {
        val key = getApiKey()
        return key.isNotBlank() && key != "MY_GEMINI_API_KEY"
    }

    fun getApiKey(): String {
        return try {
            BuildConfig.GEMINI_API_KEY.trim()
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun generateContent(
        systemInstruction: String,
        conversationHistory: List<Pair<String, String>>, // sender ("user" or "model"), text
        userMessage: String,
        enableSearch: Boolean = false
    ): Result<GeminiOutput> {
        val apiKey = getApiKey()
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            return Result.failure(IllegalStateException("GEMINI_API_KEY is not configured in Secrets"))
        }

        return withContext(Dispatchers.IO) {
            try {
                val rootJson = JSONObject()

                // System Instruction
                if (systemInstruction.isNotEmpty()) {
                    val systemObj = JSONObject()
                    val partsArray = JSONArray()
                    partsArray.put(JSONObject().put("text", systemInstruction))
                    systemObj.put("parts", partsArray)
                    rootJson.put("system_instruction", systemObj)
                }

                // Contents array
                val contentsArray = JSONArray()
                // Add conversation history
                conversationHistory.takeLast(10).forEach { (sender, text) ->
                    val role = if (sender == "user") "user" else "model"
                    val contentObj = JSONObject()
                    contentObj.put("role", role)
                    val parts = JSONArray()
                    parts.put(JSONObject().put("text", text))
                    contentObj.put("parts", parts)
                    contentsArray.put(contentObj)
                }

                // Add current message
                val currentObj = JSONObject()
                currentObj.put("role", "user")
                val currentParts = JSONArray()
                currentParts.put(JSONObject().put("text", userMessage))
                currentObj.put("parts", currentParts)
                contentsArray.put(currentObj)

                rootJson.put("contents", contentsArray)

                // Optional Google Search Grounding tool
                if (enableSearch) {
                    val toolsArray = JSONArray()
                    val searchTool = JSONObject()
                    searchTool.put("google_search", JSONObject())
                    toolsArray.put(searchTool)
                    rootJson.put("tools", toolsArray)
                }

                // Generation Config
                val generationConfig = JSONObject()
                generationConfig.put("temperature", if (enableSearch) 0.3 else 0.8)
                generationConfig.put("topP", 0.95)
                rootJson.put("generationConfig", generationConfig)

                val mediaType = "application/json; charset=utf-8".toMediaType()
                val requestBody = rootJson.toString().toRequestBody(mediaType)

                // Using gemini-2.5-flash endpoint
                val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
                val request = Request.Builder()
                    .url(url)
                    .post(requestBody)
                    .build()

                val response = client.newCall(request).execute()
                val responseBody = response.body?.string().orEmpty()

                if (!response.isSuccessful) {
                    val errorMsg = try {
                        val errorJson = JSONObject(responseBody)
                        errorJson.optJSONObject("error")?.optString("message") ?: "API Error ${response.code}"
                    } catch (_: Exception) {
                        "API Error ${response.code}"
                    }
                    return@withContext Result.failure(Exception(errorMsg))
                }

                val jsonResponse = JSONObject(responseBody)
                val candidates = jsonResponse.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val candidate = candidates.getJSONObject(0)
                    val content = candidate.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")
                    val replyText = if (parts != null && parts.length() > 0) {
                        parts.getJSONObject(0).optString("text", "")
                    } else ""

                    // Extract Grounding Metadata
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
                                    val title = web.optString("title", "Web Source").trim()
                                    if (uri.isNotBlank() && seenUrls.add(uri)) {
                                        sources.add(
                                            ResearchSource(
                                                title = title.ifBlank { ResearchSource.extractDomain(uri) },
                                                url = uri,
                                                domain = ResearchSource.extractDomain(uri)
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (replyText.isNotBlank()) {
                        return@withContext Result.success(
                            GeminiOutput(
                                text = replyText,
                                sources = sources,
                                searchQueries = searchQueries,
                                isGrounded = sources.isNotEmpty() || searchQueries.isNotEmpty()
                            )
                        )
                    }
                }

                Result.failure(Exception("No reply text returned from Gemini"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
