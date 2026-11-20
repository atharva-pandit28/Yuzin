package com.example.domain.account

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.model.AuthState
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface AuthActionResult {
    data class Success(val signedIn: AuthState.SignedIn) : AuthActionResult
    data object Cancelled : AuthActionResult
    data class Failed(val message: String, val noSavedAccountFound: Boolean = false) : AuthActionResult
}

sealed interface FirebaseDeleteResult {
    data object Deleted : FirebaseDeleteResult
    data object RequiresRecentLogin : FirebaseDeleteResult
    data class Failed(val message: String) : FirebaseDeleteResult
}

interface AuthBackend {
    fun currentSignedInUser(): AuthState.SignedIn?
    suspend fun signInWithGoogleIdToken(idToken: String): AuthActionResult
    suspend fun reauthenticateWithGoogleIdToken(idToken: String): FirebaseDeleteResult
    suspend fun signOutFirebase()
    suspend fun deleteCurrentFirebaseUser(): FirebaseDeleteResult
}

class FirebaseAuthBackend : AuthBackend {
    private fun authOrNull(): FirebaseAuth? = try {
        FirebaseAuth.getInstance()
    } catch (_: Exception) {
        null
    }

    override fun currentSignedInUser(): AuthState.SignedIn? {
        val user = authOrNull()?.currentUser ?: return null
        return user.toAuthSignedIn()
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): AuthActionResult {
        val auth = authOrNull() ?: return AuthActionResult.Failed("Firebase Auth is not initialized.")
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user
                ?: return AuthActionResult.Failed("Sign-in succeeded without a Firebase user.")
            AuthActionResult.Success(user.toAuthSignedIn())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthActionResult.Failed(e.localizedMessage ?: "Failed to authenticate with Firebase.")
        }
    }

    override suspend fun reauthenticateWithGoogleIdToken(idToken: String): FirebaseDeleteResult {
        val user = authOrNull()?.currentUser
            ?: return FirebaseDeleteResult.Failed("No active signed-in user.")
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            user.reauthenticate(credential).await()
            FirebaseDeleteResult.Deleted
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FirebaseDeleteResult.Failed(e.localizedMessage ?: "Re-authentication failed.")
        }
    }

    override suspend fun signOutFirebase() {
        authOrNull()?.signOut()
    }

    override suspend fun deleteCurrentFirebaseUser(): FirebaseDeleteResult {
        val user = authOrNull()?.currentUser
            ?: return FirebaseDeleteResult.Failed("No active Firebase user found.")
        return try {
            user.delete().await()
            FirebaseDeleteResult.Deleted
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            FirebaseDeleteResult.RequiresRecentLogin
        } catch (e: Exception) {
            FirebaseDeleteResult.Failed(e.localizedMessage ?: "Failed to delete Firebase Auth user.")
        }
    }

    private fun FirebaseUser.toAuthSignedIn(): AuthState.SignedIn {
        val provider = providerData.firstOrNull { it.providerId != "firebase" }?.providerId ?: "google.com"
        return AuthState.SignedIn(
            uid = uid,
            email = email.orEmpty(),
            displayName = displayName?.takeIf { it.isNotBlank() } ?: "Friend",
            authProvider = provider
        )
    }
}

