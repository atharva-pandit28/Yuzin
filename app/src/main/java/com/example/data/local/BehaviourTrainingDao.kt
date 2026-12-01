package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.BehaviourConsentEntity
import com.example.data.model.BehaviourDatasetEntity
import com.example.data.model.BehaviourExampleEntity
import com.example.data.model.ConversationFeedbackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BehaviourTrainingDao {

    @Query("SELECT * FROM conversation_feedback WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    fun observeFeedbackForOwner(ownerId: String): Flow<List<ConversationFeedbackEntity>>

    @Query("SELECT * FROM conversation_feedback WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    suspend fun getFeedbackForOwnerSync(ownerId: String): List<ConversationFeedbackEntity>

    @Query("SELECT * FROM conversation_feedback WHERE feedbackId = :feedbackId AND ownerId = :ownerId LIMIT 1")
    suspend fun getFeedbackByIdForOwner(feedbackId: String, ownerId: String): ConversationFeedbackEntity?

    @Query("SELECT * FROM conversation_feedback WHERE messageId = :messageId AND ownerId = :ownerId LIMIT 1")
    suspend fun getFeedbackByMessageForOwner(messageId: Long, ownerId: String): ConversationFeedbackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedback(entity: ConversationFeedbackEntity)

    @Query("DELETE FROM conversation_feedback WHERE feedbackId = :feedbackId AND ownerId = :ownerId")
    suspend fun deleteFeedback(feedbackId: String, ownerId: String)

    @Query("DELETE FROM conversation_feedback WHERE ownerId = :ownerId")
    suspend fun clearFeedbackForOwner(ownerId: String)

    @Query("SELECT * FROM behaviour_examples WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeExamplesForOwner(ownerId: String): Flow<List<BehaviourExampleEntity>>

    @Query("SELECT * FROM behaviour_examples WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getExamplesForOwnerSync(ownerId: String): List<BehaviourExampleEntity>

    @Query("SELECT * FROM behaviour_examples WHERE ownerId = :ownerId AND reviewStatus = 'APPROVED' AND exportEligible = 1 ORDER BY qualityScore DESC, updatedAt DESC")
    suspend fun getApprovedExamplesForOwnerSync(ownerId: String): List<BehaviourExampleEntity>

    @Query("SELECT * FROM behaviour_examples WHERE exampleId = :exampleId AND ownerId = :ownerId LIMIT 1")
    suspend fun getExampleByIdForOwner(exampleId: String, ownerId: String): BehaviourExampleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExample(entity: BehaviourExampleEntity)

    @Query("DELETE FROM behaviour_examples WHERE exampleId = :exampleId AND ownerId = :ownerId")
    suspend fun deleteExample(exampleId: String, ownerId: String)

    @Query("DELETE FROM behaviour_examples WHERE datasetId = :datasetId AND ownerId = :ownerId")
    suspend fun deleteExamplesForDataset(datasetId: String, ownerId: String)

    @Query("DELETE FROM behaviour_examples WHERE ownerId = :ownerId")
    suspend fun clearExamplesForOwner(ownerId: String)

    @Query("SELECT * FROM behaviour_datasets WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeDatasetsForOwner(ownerId: String): Flow<List<BehaviourDatasetEntity>>

    @Query("SELECT * FROM behaviour_datasets WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getDatasetsForOwnerSync(ownerId: String): List<BehaviourDatasetEntity>

    @Query("SELECT * FROM behaviour_datasets WHERE datasetId = :datasetId AND ownerId = :ownerId LIMIT 1")
    suspend fun getDatasetByIdForOwner(datasetId: String, ownerId: String): BehaviourDatasetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDataset(entity: BehaviourDatasetEntity)

    @Query("DELETE FROM behaviour_datasets WHERE datasetId = :datasetId AND ownerId = :ownerId")
    suspend fun deleteDataset(datasetId: String, ownerId: String)

    @Query("DELETE FROM behaviour_datasets WHERE ownerId = :ownerId")
    suspend fun clearDatasetsForOwner(ownerId: String)

    @Query("SELECT * FROM behaviour_privacy_consent WHERE ownerId = :ownerId LIMIT 1")
    fun observeConsentSettings(ownerId: String): Flow<BehaviourConsentEntity?>

    @Query("SELECT * FROM behaviour_privacy_consent WHERE ownerId = :ownerId LIMIT 1")
    suspend fun getConsentSettingsSync(ownerId: String): BehaviourConsentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConsentSettings(entity: BehaviourConsentEntity)

    @Query("DELETE FROM behaviour_privacy_consent WHERE ownerId = :ownerId")
    suspend fun clearConsentForOwner(ownerId: String)
}
