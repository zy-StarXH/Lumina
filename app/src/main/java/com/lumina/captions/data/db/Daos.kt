package com.lumina.captions.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY kind ASC, builtInDemo DESC, id ASC")
    fun observeAll(): Flow<List<ProviderEntity>>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ProviderEntity?

    @Query("SELECT * FROM providers WHERE kind = :kind AND isActive = 1 LIMIT 1")
    suspend fun getActive(kind: String): ProviderEntity?

    @Query("SELECT * FROM providers WHERE kind = :kind AND builtInDemo = 1 LIMIT 1")
    suspend fun getDemo(kind: String): ProviderEntity?

    @Query("SELECT * FROM providers")
    suspend fun getAll(): List<ProviderEntity>

    @Query("SELECT COUNT(*) FROM providers")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ProviderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ProviderEntity>): List<Long>

    @Update
    suspend fun update(entity: ProviderEntity)

    @Delete
    suspend fun delete(entity: ProviderEntity)

    @Query("UPDATE providers SET isActive = 0 WHERE kind = :kind")
    suspend fun clearActive(kind: String)

    @Query("UPDATE providers SET isActive = :active WHERE id = :id")
    suspend fun setActiveFlag(id: Long, active: Boolean)

    @Query("UPDATE providers SET backupProviderId = NULL WHERE backupProviderId = :removedId")
    suspend fun clearBackupReferences(removedId: Long)

    @Transaction
    suspend fun activate(id: Long, kind: String) {
        clearActive(kind)
        setActiveFlag(id, true)
    }

    @Transaction
    suspend fun deactivateKind(kind: String) {
        clearActive(kind)
    }
}

@Dao
interface UsageDao {
    @Query("SELECT * FROM usage_records ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<UsageEntity>>

    @Query("SELECT * FROM usage_records ORDER BY timestamp DESC")
    suspend fun getAll(): List<UsageEntity>

    @Query("SELECT COALESCE(SUM(costUsd), 0) FROM usage_records WHERE timestamp >= :since")
    suspend fun getCostSince(since: Long): Double

    @Insert
    suspend fun insert(entity: UsageEntity): Long

    @Query("DELETE FROM usage_records")
    suspend fun clear()

    @Query("DELETE FROM usage_records WHERE timestamp < :before")
    suspend fun deleteBefore(before: Long)
}

@Dao
interface VideoTaskDao {
    @Query("SELECT * FROM video_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VideoTaskEntity>>

    @Query("SELECT * FROM video_tasks WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<VideoTaskEntity?>

    @Query("SELECT * FROM video_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VideoTaskEntity?

    @Query("SELECT * FROM video_tasks WHERE status IN ('QUEUED', 'RUNNING') ORDER BY createdAt ASC")
    suspend fun getUnfinished(): List<VideoTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: VideoTaskEntity): Long

    @Update
    suspend fun update(entity: VideoTaskEntity)

    @Query("DELETE FROM video_tasks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        "UPDATE video_tasks SET status = :status, errorMessage = :error, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateStatus(id: Long, status: String, error: String?, now: Long)

    @Query("UPDATE video_tasks SET lastPositionMs = :positionMs, updatedAt = :now WHERE id = :id")
    suspend fun updateLastPosition(id: Long, positionMs: Long, now: Long)

    @Query("UPDATE video_tasks SET subtitleOffsetMs = :offsetMs, updatedAt = :now WHERE id = :id")
    suspend fun updateSubtitleOffset(id: Long, offsetMs: Long, now: Long)

    @Query("UPDATE video_tasks SET uri = :uri, sizeBytes = :sizeBytes, updatedAt = :now WHERE id = :id")
    suspend fun updateUri(id: Long, uri: String, sizeBytes: Long, now: Long)
}

@Dao
interface SubtitleCueDao {
    @Query("SELECT * FROM subtitle_cues WHERE taskId = :taskId ORDER BY cueIndex ASC")
    fun observeByTask(taskId: Long): Flow<List<SubtitleCueEntity>>

    @Query("SELECT * FROM subtitle_cues WHERE taskId = :taskId ORDER BY cueIndex ASC")
    suspend fun getByTask(taskId: Long): List<SubtitleCueEntity>

    @Query("SELECT * FROM subtitle_cues WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SubtitleCueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<SubtitleCueEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SubtitleCueEntity): Long

    @Update
    suspend fun update(entity: SubtitleCueEntity)

    @Query("DELETE FROM subtitle_cues WHERE taskId = :taskId")
    suspend fun deleteByTask(taskId: Long)

    @Query("DELETE FROM subtitle_cues WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM subtitle_cues WHERE taskId = :taskId AND cueIndex >= :fromIndex")
    suspend fun deleteFromIndex(taskId: Long, fromIndex: Int)

    @Query("DELETE FROM subtitle_cues WHERE taskId = :taskId AND cueIndex >= :fromIndex AND cueIndex <= :toIndex")
    suspend fun deleteRange(taskId: Long, fromIndex: Int, toIndex: Int)

    @Query(
        "UPDATE subtitle_cues SET translation = :translation, status = :status, updatedAt = :now WHERE id = :id"
    )
    suspend fun updateTranslation(id: Long, translation: String, status: String, now: Long)

    @Query("SELECT COUNT(*) FROM subtitle_cues WHERE taskId = :taskId")
    suspend fun countByTask(taskId: Long): Int
}
