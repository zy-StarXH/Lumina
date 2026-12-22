package com.lumina.captions.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ImportedVideoInfo(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val thumbnailPath: String?,
)

/** Reads display metadata and a small thumbnail for an imported video/audio document. */
object VideoMetadata {
    suspend fun read(context: Context, uri: Uri): ImportedVideoInfo = withContext(Dispatchers.IO) {
        var displayName = "未命名视频"
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) cursor.getString(nameIdx)?.let { displayName = it }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
        }
        val mime = context.contentResolver.getType(uri).orEmpty()
        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbnailPath: String? = null
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                val tmp = width
                width = height
                height = tmp
            }
            val frame: Bitmap? = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 360)
                        ?: retriever.frameAtTime
                } else {
                    retriever.frameAtTime
                }
            }.getOrNull()
            if (frame != null) {
                val file = File(context.cacheDir, "thumb_import_${System.nanoTime()}.jpg")
                FileOutputStream(file).use { out ->
                    frame.compress(Bitmap.CompressFormat.JPEG, 84, out)
                }
                thumbnailPath = file.absolutePath
                frame.recycle()
            }
        } catch (_: Exception) {
            // Metadata failure is not fatal; extraction will report a meaningful error later.
        } finally {
            runCatching { retriever.release() }
        }
        ImportedVideoInfo(
            uri = uri,
            displayName = displayName,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            width = width,
            height = height,
            mimeType = mime,
            thumbnailPath = thumbnailPath,
        )
    }

    fun takePersistablePermission(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }
}
