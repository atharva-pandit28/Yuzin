package com.example.domain.account

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONObject

enum class OperationType {
    CREATE, UPDATE, DELETE, GET, LIST, WRITE
}

data class FirestoreErrorReport(
    val userMessage: String,
    val structuredJson: String,
    val isPermissionDenied: Boolean,
    val isOfflineOrUnavailable: Boolean
)

object FirestoreErrorHandler {

    private const val TAG = "YuzinFirestoreError"

    fun handleFirestoreError(
        exception: Exception,
        operationType: OperationType,
        path: String
    ): FirestoreErrorReport {
        val currentUser = try {
            FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }

        val codeName = if (exception is FirebaseFirestoreException) {
            exception.code.name
        } else {
            exception::class.java.simpleName
        }

        val errInfo = JSONObject().apply {
            put("error", sanitizeMessage(exception.message ?: "Unknown Firestore error"))
            put("code", codeName)
            put("operationType", operationType.name.lowercase())
            put("path", path)
            put("authInfo", JSONObject().apply {
                put("userId", currentUser?.uid ?: "")
                put("isSignedIn", currentUser != null)
                put("providerCount", currentUser?.providerData?.size ?: 0)
            })
        }

        val jsonStr = errInfo.toString()
        Log.e(TAG, jsonStr)

        val isPerm = exception is FirebaseFirestoreException &&
            exception.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        val isUnavailable = exception is FirebaseFirestoreException &&
            (exception.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                exception.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED)

        val userMessage = when {
            isPerm -> "Cloud permission denied for this account. Please verify your sign-in session."
            isUnavailable -> "Cloud sync paused while offline. Local changes are safely saved."
            else -> "Cloud sync encountered a temporary issue and can be retried."
        }

        return FirestoreErrorReport(
            userMessage = userMessage,
            structuredJson = jsonStr,
            isPermissionDenied = isPerm,
            isOfflineOrUnavailable = isUnavailable
        )
    }

    private fun sanitizeMessage(raw: String): String {
        return com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(raw, maxLength = 300)
    }
}
