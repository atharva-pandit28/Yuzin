package com.example.domain.backend

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface YuzinBackendApiService {
    @GET("health")
    suspend fun getHealth(
        @Header("X-Request-Id") requestId: String
    ): Response<BackendHealthResponseDto>

    @GET("ready")
    suspend fun getReadiness(
        @Header("X-Request-Id") requestId: String
    ): Response<BackendReadinessResponseDto>

    @GET("v1/providers")
    suspend fun getProviders(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendProvidersResponseDto>

    @GET("v1/usage")
    suspend fun getUsageSummary(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendUsageSummaryDto>

    @POST("v1/conversations/generate")
    suspend fun generateConversation(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendGenerateRequestDto
    ): Response<BackendGenerateResponseDto>

    @GET("v1/evaluations/datasets")
    suspend fun getEvalDatasets(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendEvalDatasetsResponseDto>

    @POST("v1/evaluations/run")
    suspend fun runEvaluation(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendEvalRunRequestDto
    ): Response<BackendEvalRunDto>

    @GET("v1/evaluations/runs")
    suspend fun getEvalRuns(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendEvalRunsListResponseDto>

    @DELETE("v1/evaluations/runs")
    suspend fun deleteEvalRuns(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendEvalDeleteRunsResponseDto>

    @POST("v1/evaluations/reliability")
    suspend fun runReliabilitySuite(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendEvalReliabilityRequestDto
    ): Response<BackendEvalReliabilityReportDto>

    @GET("v1/evaluations/compare")
    suspend fun compareProviders(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Query("dataset_version") datasetVersion: String,
        @Query("split") split: String
    ): Response<BackendEvalComparisonReportDto>

    @GET("v1/evaluations/policy")
    suspend fun getEvalPolicy(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendEvalPolicyResponseDto>

    @POST("v1/evaluations/policy/approve")
    suspend fun submitEvalApproval(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendEvalApprovalRequestDto
    ): Response<BackendEvalApproveResponseDto>

    @GET("v1/knowledge/status")
    suspend fun getKnowledgeStatus(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendKnowledgeStatusDto>

    @GET("v1/knowledge/collections")
    suspend fun getKnowledgeCollections(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendKnowledgeCollectionsListResponseDto>

    @POST("v1/knowledge/collections")
    suspend fun createKnowledgeCollection(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendKnowledgeCollectionMutationRequestDto
    ): Response<BackendKnowledgeCollectionResponseDto>

    @PATCH("v1/knowledge/collections/{collection_id}")
    suspend fun renameKnowledgeCollection(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("collection_id") collectionId: String,
        @Body request: BackendKnowledgeCollectionMutationRequestDto
    ): Response<BackendKnowledgeCollectionResponseDto>

    @DELETE("v1/knowledge/collections/{collection_id}")
    suspend fun deleteKnowledgeCollection(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("collection_id") collectionId: String,
        @Query("delete_documents") deleteDocuments: Boolean = false
    ): Response<BackendKnowledgeDeleteCollectionResponseDto>

    @GET("v1/knowledge/documents")
    suspend fun getKnowledgeDocuments(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Query("collection_id") collectionId: String? = null
    ): Response<BackendKnowledgeDocumentsListResponseDto>

    @POST("v1/knowledge/documents/ingest")
    suspend fun ingestKnowledgeDocument(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendKnowledgeIngestRequestDto
    ): Response<BackendKnowledgeIngestResponseDto>

    @POST("v1/knowledge/documents/{doc_id}/reindex")
    suspend fun reindexKnowledgeDocument(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("doc_id") docId: String
    ): Response<BackendKnowledgeIngestResponseDto>

    @DELETE("v1/knowledge/documents/{doc_id}")
    suspend fun deleteKnowledgeDocument(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("doc_id") docId: String
    ): Response<BackendKnowledgeDeleteDocumentResponseDto>

    @POST("v1/knowledge/search")
    suspend fun searchKnowledge(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendKnowledgeSearchRequestDto
    ): Response<BackendKnowledgeSearchResponseDto>

    @POST("v1/knowledge/query")
    suspend fun queryKnowledgeGrounded(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendKnowledgeSearchRequestDto
    ): Response<BackendKnowledgeGroundedQueryResponseDto>

    @POST("v1/knowledge/evaluate")
    suspend fun evaluateKnowledge(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendKnowledgeEvalRequestDto
    ): Response<BackendKnowledgeEvalResponseDto>

    @GET("v1/memory/status")
    suspend fun getMemoryStatus(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendMemoryStatusDto>

    @GET("v1/memory/settings")
    suspend fun getMemorySettings(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendMemorySettingsResponseDto>

    @PATCH("v1/memory/settings")
    suspend fun updateMemorySettings(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendMemorySettingsPatchRequestDto
    ): Response<BackendMemorySettingsResponseDto>

    @GET("v1/memory/items")
    suspend fun getMemoryItems(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Query("memory_type") memoryType: String? = null,
        @Query("include_inactive") includeInactive: Boolean = false
    ): Response<BackendMemoryListResponseDto>

    @POST("v1/memory/items")
    suspend fun createMemoryItem(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendMemoryCreateRequestDto
    ): Response<BackendMemoryExtractionOutcomeDto>

    @PATCH("v1/memory/items/{memory_id}")
    suspend fun updateMemoryItem(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("memory_id") memoryId: String,
        @Body request: BackendMemoryPatchRequestDto
    ): Response<BackendMemoryItemResponseDto>

    @DELETE("v1/memory/items/{memory_id}")
    suspend fun deleteMemoryItem(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("memory_id") memoryId: String,
        @Query("hard_delete") hardDelete: Boolean = true
    ): Response<BackendMemoryGenericActionResponseDto>

    @POST("v1/memory/extract")
    suspend fun extractMemories(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendMemoryExtractRequestDto
    ): Response<BackendMemoryExtractionOutcomeDto>

    @POST("v1/memory/retrieve")
    suspend fun retrieveMemories(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendMemoryRetrieveRequestDto
    ): Response<BackendMemoryRetrieveResponseDto>

    @GET("v1/memory/candidates")
    suspend fun getMemoryCandidates(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendMemoryCandidatesResponseDto>

    @POST("v1/memory/candidates/{candidate_id}/approve")
    suspend fun approveMemoryCandidate(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("candidate_id") candidateId: String,
        @Body request: BackendMemoryApproveCandidateRequestDto
    ): Response<BackendMemoryExtractionOutcomeDto>

    @POST("v1/memory/candidates/{candidate_id}/reject")
    suspend fun rejectMemoryCandidate(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("candidate_id") candidateId: String
    ): Response<BackendMemoryGenericActionResponseDto>

    @GET("v1/memory/conflicts")
    suspend fun getMemoryConflicts(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendMemoryConflictsResponseDto>

    @POST("v1/memory/conflicts/{conflict_id}/resolve")
    suspend fun resolveMemoryConflict(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Path("conflict_id") conflictId: String,
        @Body request: BackendMemoryResolveConflictRequestDto
    ): Response<BackendMemoryGenericActionResponseDto>

    @DELETE("v1/memory/all")
    suspend fun clearAllBackendMemories(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String
    ): Response<BackendMemoryGenericActionResponseDto>

    @POST("v1/memory/evaluate")
    suspend fun evaluateMemory(
        @Header("Authorization") authorization: String,
        @Header("X-Firebase-AppCheck") appCheckToken: String?,
        @Header("X-Request-Id") requestId: String,
        @Body request: BackendMemoryEvalRequestDto
    ): Response<BackendMemoryEvalResponseDto>
}
