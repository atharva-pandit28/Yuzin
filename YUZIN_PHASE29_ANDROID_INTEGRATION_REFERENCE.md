# YUZIN PHASE 29 — ANDROID INTEGRATION REFERENCE

**Package:** `com.example.domain.backend`  
**Production Impact in Phase 29:** Passive / non-intrusive. Active Android chat continues using `ConversationEngine` + `GeminiApiService` (Firebase AI Logic) until Phase 30 feature activation.

---

## 1. Public Kotlin Entrypoints

### 1.1 `YuzinBackendConfig`
```kotlin
data class YuzinBackendConfig(
    val baseUrl: String = "",
    val connectTimeoutSeconds: Long = 10L,
    val readTimeoutSeconds: Long = 35L,
    val writeTimeoutSeconds: Long = 15L,
    val requireHttpsForRemote: Boolean = true,
    val environmentLabel: String = "phase29_foundation"
)
```
- `isConfigured()` returns `false` until `baseUrl` is explicitly set.
- `validateEndpoint()` rejects non-HTTPS remote URLs while allowing loopback URIs (`127.0.0.1`, `localhost`, `10.0.2.2`) for local testing.

### 1.2 `BackendCredentialProvider` & `FirebaseBackendCredentialProvider`
- `getFirebaseIdToken(forceRefresh: Boolean)`: Fetches the signed-in `FirebaseAuth.getInstance().currentUser` ID token asynchronously via `kotlinx.coroutines.tasks.await()`, returning `null` for guest users.
- `getAppCheckToken(forceRefresh: Boolean)`: Fetches `FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh)`.

### 1.3 `YuzinBackendClient` / `DefaultYuzinBackendClient`
```kotlin
interface YuzinBackendClient {
    suspend fun checkHealth(): YuzinBackendResult<BackendHealthResponseDto>
    suspend fun checkReadiness(): YuzinBackendResult<BackendReadinessResponseDto>
    suspend fun listProviders(): YuzinBackendResult<BackendProvidersResponseDto>
    suspend fun getUsageSummary(): YuzinBackendResult<BackendUsageSummaryDto>
    suspend fun generate(request: BackendGenerateRequestDto): YuzinBackendResult<BackendGenerateResponseDto>
}
```
- **Request headers automatically attached on `/v1/*` routes:**
  - `Authorization: Bearer <firebase_id_token>`
  - `X-Firebase-AppCheck: <app_check_token>` (when available)
  - `X-Request-Id: <request.requestId or andr_<uuid12>>`
  - `Accept: application/json`
- **Connection pooling:** Reuses a single `OkHttpClient` instance created from `normalizedBaseUrl`.
- **Error normalization (`YuzinBackendResult`):**
  - Unconfigured endpoint -> `NotConfigured`
  - Offline / `IOException` -> `Offline` (message redacted via `MemoryPrivacyFilter.redactTechnicalError`)
  - Missing local session or HTTP `401` -> `Unauthorized`
  - HTTP `403` -> `Forbidden`
  - HTTP `400` / `413` / `422` -> `ValidationFailed`
  - HTTP `429` -> `RateLimited(retryAfterSeconds)`
  - HTTP `504` / `SocketTimeoutException` -> `Timeout`
  - Other HTTP 5xx -> `ServerError(retryable)`
  - Coroutine cancellation -> rethrows `CancellationException` cleanly.

---

## 2. API Wire Contract Alignment (`v1`)

| Android DTO | Backend Schema (`backend/app/schemas/contracts.py`) | Route |
| --- | --- | --- |
| `BackendHealthResponseDto` | `/health` JSON response | `GET /health` |
| `BackendReadinessResponseDto` | `/ready` JSON response | `GET /ready` |
| `BackendProvidersResponseDto` | `/v1/providers` JSON response | `GET /v1/providers` |
| `BackendUsageSummaryDto` | `/v1/usage` JSON response | `GET /v1/usage` |
| `BackendGenerateRequestDto` | `GenerateConversationRequest` | `POST /v1/conversations/generate` |
| `BackendGenerateResponseDto` | `GenerateConversationResponse` | `POST /v1/conversations/generate` |
| `BackendErrorEnvelopeDto` | `ErrorEnvelope` | Non-2xx error body |

Notice: `BackendGenerateRequestDto` never includes `uid`, `owner_id`, or `user_id` fields because the backend derives `owner_uid` strictly from the verified Firebase ID token and rejects client identity spoofing.

---

## 3. Phase 30 Switch-Over Readiness Checklist

When Phase 30 activates backend-routed inference (e.g., Groq):
1. Configure a deployed HTTPS URL into `YuzinBackendConfig`.
2. Require Google Sign-In (`AuthState.SignedIn`) before routing remote backend inference (Guest mode retains local/on-device paths).
3. Wrap `DefaultYuzinBackendClient` behind a `ConversationEngine` backend transport strategy with fallback handling if `NotConfigured`, `Offline`, or `ServerError(retryable = true)`.
4. Verify App Check token registration in Firebase Console (`DebugAppCheckProviderFactory` UUIDs for debug builds; Play Integrity / reCAPTCHA Enterprise for release builds).
