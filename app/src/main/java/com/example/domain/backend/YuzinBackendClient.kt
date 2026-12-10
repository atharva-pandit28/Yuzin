package com.example.domain.backend

import com.example.domain.memory.MemoryPrivacyFilter
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.TimeUnit

interface YuzinBackendClient {
    suspend fun checkHealth(): YuzinBackendResult<BackendHealthResponseDto>
    suspend fun checkReadiness(): YuzinBackendResult<BackendReadinessResponseDto>
    suspend fun listProviders(): YuzinBackendResult<BackendProvidersResponseDto>
    suspend fun getUsageSummary(): YuzinBackendResult<BackendUsageSummaryDto>
    suspend fun generate(request: BackendGenerateRequestDto): YuzinBackendResult<BackendGenerateResponseDto>
    suspend fun listEvalDatasets(): YuzinBackendResult<BackendEvalDatasetsResponseDto>
    suspend fun runEvaluation(request: BackendEvalRunRequestDto): YuzinBackendResult<BackendEvalRunDto>
    suspend fun listEvalRuns(): YuzinBackendResult<BackendEvalRunsListResponseDto>
    suspend fun deleteEvalRuns(): YuzinBackendResult<BackendEvalDeleteRunsResponseDto>
    suspend fun runReliabilitySuite(
        request: BackendEvalReliabilityRequestDto = BackendEvalReliabilityRequestDto()
    ): YuzinBackendResult<BackendEvalReliabilityReportDto>
    suspend fun compareProviders(
        datasetVersion: String = "dev-v1",
        split: String = "dev"
    ): YuzinBackendResult<BackendEvalComparisonReportDto>
    suspend fun getEvalPolicy(): YuzinBackendResult<BackendEvalPolicyResponseDto>
    suspend fun submitEvalApproval(
        request: BackendEvalApprovalRequestDto
    ): YuzinBackendResult<BackendEvalApproveResponseDto>
    suspend fun getKnowledgeStatus(): YuzinBackendResult<BackendKnowledgeStatusDto>
    suspend fun listKnowledgeCollections(): YuzinBackendResult<BackendKnowledgeCollectionsListResponseDto>
    suspend fun createKnowledgeCollection(
        request: BackendKnowledgeCollectionMutationRequestDto
    ): YuzinBackendResult<BackendKnowledgeCollectionResponseDto>
    suspend fun renameKnowledgeCollection(
        collectionId: String,
        request: BackendKnowledgeCollectionMutationRequestDto
    ): YuzinBackendResult<BackendKnowledgeCollectionResponseDto>
    suspend fun deleteKnowledgeCollection(
        collectionId: String,
        deleteDocuments: Boolean = false
    ): YuzinBackendResult<BackendKnowledgeDeleteCollectionResponseDto>
    suspend fun listKnowledgeDocuments(
        collectionId: String? = null
    ): YuzinBackendResult<BackendKnowledgeDocumentsListResponseDto>
    suspend fun ingestKnowledgeDocument(
        request: BackendKnowledgeIngestRequestDto
    ): YuzinBackendResult<BackendKnowledgeIngestResponseDto>
    suspend fun reindexKnowledgeDocument(
        docId: String
    ): YuzinBackendResult<BackendKnowledgeIngestResponseDto>
    suspend fun deleteKnowledgeDocument(
        docId: String
    ): YuzinBackendResult<BackendKnowledgeDeleteDocumentResponseDto>
    suspend fun searchKnowledge(
        request: BackendKnowledgeSearchRequestDto
    ): YuzinBackendResult<BackendKnowledgeSearchResponseDto>
    suspend fun queryKnowledgeGrounded(
        request: BackendKnowledgeSearchRequestDto
    ): YuzinBackendResult<BackendKnowledgeGroundedQueryResponseDto>
    suspend fun evaluateKnowledge(
        datasetVersion: String = "knowledge-dev-v1"
    ): YuzinBackendResult<BackendKnowledgeEvalResponseDto>
    suspend fun getMemoryStatus(): YuzinBackendResult<BackendMemoryStatusDto>
    suspend fun getMemorySettings(): YuzinBackendResult<BackendMemorySettingsResponseDto>
    suspend fun updateMemorySettings(
        request: BackendMemorySettingsPatchRequestDto
    ): YuzinBackendResult<BackendMemorySettingsResponseDto>
    suspend fun listMemoryItems(
        memoryType: String? = null,
        includeInactive: Boolean = false
    ): YuzinBackendResult<BackendMemoryListResponseDto>
    suspend fun createMemoryItem(
        request: BackendMemoryCreateRequestDto
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto>
    suspend fun updateMemoryItem(
        memoryId: String,
        request: BackendMemoryPatchRequestDto
    ): YuzinBackendResult<BackendMemoryItemResponseDto>
    suspend fun deleteMemoryItem(
        memoryId: String,
        hardDelete: Boolean = true
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto>
    suspend fun extractMemories(
        request: BackendMemoryExtractRequestDto
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto>
    suspend fun retrieveMemories(
        request: BackendMemoryRetrieveRequestDto
    ): YuzinBackendResult<BackendMemoryRetrieveResponseDto>
    suspend fun listMemoryCandidates(): YuzinBackendResult<BackendMemoryCandidatesResponseDto>
    suspend fun approveMemoryCandidate(
        candidateId: String,
        request: BackendMemoryApproveCandidateRequestDto = BackendMemoryApproveCandidateRequestDto()
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto>
    suspend fun rejectMemoryCandidate(
        candidateId: String
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto>
    suspend fun listMemoryConflicts(): YuzinBackendResult<BackendMemoryConflictsResponseDto>
    suspend fun resolveMemoryConflict(
        conflictId: String,
        resolution: String
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto>
    suspend fun clearAllBackendMemories(): YuzinBackendResult<BackendMemoryGenericActionResponseDto>
    suspend fun evaluateMemory(
        datasetVersion: String = "memory-dev-v1"
    ): YuzinBackendResult<BackendMemoryEvalResponseDto>
}

/**
 * Typed Android API client for the Phase 29 Yuzin Intelligence Backend.
 *
 * Security & privacy invariants:
 * - Never sends requests unless [YuzinBackendConfig] validates to a configured, allowed endpoint.
 * - Never transmits unauthenticated `/v1/` calls when no Firebase ID token is available.
 * - Reuses a single [OkHttpClient] connection pool across requests.
 * - Redacts sensitive details via [MemoryPrivacyFilter.redactTechnicalError] before returning errors.
 * - Propagates coroutine cancellation cleanly without swallowing [CancellationException].
 */
class DefaultYuzinBackendClient(
    private val config: YuzinBackendConfig,
    private val credentials: BackendCredentialProvider,
    private val isNetworkOnline: () -> Boolean = { true },
    baseOkHttpClient: OkHttpClient? = null,
    moshiInstance: Moshi? = null
) : YuzinBackendClient {

    private val moshi: Moshi = moshiInstance ?: Moshi.Builder().build()

    private val errorEnvelopeAdapter = moshi.adapter(BackendErrorEnvelopeDto::class.java)

    private val normalizedBaseUrl: String? =
        (config.validateEndpoint() as? EndpointValidationResult.Valid)?.normalizedBaseUrl

    private val sharedHttpClient: OkHttpClient? = normalizedBaseUrl?.let {
        (baseOkHttpClient?.newBuilder() ?: OkHttpClient.Builder())
            .connectTimeout(config.connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(config.readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(config.writeTimeoutSeconds, TimeUnit.SECONDS)
            .addInterceptor(acceptJsonInterceptor())
            .build()
    }

    private val apiService: YuzinBackendApiService? = normalizedBaseUrl?.let { validUrl ->
        Retrofit.Builder()
            .baseUrl(validUrl)
            .client(sharedHttpClient!!)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(YuzinBackendApiService::class.java)
    }

    private fun acceptJsonInterceptor(): Interceptor = Interceptor { chain ->
        val updated = chain.request().newBuilder()
            .header("Accept", "application/json")
            .build()
        chain.proceed(updated)
    }

    private fun generateRequestId(hint: String? = null): String =
        hint?.takeIf { it.isNotBlank() } ?: "andr_${UUID.randomUUID().toString().take(12)}"

    override suspend fun checkHealth(): YuzinBackendResult<BackendHealthResponseDto> {
        val reqId = generateRequestId()
        return executeUnauthenticated(reqId) { service -> service.getHealth(reqId) }
    }

    override suspend fun checkReadiness(): YuzinBackendResult<BackendReadinessResponseDto> {
        val reqId = generateRequestId()
        return executeUnauthenticated(reqId) { service -> service.getReadiness(reqId) }
    }

    override suspend fun listProviders(): YuzinBackendResult<BackendProvidersResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getProviders(auth, appCheck, reqId)
        }
    }

    override suspend fun getUsageSummary(): YuzinBackendResult<BackendUsageSummaryDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getUsageSummary(auth, appCheck, reqId)
        }
    }

    override suspend fun generate(
        request: BackendGenerateRequestDto
    ): YuzinBackendResult<BackendGenerateResponseDto> {
        val reqId = generateRequestId(request.requestId)
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.generateConversation(auth, appCheck, reqId, request)
        }
    }

    override suspend fun listEvalDatasets(): YuzinBackendResult<BackendEvalDatasetsResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getEvalDatasets(auth, appCheck, reqId)
        }
    }

    override suspend fun runEvaluation(
        request: BackendEvalRunRequestDto
    ): YuzinBackendResult<BackendEvalRunDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.runEvaluation(auth, appCheck, reqId, request)
        }
    }

    override suspend fun listEvalRuns(): YuzinBackendResult<BackendEvalRunsListResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getEvalRuns(auth, appCheck, reqId)
        }
    }

    override suspend fun deleteEvalRuns(): YuzinBackendResult<BackendEvalDeleteRunsResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.deleteEvalRuns(auth, appCheck, reqId)
        }
    }

    override suspend fun runReliabilitySuite(
        request: BackendEvalReliabilityRequestDto
    ): YuzinBackendResult<BackendEvalReliabilityReportDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.runReliabilitySuite(auth, appCheck, reqId, request)
        }
    }

    override suspend fun compareProviders(
        datasetVersion: String,
        split: String
    ): YuzinBackendResult<BackendEvalComparisonReportDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.compareProviders(auth, appCheck, reqId, datasetVersion, split)
        }
    }

    override suspend fun getEvalPolicy(): YuzinBackendResult<BackendEvalPolicyResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getEvalPolicy(auth, appCheck, reqId)
        }
    }

    override suspend fun submitEvalApproval(
        request: BackendEvalApprovalRequestDto
    ): YuzinBackendResult<BackendEvalApproveResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.submitEvalApproval(auth, appCheck, reqId, request)
        }
    }

    override suspend fun getKnowledgeStatus(): YuzinBackendResult<BackendKnowledgeStatusDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getKnowledgeStatus(auth, appCheck, reqId)
        }
    }

    override suspend fun listKnowledgeCollections(): YuzinBackendResult<BackendKnowledgeCollectionsListResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getKnowledgeCollections(auth, appCheck, reqId)
        }
    }

    override suspend fun createKnowledgeCollection(
        request: BackendKnowledgeCollectionMutationRequestDto
    ): YuzinBackendResult<BackendKnowledgeCollectionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.createKnowledgeCollection(auth, appCheck, reqId, request)
        }
    }

    override suspend fun renameKnowledgeCollection(
        collectionId: String,
        request: BackendKnowledgeCollectionMutationRequestDto
    ): YuzinBackendResult<BackendKnowledgeCollectionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.renameKnowledgeCollection(auth, appCheck, reqId, collectionId, request)
        }
    }

    override suspend fun deleteKnowledgeCollection(
        collectionId: String,
        deleteDocuments: Boolean
    ): YuzinBackendResult<BackendKnowledgeDeleteCollectionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.deleteKnowledgeCollection(auth, appCheck, reqId, collectionId, deleteDocuments)
        }
    }

    override suspend fun listKnowledgeDocuments(
        collectionId: String?
    ): YuzinBackendResult<BackendKnowledgeDocumentsListResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getKnowledgeDocuments(auth, appCheck, reqId, collectionId)
        }
    }

    override suspend fun ingestKnowledgeDocument(
        request: BackendKnowledgeIngestRequestDto
    ): YuzinBackendResult<BackendKnowledgeIngestResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.ingestKnowledgeDocument(auth, appCheck, reqId, request)
        }
    }

    override suspend fun reindexKnowledgeDocument(
        docId: String
    ): YuzinBackendResult<BackendKnowledgeIngestResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.reindexKnowledgeDocument(auth, appCheck, reqId, docId)
        }
    }

    override suspend fun deleteKnowledgeDocument(
        docId: String
    ): YuzinBackendResult<BackendKnowledgeDeleteDocumentResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.deleteKnowledgeDocument(auth, appCheck, reqId, docId)
        }
    }

    override suspend fun searchKnowledge(
        request: BackendKnowledgeSearchRequestDto
    ): YuzinBackendResult<BackendKnowledgeSearchResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.searchKnowledge(auth, appCheck, reqId, request)
        }
    }

    override suspend fun queryKnowledgeGrounded(
        request: BackendKnowledgeSearchRequestDto
    ): YuzinBackendResult<BackendKnowledgeGroundedQueryResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.queryKnowledgeGrounded(auth, appCheck, reqId, request)
        }
    }

    override suspend fun evaluateKnowledge(
        datasetVersion: String
    ): YuzinBackendResult<BackendKnowledgeEvalResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.evaluateKnowledge(auth, appCheck, reqId, BackendKnowledgeEvalRequestDto(datasetVersion))
        }
    }

    override suspend fun getMemoryStatus(): YuzinBackendResult<BackendMemoryStatusDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getMemoryStatus(auth, appCheck, reqId)
        }
    }

    override suspend fun getMemorySettings(): YuzinBackendResult<BackendMemorySettingsResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getMemorySettings(auth, appCheck, reqId)
        }
    }

    override suspend fun updateMemorySettings(
        request: BackendMemorySettingsPatchRequestDto
    ): YuzinBackendResult<BackendMemorySettingsResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.updateMemorySettings(auth, appCheck, reqId, request)
        }
    }

    override suspend fun listMemoryItems(
        memoryType: String?,
        includeInactive: Boolean
    ): YuzinBackendResult<BackendMemoryListResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getMemoryItems(auth, appCheck, reqId, memoryType, includeInactive)
        }
    }

    override suspend fun createMemoryItem(
        request: BackendMemoryCreateRequestDto
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.createMemoryItem(auth, appCheck, reqId, request)
        }
    }

    override suspend fun updateMemoryItem(
        memoryId: String,
        request: BackendMemoryPatchRequestDto
    ): YuzinBackendResult<BackendMemoryItemResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.updateMemoryItem(auth, appCheck, reqId, memoryId, request)
        }
    }

    override suspend fun deleteMemoryItem(
        memoryId: String,
        hardDelete: Boolean
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.deleteMemoryItem(auth, appCheck, reqId, memoryId, hardDelete)
        }
    }

    override suspend fun extractMemories(
        request: BackendMemoryExtractRequestDto
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.extractMemories(auth, appCheck, reqId, request)
        }
    }

    override suspend fun retrieveMemories(
        request: BackendMemoryRetrieveRequestDto
    ): YuzinBackendResult<BackendMemoryRetrieveResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.retrieveMemories(auth, appCheck, reqId, request)
        }
    }

    override suspend fun listMemoryCandidates(): YuzinBackendResult<BackendMemoryCandidatesResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getMemoryCandidates(auth, appCheck, reqId)
        }
    }

    override suspend fun approveMemoryCandidate(
        candidateId: String,
        request: BackendMemoryApproveCandidateRequestDto
    ): YuzinBackendResult<BackendMemoryExtractionOutcomeDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.approveMemoryCandidate(auth, appCheck, reqId, candidateId, request)
        }
    }

    override suspend fun rejectMemoryCandidate(
        candidateId: String
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.rejectMemoryCandidate(auth, appCheck, reqId, candidateId)
        }
    }

    override suspend fun listMemoryConflicts(): YuzinBackendResult<BackendMemoryConflictsResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.getMemoryConflicts(auth, appCheck, reqId)
        }
    }

    override suspend fun resolveMemoryConflict(
        conflictId: String,
        resolution: String
    ): YuzinBackendResult<BackendMemoryGenericActionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.resolveMemoryConflict(auth, appCheck, reqId, conflictId, BackendMemoryResolveConflictRequestDto(resolution))
        }
    }

    override suspend fun clearAllBackendMemories(): YuzinBackendResult<BackendMemoryGenericActionResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.clearAllBackendMemories(auth, appCheck, reqId)
        }
    }

    override suspend fun evaluateMemory(
        datasetVersion: String
    ): YuzinBackendResult<BackendMemoryEvalResponseDto> {
        val reqId = generateRequestId()
        return executeAuthenticated(reqId) { service, auth, appCheck ->
            service.evaluateMemory(auth, appCheck, reqId, BackendMemoryEvalRequestDto(datasetVersion))
        }
    }

    private suspend fun <T> executeUnauthenticated(
        requestIdHint: String,
        call: suspend (YuzinBackendApiService) -> Response<T>
    ): YuzinBackendResult<T> {
        val service = apiService
            ?: return YuzinBackendResult.NotConfigured(
                (config.validateEndpoint() as? EndpointValidationResult.Invalid)?.reason
                    ?: "Backend URL is not configured."
            )
        if (!isNetworkOnline()) {
            return YuzinBackendResult.Offline(
                message = "Device is offline; backend request skipped.",
                requestId = requestIdHint
            )
        }
        return runSafeCall(requestIdHint) { call(service) }
    }

    private suspend fun <T> executeAuthenticated(
        requestIdHint: String,
        call: suspend (YuzinBackendApiService, String, String?) -> Response<T>
    ): YuzinBackendResult<T> {
        val service = apiService
            ?: return YuzinBackendResult.NotConfigured(
                (config.validateEndpoint() as? EndpointValidationResult.Invalid)?.reason
                    ?: "Backend URL is not configured."
            )
        if (!isNetworkOnline()) {
            return YuzinBackendResult.Offline(
                message = "Device is offline; backend request cannot reach network.",
                requestId = requestIdHint
            )
        }
        val idToken = credentials.getFirebaseIdToken(false)
            ?: return YuzinBackendResult.Unauthorized(
                code = "MISSING_FIREBASE_SESSION",
                message = "Sign in with Google is required before calling protected backend routes.",
                requestId = requestIdHint
            )
        val appCheckToken = credentials.getAppCheckToken(false)
        return runSafeCall(requestIdHint) {
            call(service, "Bearer $idToken", appCheckToken)
        }
    }

    private suspend fun <T> runSafeCall(
        requestIdHint: String,
        block: suspend () -> Response<T>
    ): YuzinBackendResult<T> {
        return try {
            val response = block()
            val reqId = response.headers()["X-Request-Id"] ?: requestIdHint
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    YuzinBackendResult.Success(body, reqId)
                } else {
                    YuzinBackendResult.ServerError(
                        httpStatus = response.code(),
                        code = "EMPTY_RESPONSE_BODY",
                        message = "Backend returned an empty response body.",
                        retryable = false,
                        requestId = reqId
                    )
                }
            } else {
                mapHttpError(response, reqId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            YuzinBackendResult.Timeout("Backend request timed out before completion.", requestIdHint)
        } catch (e: IOException) {
            YuzinBackendResult.Offline(
                MemoryPrivacyFilter.redactTechnicalError(e.message ?: "Network I/O error"),
                requestIdHint
            )
        } catch (e: Exception) {
            YuzinBackendResult.ServerError(
                httpStatus = 500,
                code = "CLIENT_MAPPING_ERROR",
                message = MemoryPrivacyFilter.redactTechnicalError(
                    e.message ?: "Unexpected backend client failure."
                ),
                retryable = false,
                requestId = requestIdHint
            )
        }
    }

    private fun <T> mapHttpError(response: Response<T>, requestIdHeader: String?): YuzinBackendResult<T> {
        val rawErrBody = try {
            response.errorBody()?.string().orEmpty()
        } catch (_: Exception) {
            ""
        }
        val parsed = if (rawErrBody.isNotBlank()) {
            try {
                errorEnvelopeAdapter.fromJson(rawErrBody)?.error
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }
        val code = parsed?.code ?: "HTTP_${response.code()}"
        val safeMsg = MemoryPrivacyFilter.redactTechnicalError(
            parsed?.message?.ifBlank { response.message() } ?: response.message().ifBlank { "Backend request failed." }
        )
        val reqId = parsed?.requestId ?: requestIdHeader
        val retryAfter = response.headers()["Retry-After"]?.toIntOrNull()

        return when (response.code()) {
            401 -> YuzinBackendResult.Unauthorized(code, safeMsg, reqId)
            403 -> YuzinBackendResult.Forbidden(code, safeMsg, reqId)
            400, 413, 422 -> YuzinBackendResult.ValidationFailed(code, safeMsg, reqId)
            429 -> YuzinBackendResult.RateLimited(code, safeMsg, retryAfter, reqId)
            504 -> YuzinBackendResult.Timeout(safeMsg, reqId)
            else -> YuzinBackendResult.ServerError(
                httpStatus = response.code(),
                code = code,
                message = safeMsg,
                retryable = parsed?.retryable ?: (response.code() in 500..599),
                requestId = reqId
            )
        }
    }
}