class AuthManager(
    private val appContext: Context,
    private val backend: AuthBackend = FirebaseAuthBackend()
) {
    private val authPrefs = appContext.getSharedPreferences("yuzin_auth_prefs", Context.MODE_PRIVATE)

    private val _authState = MutableStateFlow<AuthState>(
        backend.currentSignedInUser() ?: AuthState.Guest
    )
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    var hasExplicitlySignedOut: Boolean
        get() = authPrefs.getBoolean("explicitly_signed_out", false)
        internal set(value) {
            authPrefs.edit().putBoolean("explicitly_signed_out", value).apply()
        }

    fun refreshFromBackend(): AuthState {
        val current = backend.currentSignedInUser() ?: AuthState.Guest
        _authState.value = current
        return current
    }

    fun buildInteractiveGoogleSignInRequest(): GetCredentialRequest {
        val webClientId = appContext.getString(R.string.default_web_client_id)
        val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        return GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
    }

    fun buildSilentAutoSignInRequest(): GetCredentialRequest {
        val webClientId = appContext.getString(R.string.default_web_client_id)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .build()
        return GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
    }

    /**
     * Attempts silent returning-user sign-in with an authorized Google account.
     * Never forces registration for new users (falls back silently to Guest mode).
     */
    suspend fun trySilentSignIn(activityContext: Context): AuthState.SignedIn? {
        backend.currentSignedInUser()?.let {
            _authState.value = it
            return it
        }
        if (hasExplicitlySignedOut) {
            return null
        }
        return try {
            val cm = CredentialManager.create(activityContext)
            val response = cm.getCredential(
                request = buildSilentAutoSignInRequest(),
                context = activityContext
            )
            val idToken = extractGoogleIdToken(response) ?: return null
            when (val res = backend.signInWithGoogleIdToken(idToken)) {
                is AuthActionResult.Success -> {
                    hasExplicitlySignedOut = false
                    _authState.value = res.signedIn
                    res.signedIn
                }
                else -> null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Explicit user-initiated Google Sign-In using Jetpack CredentialManager (GetSignInWithGoogleOption).
     */
    suspend fun signInWithGoogle(activityContext: Context): AuthActionResult {
        _authState.value = AuthState.SigningIn
        return try {
            val cm = CredentialManager.create(activityContext)
            val response = cm.getCredential(
                request = buildInteractiveGoogleSignInRequest(),
                context = activityContext
            )
            val idToken = extractGoogleIdToken(response)
            if (idToken.isNullOrBlank()) {
                _authState.value = backend.currentSignedInUser() ?: AuthState.Guest
                return AuthActionResult.Failed("Google credential did not return a valid ID token.")
            }
            val result = backend.signInWithGoogleIdToken(idToken)
            _authState.value = when (result) {
                is AuthActionResult.Success -> {
                    hasExplicitlySignedOut = false
                    result.signedIn
                }
                is AuthActionResult.Cancelled -> backend.currentSignedInUser() ?: AuthState.Guest
                is AuthActionResult.Failed -> AuthState.Error(result.message)
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialCancellationException) {
            _authState.value = backend.currentSignedInUser() ?: AuthState.Guest
            AuthActionResult.Cancelled
        } catch (_: NoCredentialException) {
            _authState.value = backend.currentSignedInUser() ?: AuthState.Guest
            AuthActionResult.Failed(
                message = "No Google account found on this device.",
                noSavedAccountFound = true
            )
        } catch (e: GetCredentialException) {
            val msg = e.localizedMessage ?: "Google Sign-In unavailable on this device."
            _authState.value = AuthState.Error(msg)
            AuthActionResult.Failed(msg)
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Google Sign-In failed."
            _authState.value = AuthState.Error(msg)
            AuthActionResult.Failed(msg)
        }
    }

    suspend fun reauthenticateWithGoogle(activityContext: Context): FirebaseDeleteResult {
        return try {
            val cm = CredentialManager.create(activityContext)
            val response = cm.getCredential(
                request = buildInteractiveGoogleSignInRequest(),
                context = activityContext
            )
            val idToken = extractGoogleIdToken(response)
                ?: return FirebaseDeleteResult.Failed("Google re-authentication did not provide an ID token.")
            backend.reauthenticateWithGoogleIdToken(idToken)
        } catch (e: CancellationException) {
            throw e
        } catch (_: GetCredentialCancellationException) {
            FirebaseDeleteResult.Failed("Re-authentication cancelled.")
        } catch (e: Exception) {
            FirebaseDeleteResult.Failed(e.localizedMessage ?: "Re-authentication failed.")
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            hasExplicitlySignedOut = true
            try {
                withTimeoutOrNull(1200L) {
                    CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
                }
            } catch (_: Exception) {
            }
            try {
                backend.signOutFirebase()
            } catch (_: Exception) {
            }
            _authState.value = AuthState.Guest
        }
    }

    suspend fun deleteAccountAuth(): FirebaseDeleteResult {
        val result = backend.deleteCurrentFirebaseUser()
        if (result is FirebaseDeleteResult.Deleted) {
            withContext(NonCancellable) {
                hasExplicitlySignedOut = true
                try {
                    withTimeoutOrNull(1200L) {
                        CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
                    }
                } catch (_: Exception) {
                }
                _authState.value = AuthState.Guest
            }
        }
        return result
    }

    /**
     * Test-only helper for deterministic Robolectric state transitions without live Play Services.
     */
    internal fun setSignedInForTest(user: AuthState.SignedIn?) {
        _authState.value = user ?: AuthState.Guest
    }

    private fun extractGoogleIdToken(response: GetCredentialResponse): String? {
        val cred = response.credential
        if (cred is CustomCredential &&
            cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            return GoogleIdTokenCredential.createFrom(cred.data).idToken
        }
        return null
    }
}
