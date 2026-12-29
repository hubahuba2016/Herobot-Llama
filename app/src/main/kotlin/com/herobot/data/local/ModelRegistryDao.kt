package com.herobot.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ModelRegistryDao {

    @Query("SELECT * FROM managed_models ORDER BY priority ASC, displayName ASC")
    fun observeAllModels(): Flow<List<ManagedModelEntity>>

    @Query("SELECT * FROM managed_models ORDER BY priority ASC, displayName ASC")
    suspend fun getAllModels(): List<ManagedModelEntity>

    @Query("SELECT * FROM managed_models WHERE id = :id LIMIT 1")
    suspend fun getModelById(id: String): ManagedModelEntity?

    @Query("SELECT * FROM managed_models WHERE enabled = 1 ORDER BY priority ASC, displayName ASC")
    suspend fun getEnabledModels(): List<ManagedModelEntity>

    @Query("SELECT * FROM managed_models WHERE inRoundtable = 1 AND enabled = 1 ORDER BY priority ASC, displayName ASC")
    suspend fun getRoundtableModels(): List<ManagedModelEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(models: List<ManagedModelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: ManagedModelEntity)

    @Query("UPDATE managed_models SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE managed_models SET inRoundtable = :inRoundtable WHERE id = :id")
    suspend fun setInRoundtable(id: String, inRoundtable: Boolean)

    @Query("UPDATE managed_models SET priority = :priority WHERE id = :id")
    suspend fun setPriority(id: String, priority: Int)

    @Query("UPDATE managed_models SET status = :status, lastError = :lastError WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, lastError: String?)

    @Query(
        """
        UPDATE managed_models
        SET status = :status,
            lastError = :lastError,
            lastLatencyMs = :latencyMs,
            requestCount = requestCount + 1,
            successCount = successCount + :successDelta,
            lastUsedAtMillis = :timestampMillis
        WHERE id = :id
        """
    )
    suspend fun recordInferenceTelemetry(
        id: String,
        status: String,
        lastError: String?,
        latencyMs: Long?,
        successDelta: Int,
        timestampMillis: Long
    )

    @Query("DELETE FROM managed_models WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomModel(id: String): Int
}
