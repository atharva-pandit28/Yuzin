package com.example.domain.ai

import org.json.JSONObject

enum class AiDiagnosticCode {
    LIVE_SUCCESS,
    FIREBASE_NOT_INITIALIZED,
    APP_CHECK_FAILURE,
    NETWORK_FAILURE,
    MODEL_UNAVAILABLE,
    QUOTA_EXCEEDED,
    REQUEST_TIMEOUT,
    EMPTY_RESPONSE,
    OFFLINE_LOCAL_MODE
}

data class AiDiagnostic(
    val code: AiDiagnosticCode,
    val summary: String,
    val technicalDetails: String = "",
    val actionableGuidance: String = "",
    val isLiveGemini: Boolean = (code == AiDiagnosticCode.LIVE_SUCCESS),
    val modelAttempted: String? = null,
    val httpStatusCode: Int? = null,
    val timestampMs: Long = System.currentTimeMillis()
) {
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
                AiDiagnostic(
                    code = code,
                    summary = obj.optString("summary", "Status"),
                    technicalDetails = obj.optString("technicalDetails", ""),
                    actionableGuidance = obj.optString("actionableGuidance", ""),
                    isLiveGemini = obj.optBoolean("isLiveGemini", false),
                    modelAttempted = if (obj.has("modelAttempted")) obj.getString("modelAttempted") else null,
                    httpStatusCode = if (obj.has("httpStatusCode")) obj.getInt("httpStatusCode") else null,
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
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
                actionableGuidance = "In Debug builds on physical devices, register the device debug token in Firebase Console > App Check > Apps. In Release builds, provision Play Integrity or reCAPTCHA.",
                isLiveGemini = false,
                httpStatusCode = 403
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
    }
}
