package com.example.data.local

import androidx.room.*
import com.example.data.model.ProactiveFollowUp
import kotlinx.coroutines.flow.Flow

@Dao
interface ProactiveFollowUpDao {

    @Query("SELECT * FROM proactive_follow_ups WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY isUserApproved DESC, updatedAt DESC")
    fun getFollowUpsForOwner(ownerId: String): Flow<List<ProactiveFollowUp>>

    @Query("SELECT * FROM proactive_follow_ups WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY isUserApproved DESC, updatedAt DESC")
    suspend fun getFollowUpsForOwnerSync(ownerId: String): List<ProactiveFollowUp>

    @Query("SELECT * FROM proactive_follow_ups WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getAllFollowUpsRawForOwnerSync(ownerId: String): List<ProactiveFollowUp>

    @Query("SELECT * FROM proactive_follow_ups WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    suspend fun getAllFollowUpsSync(): List<ProactiveFollowUp>

    @Query(
        """SELECT * FROM proactive_follow_ups
        WHERE ownerId = :ownerId
          AND isDeleted = 0
          AND status IN ('SUGGESTED', 'APPROVED', 'SNOOZED')
        ORDER BY COALESCE(snoozeUntilEpochMillis, suggestedTimeEpochMillis, createdAt) ASC"""
    )
    suspend fun getOpenFollowUpsForOwnerSync(ownerId: String): List<ProactiveFollowUp>

    @Query("SELECT * FROM proactive_follow_ups WHERE id = :id LIMIT 1")
    suspend fun getFollowUpById(id: Long): ProactiveFollowUp?

    @Query("SELECT * FROM proactive_follow_ups WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getFollowUpByCloudId(ownerId: String, cloudId: String): ProactiveFollowUp?

    @Query(
        """SELECT * FROM proactive_follow_ups
        WHERE ownerId = :ownerId
          AND isDeleted = 0
          AND normalizedKey = :normalizedKey
          AND status IN ('SUGGESTED', 'APPROVED', 'SNOOZED', 'CONVERTED_REMINDER', 'CONVERTED_TASK')
        LIMIT 1"""
    )
    suspend fun findDuplicateByKey(normalizedKey: String, ownerId: String): ProactiveFollowUp?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFollowUp(item: ProactiveFollowUp): Long

    @Update
    suspend fun updateFollowUp(item: ProactiveFollowUp)

    @Query("DELETE FROM proactive_follow_ups WHERE id = :id")
    suspend fun deleteFollowUpById(id: Long)

    @Query("DELETE FROM proactive_follow_ups WHERE ownerId = :ownerId")
    suspend fun clearFollowUpsForOwner(ownerId: String)

    @Query("DELETE FROM proactive_follow_ups")
    suspend fun clearAllFollowUps()
}
