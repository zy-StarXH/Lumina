package com.lumina.captions.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val kind: String,
    val name: String,
    val adapter: String,
    val baseUrl: String,
    val model: String,
    val isActive: Boolean,
    val timeoutSeconds: Int,
    val maxConcurrency: Int,
    val headersJson: String,
    val prompt: String,
    val audioSegmentSeconds: Int,
    val maxRetries: Int,
    val inputCostPerMillion: Double,
    val outputCostPerMillion: Double,
    val audioCostPerMinute: Double,
    val backupProviderId: Long?,
    val extraJson: String,
    val builtInDemo: Boolean,
    val createdAt: Long,
)

@Entity(tableName = "usage_records", indices = [Index("timestamp")])
data class UsageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val kind: String,
    val providerName: String,
    val model: String,
    val units: Double,
    val unitLabel: String,
    val costUsd: Double,
    val note: String,
)

@Entity(tableName = "video_tasks", indices = [Index("status"), Index("createdAt")])
data class VideoTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uri: String,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val thumbnailPath: String?,
    val mimeType: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val asrProviderId: Long?,
    val translationProviderId: Long?,
    val status: String,
    val stage: String,
    val progress: Float,
    val errorMessage: String?,
    val chunkCount: Int,
    val completedChunksJson: String,
    val subtitleOffsetMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "subtitle_cues",
    foreignKeys = [
        ForeignKey(
            entity = VideoTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("taskId"), Index(value = ["taskId", "cueIndex"], unique = true)],
)
data class SubtitleCueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: Long,
    val cueIndex: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String,
    val status: String,
    val updatedAt: Long,
)
