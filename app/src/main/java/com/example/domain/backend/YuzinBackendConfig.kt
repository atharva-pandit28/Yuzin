package com.example.domain.backend

import java.net.URI
import java.util.Locale

sealed interface EndpointValidationResult {
    data class Valid(val normalizedBaseUrl: String) : EndpointValidationResult
    data class Invalid(val reason: String, val isUnconfigured: Boolean = false) : EndpointValidationResult
}

/**
 * Configuration for the Phase 29 Yuzin Intelligence Backend.
 *
 * By default [baseUrl] is intentionally blank so no placeholder or unverified cloud URL is shipped
 * in the Android app. Non-loopback endpoints strictly enforce HTTPS.
 */
data class YuzinBackendConfig(
    val baseUrl: String = "",
    val connectTimeoutSeconds: Long = 10L,
    val readTimeoutSeconds: Long = 35L,
    val writeTimeoutSeconds: Long = 15L,
    val requireHttpsForRemote: Boolean = true,
    val environmentLabel: String = "phase29_foundation"
) {
    fun isConfigured(): Boolean = validateEndpoint() is EndpointValidationResult.Valid

    fun validateEndpoint(): EndpointValidationResult {
        val raw = baseUrl.trim()
        if (raw.isEmpty()) {
            return EndpointValidationResult.Invalid(
                reason = "Backend endpoint URL is not configured yet.",
                isUnconfigured = true
            )
        }
        val uri = try {
            URI(raw)
        } catch (e: Exception) {
            return EndpointValidationResult.Invalid("Backend baseUrl is not a valid URI.")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isBlank()) {
            return EndpointValidationResult.Invalid("Backend baseUrl must include a valid host.")
        }
        val isLoopbackHost = host == "127.0.0.1" || host == "localhost" || host == "10.0.2.2" || host == "::1"
        when (scheme) {
            "https" -> Unit
            "http" -> {
                if (requireHttpsForRemote && !isLoopbackHost) {
                    return EndpointValidationResult.Invalid(
                        "Remote Yuzin backend endpoints must use HTTPS."
                    )
                }
            }
            else -> {
                return EndpointValidationResult.Invalid(
                    "Backend baseUrl must use https:// (or loopback http:// for local dev)."
                )
            }
        }
        val normalized = if (raw.endsWith("/")) raw else "$raw/"
        return EndpointValidationResult.Valid(normalized)
    }
}
