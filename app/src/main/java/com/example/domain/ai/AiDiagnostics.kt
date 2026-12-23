package com.example.domain.ai

import org.json.JSONObject

enum class AiDiagnosticCode {
    LIVE_SUCCESS,
    FIREBASE_NOT_INITIALIZED,
    APP_CHECK_FAILURE,
    CONFIG_OR_AUTH_FAILURE,
    NETWORK_FAILURE,
    MODEL_UNAVAILABLE,
    QUOTA_EXCEEDED,
    REQUEST_TIMEOUT,
    EMPTY_RESPONSE,
    SERVICE_UNAVAILABLE,
    UNKNOWN_AI_FAILURE,
    OFFLINE_LOCAL_MODE,
    BUDGET_EXCEEDED
}

data class AiDiagnostic(
    val code: AiDiagnosticCode,
    val summary: String,
    val technicalDetails: String = "",
    val actionableGuidance: String = "",
    val isLiveGemini: Boolean = (code == AiDiagnosticCode.LIVE_SUCCESS),
    val modelAttempted: String? = null,
    val httpStatusCode: Int? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val knowledgeCitations: List<String> = emptyList(),
    val knowledgeGapSummary: String? = null
) {
    val isLiveVerified: Boolean
        get() = isLiveGemini && code == AiDiagnosticCode.LIVE_SUCCESS

    fun userFriendlyReason(): String = when (code) {
        AiDiagnosticCode.LIVE_SUCCESS -> "Live Gemini AI is connected."
        AiDiagnosticCode.FIREBASE_NOT_INITIALIZED -> "Firebase AI setup is incomplete on this build."
        AiDiagnosticCode.APP_CHECK_FAILURE -> "App Check verification is required for live Gemini on this build (HTTP 403)."
        AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE -> "Firebase AI Logic API configuration or authorization failed${httpStatusCode?.let { " (HTTP $it)" } ?: ""}."
        AiDiagnosticCode.NETWORK_FAILURE -> "No active internet connection to reach Gemini."
        AiDiagnosticCode.MODEL_UNAVAILABLE -> "The live Gemini model is currently unavailable${httpStatusCode?.let { " (HTTP $it)" } ?: ""}."
        AiDiagnosticCode.QUOTA_EXCEEDED -> "Live Gemini rate limit or quota was reached (HTTP 429)."
        AiDiagnosticCode.REQUEST_TIMEOUT -> "Live Gemini request timed out before finishing."
        AiDiagnosticCode.EMPTY_RESPONSE -> "Live Gemini returned an empty response."
        AiDiagnosticCode.SERVICE_UNAVAILABLE -> "Live Gemini service returned a temporary backend error${httpStatusCode?.let { " (HTTP $it)" } ?: ""}."
        AiDiagnosticCode.UNKNOWN_AI_FAILURE -> "Live Gemini encountered an unexpected request failure${httpStatusCode?.let { " (HTTP $it)" } ?: ""}."
        AiDiagnosticCode.OFFLINE_LOCAL_MODE -> "Using Yuzin's offline local engine."
        AiDiagnosticCode.BUDGET_EXCEEDED -> "Configured AI token budget limit reached."
    }

    fun categoryDisplayName(): String = when (code) {
        AiDiagnosticCode.LIVE_SUCCESS -> "Live Gemini Connected"
        AiDiagnosticCode.FIREBASE_NOT_INITIALIZED,
        AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE -> "Configuration / Authentication Failure"
        AiDiagnosticCode.APP_CHECK_FAILURE -> "App Check Failure"
        AiDiagnosticCode.NETWORK_FAILURE,
        AiDiagnosticCode.REQUEST_TIMEOUT -> "Network Failure"
        AiDiagnosticCode.MODEL_UNAVAILABLE -> "Model Unavailable"
        AiDiagnosticCode.QUOTA_EXCEEDED -> "Rate Limited"
        AiDiagnosticCode.SERVICE_UNAVAILABLE -> "Service Unavailable"
        AiDiagnosticCode.EMPTY_RESPONSE -> "Empty Response"
        AiDiagnosticCode.UNKNOWN_AI_FAILURE -> "Unknown Failure"
        AiDiagnosticCode.OFFLINE_LOCAL_MODE -> "Offline Local Mode"
        AiDiagnosticCode.BUDGET_EXCEEDED -> "Budget Exceeded"
    }

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("code", code.name)
        obj.put("summary", summary)
        obj.put("technicalDetails", technicalDetails)
        obj.put("actionableGuidance", actionableGuidance)
        obj.put("isLiveGemini", isLiveGemini)
        if (modelAttempted != null) obj.put("modelAttempted", modelAttempted)
        if (httpStatusCode != null) obj.put("httpStatusCode", httpStatusCode)
        obj.put("timestampMs", timestampMs)
        if (knowledgeCitations.isNotEmpty()) {
            val arr = org.json.JSONArray()
            knowledgeCitations.forEach { arr.put(it) }
            obj.put("knowledgeCitations", arr)
        }
        if (!knowledgeGapSummary.isNullOrBlank()) {
            obj.put("knowledgeGapSummary", knowledgeGapSummary)
        }
        return obj.toString()
    }

    companion object {
        fun fromJson(jsonStr: String): AiDiagnostic? {
            if (jsonStr.isBlank()) return null
            return try {
                val obj = JSONObject(jsonStr)
                val codeStr = obj.optString("code", AiDiagnosticCode.OFFLINE_LOCAL_MODE.name)
                val code = try {
                    AiDiagnosticCode.valueOf(codeStr)
                } catch (_: Exception) {
                    AiDiagnosticCode.OFFLINE_LOCAL_MODE
                }
                val citations = if (obj.has("knowledgeCitations")) {
                    val arr = obj.optJSONArray("knowledgeCitations")
                    if (arr != null) (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    else emptyList()
                } else emptyList()
                AiDiagnostic(
                    code = code,
                    summary = obj.optString("summary", "Status"),
                    technicalDetails = obj.optString("technicalDetails", ""),
                    actionableGuidance = obj.optString("actionableGuidance", ""),
                    isLiveGemini = obj.optBoolean("isLiveGemini", false),
                    modelAttempted = if (obj.has("modelAttempted")) obj.getString("modelAttempted") else null,
                    httpStatusCode = if (obj.has("httpStatusCode")) obj.getInt("httpStatusCode") else null,
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                    knowledgeCitations = citations,
                    knowledgeGapSummary = if (obj.has("knowledgeGapSummary")) obj.optString("knowledgeGapSummary").takeIf { it.isNotBlank() } else null
                )
            } catch (_: Exception) {
                null
            }
        }

        fun liveSuccess(model: String): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.LIVE_SUCCESS,
                summary = "Live Gemini AI Connected",
                technicalDetails = "Response generated successfully via Firebase AI Logic using $model.",
                actionableGuidance = "Live connection active and healthy.",
                isLiveGemini = true,
                modelAttempted = model
            )
        }

        fun firebaseNotInitialized(reason: String = "FirebaseApp instance not found in current process"): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.FIREBASE_NOT_INITIALIZED,
                summary = "Firebase Not Initialized",
                technicalDetails = reason,
                actionableGuidance = "Ensure app/google-services.json is present in the project matching package name and rebuild the APK.",
                isLiveGemini = false
            )
        }

        fun appCheckFailure(details: String): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.APP_CHECK_FAILURE,
                summary = "App Check Verification Required",
                technicalDetails = details,
                actionableGuidance = "Physical-device Debug builds require manual registration of the Logcat debug token UUID:\n" +
                    com.example.util.AppCheckRuntimeStatus.PHYSICAL_DEVICE_DEBUG_REGISTRATION_STEPS +
                    "\nFor Release builds, verify Play Integrity (SHA-256 fingerprint) or reCAPTCHA Enterprise in Firebase Console > App Check.",
                isLiveGemini = false,
                httpStatusCode = 403
            )
        }

        fun configOrAuthFailure(details: String, statusCode: Int? = null): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
                summary = "AI Logic Configuration / Auth Error${statusCode?.let { " (HTTP $it)" } ?: ""}",
                technicalDetails = details,
                actionableGuidance = "Verify Firebase AI Logic API enablement, SHA certificate fingerprint, and project billing/API restrictions in Firebase Console.",
                isLiveGemini = false,
                httpStatusCode = statusCode
            )
        }

        fun networkFailure(details: String): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.NETWORK_FAILURE,
                summary = "Network Unreachable",
                technicalDetails = details,
                actionableGuidance = "Check cellular data or Wi-Fi connection on the device.",
                isLiveGemini = false
            )
        }

        fun modelUnavailable(model: String, details: String, statusCode: Int? = null): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.MODEL_UNAVAILABLE,
                summary = "Model Unavailable ($model)",
                technicalDetails = details,
                actionableGuidance = "Verify that model $model is deployed and supported on Firebase AI Logic for this project.",
                isLiveGemini = false,
                modelAttempted = model,
                httpStatusCode = statusCode
            )
        }

        fun quotaExceeded(details: String = "Quota or rate limit reached (HTTP 429)"): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.QUOTA_EXCEEDED,
                summary = "Rate Limit / Quota Exceeded (HTTP 429)",
                technicalDetails = details,
                actionableGuidance = "API rate limit reached on project. Requests will resume once the quota window resets.",
                isLiveGemini = false,
                httpStatusCode = 429
            )
        }

        fun requestTimeout(details: String): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.REQUEST_TIMEOUT,
                summary = "Request Timed Out",
                technicalDetails = details,
                actionableGuidance = "The AI generation request took longer than 60 seconds. Check network latency or try a shorter prompt.",
                isLiveGemini = false
            )
        }

        fun emptyResponse(model: String): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.EMPTY_RESPONSE,
                summary = "Empty AI Response",
                technicalDetails = "The model ($model) returned 0 candidates or an empty string.",
                actionableGuidance = "Verify that prompt safety filters or instruction constraints did not suppress output.",
                isLiveGemini = false,
                modelAttempted = model
            )
        }

        fun offlineLocalMode(): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.OFFLINE_LOCAL_MODE,
                summary = "Local Offline Knowledge Mode",
                technicalDetails = "User configured offline mode or internal knowledge engine resolved response.",
                actionableGuidance = "Answers are provided by Yuzin's on-device universal knowledge engine.",
                isLiveGemini = false
            )
        }

        fun budgetExceeded(details: String = "Daily or monthly AI token budget reached"): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.BUDGET_EXCEEDED,
                summary = "AI Usage Budget Limit Reached",
                technicalDetails = details,
                actionableGuidance = "Adjust your AI Usage Budget in Settings & Privacy, or wait for the daily window to reset.",
                isLiveGemini = false
            )
        }

        fun serviceUnavailable(model: String?, details: String, statusCode: Int? = 503): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.SERVICE_UNAVAILABLE,
                summary = "Gemini Service Unavailable${statusCode?.let { " (HTTP $it)" } ?: ""}",
                technicalDetails = details,
                actionableGuidance = "Temporary Google AI backend error. Retry in a few seconds.",
                isLiveGemini = false,
                modelAttempted = model,
                httpStatusCode = statusCode
            )
        }

        fun unknownFailure(model: String?, details: String, statusCode: Int? = null): AiDiagnostic {
            return AiDiagnostic(
                code = AiDiagnosticCode.UNKNOWN_AI_FAILURE,
                summary = "Unexpected AI Request Failure${statusCode?.let { " (HTTP $it)" } ?: ""}",
                technicalDetails = details,
                actionableGuidance = "Run the Live Gemini Connectivity Probe in Safe Diagnostics to inspect runtime status.",
                isLiveGemini = false,
                modelAttempted = model,
                httpStatusCode = statusCode
            )
        }
    }
}
