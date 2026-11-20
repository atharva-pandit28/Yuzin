package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.SyncConflictEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountSyncDao {
    @Query("SELECT * FROM owner_profiles WHERE ownerId = :ownerId LIMIT 1")
    suspend fun getOwnerProfileSnapshot(ownerId: String): OwnerProfileSnapshot?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOwnerProfileSnapshot(snapshot: OwnerProfileSnapshot)

    @Query("DELETE FROM owner_profiles WHERE ownerId = :ownerId")
    suspend fun deleteOwnerProfileSnapshot(ownerId: String)

    @Query("SELECT * FROM sync_conflicts WHERE ownerId = :ownerId ORDER BY detectedAt DESC")
    fun getConflictsForOwner(ownerId: String): Flow<List<SyncConflictEntity>>

    @Query("SELECT * FROM sync_conflicts WHERE ownerId = :ownerId ORDER BY detectedAt DESC")
    suspend fun getConflictsForOwnerSync(ownerId: String): List<SyncConflictEntity>

    @Query("SELECT * FROM sync_conflicts WHERE conflictId = :conflictId LIMIT 1")
    suspend fun getConflictById(conflictId: String): SyncConflictEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConflict(conflict: SyncConflictEntity)

    @Query("DELETE FROM sync_conflicts WHERE conflictId = :conflictId")
    suspend fun deleteConflict(conflictId: String)

    @Query("DELETE FROM sync_conflicts WHERE ownerId = :ownerId")
    suspend fun clearConflictsForOwner(ownerId: String)
}
