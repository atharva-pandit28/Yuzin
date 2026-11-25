package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.RegisteredModelEntity
import com.example.data.model.TrainingAuditEventEntity
import com.example.data.model.TrainingBudgetPolicyEntity
import com.example.data.model.TrainingDatasetEntity
import com.example.data.model.TrainingJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingLabDao {

    @Query("SELECT * FROM training_datasets WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeDatasetsForOwner(ownerId: String): Flow<List<TrainingDatasetEntity>>

    @Query("SELECT * FROM training_datasets WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getDatasetsForOwnerSync(ownerId: String): List<TrainingDatasetEntity>

    @Query("SELECT * FROM training_datasets WHERE id = :id LIMIT 1")
    suspend fun getDatasetById(id: String): TrainingDatasetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDataset(entity: TrainingDatasetEntity)

    @Query("DELETE FROM training_datasets WHERE id = :id AND ownerId = :ownerId")
    suspend fun deleteDataset(id: String, ownerId: String)

    @Query("SELECT * FROM training_models WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    fun observeModelsForOwner(ownerId: String): Flow<List<RegisteredModelEntity>>

    @Query("SELECT * FROM training_models WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getModelsForOwnerSync(ownerId: String): List<RegisteredModelEntity>

    @Query("SELECT * FROM training_models WHERE modelKey = :modelKey LIMIT 1")
    suspend fun getModelByKey(modelKey: String): RegisteredModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(entity: RegisteredModelEntity)

    @Query("SELECT * FROM training_jobs WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    fun observeJobsForOwner(ownerId: String): Flow<List<TrainingJobEntity>>

    @Query("SELECT * FROM training_jobs WHERE ownerId = :ownerId ORDER BY createdAt DESC")
    suspend fun getJobsForOwnerSync(ownerId: String): List<TrainingJobEntity>

    @Query("SELECT * FROM training_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJobById(jobId: String): TrainingJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(entity: TrainingJobEntity)

    @Query("SELECT * FROM training_budget_policies WHERE ownerId = :ownerId LIMIT 1")
    fun observeBudgetPolicy(ownerId: String): Flow<TrainingBudgetPolicyEntity?>

    @Query("SELECT * FROM training_budget_policies WHERE ownerId = :ownerId LIMIT 1")
    suspend fun getBudgetPolicySync(ownerId: String): TrainingBudgetPolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudgetPolicy(entity: TrainingBudgetPolicyEntity)

    @Query("SELECT * FROM training_audit_events WHERE actorUid = :actorUid ORDER BY timestampMillis DESC LIMIT 100")
    fun observeAuditEventsForActor(actorUid: String): Flow<List<TrainingAuditEventEntity>>

    @Query("SELECT * FROM training_audit_events ORDER BY timestampMillis DESC LIMIT 100")
    suspend fun getAllAuditEventsSync(): List<TrainingAuditEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditEvent(entity: TrainingAuditEventEntity)

    @Query("DELETE FROM training_datasets WHERE ownerId = :ownerId")
    suspend fun clearDatasetsForOwner(ownerId: String)

    @Query("DELETE FROM training_models WHERE ownerId = :ownerId")
    suspend fun clearModelsForOwner(ownerId: String)

    @Query("DELETE FROM training_jobs WHERE ownerId = :ownerId")
    suspend fun clearJobsForOwner(ownerId: String)

    @Query("DELETE FROM training_budget_policies WHERE ownerId = :ownerId")
    suspend fun clearPolicyForOwner(ownerId: String)
}
