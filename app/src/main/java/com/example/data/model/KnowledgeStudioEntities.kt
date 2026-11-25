package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeChunkRecord
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.knowledge.studio.KnowledgeIngestionJobRecord
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.LiveInfoSourceRecord
import com.example.domain.knowledge.studio.PipelineJobStatus
import com.example.domain.knowledge.studio.PipelineStage
import com.example.domain.knowledge.studio.QualitySeverity
import com.example.domain.knowledge.studio.QualityValidationIssue
import com.example.domain.knowledge.studio.SourceReliabilityTier
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import org.json.JSONArray
import org.json.JSONObject

@Entity(
    tableName = "knowledge_documents",
    indices = [
        Index(value = ["ownerId", "approvalStatus"]),
        Index(value = ["ownerId", "contentHashSha256"])
    ]
)
data class KnowledgeDocumentEntity(
    @PrimaryKey val docId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val title: String,
    val source: String,
    val authorOrPublisher: String?,
    val publicationDate: String?,
    val importDateMillis: Long,
    val language: String,
    val domainTitle: String,
    val mappedKnowledgeDomain: String,
    val topic: String,
    val license: String,
    val provenance: String,
    val fileFormat: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val contentHashSha256: String,
    val extractedCharCount: Int,
    val chunkCount: Int,
    val qualityScore: Float,
    val reliabilityTier: String,
    val validationIssuesJson: String,
    val approvalStatus: String,
    val latestStage: String,
    val pipelineStatus: String,
    val errorMessage: String?,
    val privacyClassification: String,
    val privateConversationOptInConfirmed: Boolean,
    val duplicateOfDocId: String?,
    val duplicateSimilarity: Float,
    val trainingExportEligible: Boolean,
    val summaryExcerpt: String,
    val createdAt: Long,
    val updatedAt: Long,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY
) {
    fun toDomain(): KnowledgeDocumentRecord {
        val domainEnum = try {
            KnowledgeDomain.valueOf(mappedKnowledgeDomain)
        } catch (_: Exception) {
            KnowledgeDomain.EVERYDAY_PRACTICAL
        }
        val tierEnum = try {
            SourceReliabilityTier.valueOf(reliabilityTier)
        } catch (_: Exception) {
            SourceReliabilityTier.UNVERIFIED
        }
        val approvalEnum = try {
            KnowledgeApprovalStatus.valueOf(approvalStatus)
        } catch (_: Exception) {
            KnowledgeApprovalStatus.PENDING_APPROVAL
        }
        val stageEnum = try {
            PipelineStage.valueOf(latestStage)
        } catch (_: Exception) {
            PipelineStage.DOCUMENT_ACQUISITION
        }
        val pipeStatusEnum = try {
            PipelineJobStatus.valueOf(pipelineStatus)
        } catch (_: Exception) {
            PipelineJobStatus.COMPLETED
        }
        val formatEnum = try {
            DatasetFormat.valueOf(fileFormat)
        } catch (_: Exception) {
            DatasetFormat.TXT
        }
        val privacyEnum = try {
            PrivacyClassification.valueOf(privacyClassification)
        } catch (_: Exception) {
            PrivacyClassification.PUBLIC_OPEN
        }
        return KnowledgeDocumentRecord(
            docId = docId,
            ownerId = ownerId,
            datasetId = datasetId,
            datasetVersion = datasetVersion,
            title = title,
            source = source,
            authorOrPublisher = authorOrPublisher,
            publicationDate = publicationDate,
            importDateMillis = importDateMillis,
            language = language,
            domainTitle = domainTitle,
            mappedKnowledgeDomain = domainEnum,
            topic = topic,
            license = license,
            provenance = provenance,
            fileFormat = formatEnum,
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            contentHashSha256 = contentHashSha256,
            extractedCharCount = extractedCharCount,
            chunkCount = chunkCount,
            qualityScore = qualityScore,
            reliabilityTier = tierEnum,
            validationIssues = decodeIssues(validationIssuesJson),
            approvalStatus = approvalEnum,
            latestStage = stageEnum,
            pipelineStatus = pipeStatusEnum,
            errorMessage = errorMessage,
            privacyClassification = privacyEnum,
            privateConversationOptInConfirmed = privateConversationOptInConfirmed,
            duplicateOfDocId = duplicateOfDocId,
            duplicateSimilarity = duplicateSimilarity,
            trainingExportEligible = trainingExportEligible,
            summaryExcerpt = summaryExcerpt,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(
            record: KnowledgeDocumentRecord,
            syncStatus: String = SyncRecordStatus.LOCAL_ONLY
        ): KnowledgeDocumentEntity = KnowledgeDocumentEntity(
            docId = record.docId,
            ownerId = record.ownerId,
            datasetId = record.datasetId,
            datasetVersion = record.datasetVersion,
            title = record.title,
            source = record.source,
            authorOrPublisher = record.authorOrPublisher,
            publicationDate = record.publicationDate,
            importDateMillis = record.importDateMillis,
            language = record.language,
            domainTitle = record.domainTitle,
            mappedKnowledgeDomain = record.mappedKnowledgeDomain.name,
            topic = record.topic,
            license = record.license,
            provenance = record.provenance,
            fileFormat = record.fileFormat.name,
            fileName = record.fileName,
            fileSizeBytes = record.fileSizeBytes,
            contentHashSha256 = record.contentHashSha256,
            extractedCharCount = record.extractedCharCount,
            chunkCount = record.chunkCount,
            qualityScore = record.qualityScore,
            reliabilityTier = record.reliabilityTier.name,
            validationIssuesJson = encodeIssues(record.validationIssues),
            approvalStatus = record.approvalStatus.name,
            latestStage = record.latestStage.name,
            pipelineStatus = record.pipelineStatus.name,
            errorMessage = record.errorMessage,
            privacyClassification = record.privacyClassification.name,
            privateConversationOptInConfirmed = record.privateConversationOptInConfirmed,
            duplicateOfDocId = record.duplicateOfDocId,
            duplicateSimilarity = record.duplicateSimilarity,
            trainingExportEligible = record.trainingExportEligible,
            summaryExcerpt = record.summaryExcerpt,
            createdAt = record.createdAt,
            updatedAt = record.updatedAt,
            syncStatus = syncStatus
        )

        private fun encodeIssues(list: List<QualityValidationIssue>): String {
            val arr = JSONArray()
            list.forEach {
                arr.put(
                    JSONObject()
                        .put("code", it.code)
                        .put("severity", it.severity.name)
                        .put("message", it.message)
                )
            }
            return arr.toString()
        }

        private fun decodeIssues(raw: String): List<QualityValidationIssue> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val sev = try {
                            QualitySeverity.valueOf(obj.optString("severity", "INFO"))
                        } catch (_: Exception) {
                            QualitySeverity.INFO
                        }
                        add(
                            QualityValidationIssue(
                                code = obj.optString("code", ""),
                                severity = sev,
                                message = obj.optString("message", "")
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Entity(
    tableName = "knowledge_chunks",
    indices = [
        Index(value = ["ownerId", "isPublishedToIndex"]),
        Index(value = ["docId"])
    ]
)
data class KnowledgeChunkEntity(
    @PrimaryKey val chunkId: String,
    val docId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val ordinal: Int,
    val sectionTitle: String,
    val content: String,
    val contentHashSha256: String,
    val domainTitle: String,
    val mappedKnowledgeDomain: String,
    val language: String,
    val sourceLabel: String,
    val authorOrPublisher: String?,
    val publicationDate: String?,
    val importDateMillis: Long,
    val keywordsJson: String,
    val confidenceScore: Float,
    val reliabilityScore: Float,
    val approvalStatus: String,
    val isPublishedToIndex: Boolean,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): KnowledgeChunkRecord {
        val domainEnum = try {
            KnowledgeDomain.valueOf(mappedKnowledgeDomain)
        } catch (_: Exception) {
            KnowledgeDomain.EVERYDAY_PRACTICAL
        }
        val approvalEnum = try {
            KnowledgeApprovalStatus.valueOf(approvalStatus)
        } catch (_: Exception) {
            KnowledgeApprovalStatus.PENDING_APPROVAL
        }
        return KnowledgeChunkRecord(
            chunkId = chunkId,
            docId = docId,
            ownerId = ownerId,
            datasetId = datasetId,
            datasetVersion = datasetVersion,
            ordinal = ordinal,
            sectionTitle = sectionTitle,
            content = content,
            contentHashSha256 = contentHashSha256,
            domainTitle = domainTitle,
            mappedKnowledgeDomain = domainEnum,
            language = language,
            sourceLabel = sourceLabel,
            authorOrPublisher = authorOrPublisher,
            publicationDate = publicationDate,
            importDateMillis = importDateMillis,
            keywords = decodeStringArray(keywordsJson),
            confidenceScore = confidenceScore,
            reliabilityScore = reliabilityScore,
            approvalStatus = approvalEnum,
            isPublishedToIndex = isPublishedToIndex,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(record: KnowledgeChunkRecord): KnowledgeChunkEntity = KnowledgeChunkEntity(
            chunkId = record.chunkId,
            docId = record.docId,
            ownerId = record.ownerId,
            datasetId = record.datasetId,
            datasetVersion = record.datasetVersion,
            ordinal = record.ordinal,
            sectionTitle = record.sectionTitle,
            content = record.content,
            contentHashSha256 = record.contentHashSha256,
            domainTitle = record.domainTitle,
            mappedKnowledgeDomain = record.mappedKnowledgeDomain.name,
            language = record.language,
            sourceLabel = record.sourceLabel,
            authorOrPublisher = record.authorOrPublisher,
            publicationDate = record.publicationDate,
            importDateMillis = record.importDateMillis,
            keywordsJson = encodeStringArray(record.keywords),
            confidenceScore = record.confidenceScore,
            reliabilityScore = record.reliabilityScore,
            approvalStatus = record.approvalStatus.name,
            isPublishedToIndex = record.isPublishedToIndex,
            createdAt = record.createdAt,
            updatedAt = record.updatedAt
        )

        private fun encodeStringArray(values: List<String>): String =
            JSONArray().apply { values.forEach { put(it) } }.toString()

        private fun decodeStringArray(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i, "")
                        if (s.isNotBlank()) add(s)
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Entity(
    tableName = "knowledge_ingestion_jobs",
    indices = [Index(value = ["ownerId", "updatedAt"])]
)
data class KnowledgeIngestionJobEntity(
    @PrimaryKey val jobId: String,
    val ownerId: String,
    val docId: String,
    val datasetId: String,
    val fileName: String,
    val fileFormat: String,
    val fileSizeBytes: Long,
    val currentStage: String,
    val stageStatusesJson: String,
    val progressPercent: Int,
    val status: String,
    val errorMessage: String?,
    val retryCount: Int,
    val startedAt: Long,
    val completedAt: Long?,
    val updatedAt: Long
) {
    fun toDomain(): KnowledgeIngestionJobRecord {
        val fmt = try { DatasetFormat.valueOf(fileFormat) } catch (_: Exception) { DatasetFormat.TXT }
        val stg = try { PipelineStage.valueOf(currentStage) } catch (_: Exception) { PipelineStage.DOCUMENT_ACQUISITION }
        val st = try { PipelineJobStatus.valueOf(status) } catch (_: Exception) { PipelineJobStatus.QUEUED }
        val map = linkedMapOf<PipelineStage, String>()
        if (stageStatusesJson.isNotBlank()) {
            try {
                val obj = JSONObject(stageStatusesJson)
                obj.keys().forEach { k ->
                    val ps = try { PipelineStage.valueOf(k) } catch (_: Exception) { null }
                    if (ps != null) map[ps] = obj.optString(k, "")
                }
            } catch (_: Exception) {
            }
        }
        return KnowledgeIngestionJobRecord(
            jobId = jobId,
            ownerId = ownerId,
            docId = docId,
            datasetId = datasetId,
            fileName = fileName,
            fileFormat = fmt,
            fileSizeBytes = fileSizeBytes,
            currentStage = stg,
            stageStatuses = map,
            progressPercent = progressPercent,
            status = st,
            errorMessage = errorMessage,
            retryCount = retryCount,
            startedAt = startedAt,
            completedAt = completedAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(record: KnowledgeIngestionJobRecord): KnowledgeIngestionJobEntity {
            val mapObj = JSONObject()
            record.stageStatuses.forEach { (k, v) -> mapObj.put(k.name, v) }
            return KnowledgeIngestionJobEntity(
                jobId = record.jobId,
                ownerId = record.ownerId,
                docId = record.docId,
                datasetId = record.datasetId,
                fileName = record.fileName,
                fileFormat = record.fileFormat.name,
                fileSizeBytes = record.fileSizeBytes,
                currentStage = record.currentStage.name,
                stageStatusesJson = mapObj.toString(),
                progressPercent = record.progressPercent,
                status = record.status.name,
                errorMessage = record.errorMessage,
                retryCount = record.retryCount,
                startedAt = record.startedAt,
                completedAt = record.completedAt,
                updatedAt = record.updatedAt
            )
        }
    }
}

@Entity(
    tableName = "live_info_sources",
    indices = [Index(value = ["ownerId", "updatedAt"])]
)
data class LiveInfoSourceEntity(
    @PrimaryKey val sourceId: String,
    val ownerId: String,
    val name: String,
    val category: String,
    val endpointBaseUrl: String,
    val licenseAndTerms: String,
    val refreshIntervalMinutes: Int,
    val rateLimitPerHour: Int,
    val freshnessSlaMinutes: Int,
    val requiresApiKey: Boolean,
    val status: String,
    val statusNote: String,
    val lastSyncAttemptAt: Long?,
    val updateHistoryJson: String,
    val createdAt: Long,
    val updatedAt: Long,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY
) {
    fun toDomain(): LiveInfoSourceRecord {
        val cat = try { LiveFeedCategory.valueOf(category) } catch (_: Exception) { LiveFeedCategory.PUBLIC_RESEARCH_API }
        val st = try { LiveFeedStatus.valueOf(status) } catch (_: Exception) { LiveFeedStatus.NOT_CONNECTED }
        val history = try {
            val arr = JSONArray(updateHistoryJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotBlank()) add(s)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        return LiveInfoSourceRecord(
            sourceId = sourceId,
            ownerId = ownerId,
            name = name,
            category = cat,
            endpointBaseUrl = endpointBaseUrl,
            licenseAndTerms = licenseAndTerms,
            refreshIntervalMinutes = refreshIntervalMinutes,
            rateLimitPerHour = rateLimitPerHour,
            freshnessSlaMinutes = freshnessSlaMinutes,
            requiresApiKey = requiresApiKey,
            status = st,
            statusNote = statusNote,
            lastSyncAttemptAt = lastSyncAttemptAt,
            updateHistory = history,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(
            record: LiveInfoSourceRecord,
            syncStatus: String = SyncRecordStatus.LOCAL_ONLY
        ): LiveInfoSourceEntity {
            val arr = JSONArray().apply { record.updateHistory.forEach { put(it) } }
            return LiveInfoSourceEntity(
                sourceId = record.sourceId,
                ownerId = record.ownerId,
                name = record.name,
                category = record.category.name,
                endpointBaseUrl = record.endpointBaseUrl,
                licenseAndTerms = record.licenseAndTerms,
                refreshIntervalMinutes = record.refreshIntervalMinutes,
                rateLimitPerHour = record.rateLimitPerHour,
                freshnessSlaMinutes = record.freshnessSlaMinutes,
                requiresApiKey = record.requiresApiKey,
                status = record.status.name,
                statusNote = record.statusNote,
                lastSyncAttemptAt = record.lastSyncAttemptAt,
                updateHistoryJson = arr.toString(),
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                syncStatus = syncStatus
            )
        }
    }
}
