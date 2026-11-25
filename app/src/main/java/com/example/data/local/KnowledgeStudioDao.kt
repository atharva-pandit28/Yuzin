package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.KnowledgeChunkEntity
import com.example.data.model.KnowledgeDocumentEntity
import com.example.data.model.KnowledgeIngestionJobEntity
import com.example.data.model.LiveInfoSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface KnowledgeStudioDao {

    @Query("SELECT * FROM knowledge_documents WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeDocumentsForOwner(ownerId: String): Flow<List<KnowledgeDocumentEntity>>

    @Query("SELECT * FROM knowledge_documents WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getDocumentsForOwnerSync(ownerId: String): List<KnowledgeDocumentEntity>

    @Query("SELECT * FROM knowledge_documents WHERE docId = :docId LIMIT 1")
    suspend fun getDocumentById(docId: String): KnowledgeDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(entity: KnowledgeDocumentEntity)

    @Query("DELETE FROM knowledge_documents WHERE docId = :docId AND ownerId = :ownerId")
    suspend fun deleteDocumentById(docId: String, ownerId: String)

    @Query("SELECT * FROM knowledge_chunks WHERE ownerId = :ownerId ORDER BY docId, ordinal ASC")
    fun observeChunksForOwner(ownerId: String): Flow<List<KnowledgeChunkEntity>>

    @Query("SELECT * FROM knowledge_chunks WHERE ownerId = :ownerId AND isPublishedToIndex = 1 ORDER BY updatedAt DESC")
    fun observePublishedChunksForOwner(ownerId: String): Flow<List<KnowledgeChunkEntity>>

    @Query("SELECT * FROM knowledge_chunks WHERE ownerId = :ownerId ORDER BY docId, ordinal ASC")
    suspend fun getChunksForOwnerSync(ownerId: String): List<KnowledgeChunkEntity>

    @Query("SELECT * FROM knowledge_chunks WHERE ownerId = :ownerId AND isPublishedToIndex = 1")
    suspend fun getPublishedChunksForOwnerSync(ownerId: String): List<KnowledgeChunkEntity>

    @Query("SELECT * FROM knowledge_chunks WHERE docId = :docId AND ownerId = :ownerId ORDER BY ordinal ASC")
    suspend fun getChunksForDocumentSync(docId: String, ownerId: String): List<KnowledgeChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunks(entities: List<KnowledgeChunkEntity>)

    @Query("DELETE FROM knowledge_chunks WHERE docId = :docId AND ownerId = :ownerId")
    suspend fun deleteChunksForDocument(docId: String, ownerId: String)

    @Query(
        """UPDATE knowledge_chunks
           SET approvalStatus = :approvalStatus, isPublishedToIndex = :published, updatedAt = :updatedAt
           WHERE docId = :docId AND ownerId = :ownerId"""
    )
    suspend fun updateChunksApprovalForDocument(
        docId: String,
        ownerId: String,
        approvalStatus: String,
        published: Boolean,
        updatedAt: Long
    )

    @Query("SELECT * FROM knowledge_ingestion_jobs WHERE ownerId = :ownerId ORDER BY startedAt DESC LIMIT 100")
    fun observeJobsForOwner(ownerId: String): Flow<List<KnowledgeIngestionJobEntity>>

    @Query("SELECT * FROM knowledge_ingestion_jobs WHERE ownerId = :ownerId ORDER BY startedAt DESC LIMIT 100")
    suspend fun getJobsForOwnerSync(ownerId: String): List<KnowledgeIngestionJobEntity>

    @Query("SELECT * FROM knowledge_ingestion_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJobById(jobId: String): KnowledgeIngestionJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(entity: KnowledgeIngestionJobEntity)

    @Query("DELETE FROM knowledge_ingestion_jobs WHERE docId = :docId AND ownerId = :ownerId")
    suspend fun deleteJobsForDocument(docId: String, ownerId: String)

    @Query("SELECT * FROM live_info_sources WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeLiveSourcesForOwner(ownerId: String): Flow<List<LiveInfoSourceEntity>>

    @Query("SELECT * FROM live_info_sources WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getLiveSourcesForOwnerSync(ownerId: String): List<LiveInfoSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLiveSource(entity: LiveInfoSourceEntity)

    @Query("DELETE FROM live_info_sources WHERE sourceId = :sourceId AND ownerId = :ownerId")
    suspend fun deleteLiveSource(sourceId: String, ownerId: String)
}
