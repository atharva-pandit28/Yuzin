package com.example.domain.backend

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface BackendCredentialProvider {
    suspend fun getFirebaseIdToken(forceRefresh: Boolean = false): String?
    suspend fun getAppCheckToken(forceRefresh: Boolean = false): String?
}

/**
 * Fetches short-lived Firebase Authentication ID tokens and Firebase App Check tokens
 * for authenticating requests from Android to the Yuzin Intelligence Backend.
 */
class FirebaseBackendCredentialProvider : BackendCredentialProvider {
    override suspend fun getFirebaseIdToken(forceRefresh: Boolean): String? {
        return try {
            val user = FirebaseAuth.getInstance().currentUser ?: return null
            user.getIdToken(forceRefresh).await()?.token?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getAppCheckToken(forceRefresh: Boolean): String? {
        return try {
            FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await().token
                .takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
