package com.lumina.captions.provider.asr.local

import android.content.Context
import android.os.SystemClock
import com.lumina.captions.domain.model.LocalAsrModel
import com.lumina.captions.domain.model.LocalAsrModels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

enum class LocalModelPhase {
    NOT_INSTALLED,
    DOWNLOADING,
    EXTRACTING,
    INSTALLED,
    FAILED,
}

data class LocalModelState(
    val phase: LocalModelPhase = LocalModelPhase.NOT_INSTALLED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val error: String? = null,
) {
    val isBusy: Boolean get() = phase == LocalModelPhase.DOWNLOADING || phase == LocalModelPhase.EXTRACTING
}

/**
 * Downloads, verifies and extracts offline ASR model archives into app-private storage.
 * Models are never bundled in the APK; users pick and install them explicitly from AI services.
 * Archives are tar.bz2 from the official k2-fsa/sherpa-onnx release assets; only the required
 * int8 inference files (and the model license, when present) are extracted.
 */
class LocalModelManager(
    context: Context,
    client: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "local_asr_models")
    private val downloadCacheDir = File(appContext.cacheDir, "local_asr_downloads")
    private val downloadClient = client.newBuilder()
        .callTimeout(45, TimeUnit.MINUTES)
        .readTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val jobs = mutableMapOf<String, Job>()
    private val _states = MutableStateFlow(initialStates())
    val states: StateFlow<Map<String, LocalModelState>> = _states.asStateFlow()

    init {
        runCatching { downloadCacheDir.deleteRecursively() }
    }

    private fun initialStates(): Map<String, LocalModelState> =
        LocalAsrModels.all.associate { model ->
            model.id to if (isInstalled(model)) {
                LocalModelState(phase = LocalModelPhase.INSTALLED, progress = 1f)
            } else {
                LocalModelState()
            }
        }

    fun modelDir(modelId: String): File = File(rootDir, modelId)

    fun isInstalled(model: LocalAsrModel): Boolean {
        val dir = modelDir(model.id)
        return model.requiredFiles.all { name ->
            val file = File(dir, name)
            file.isFile && file.length() > 0L
        }
    }

    fun isInstalled(modelId: String?): Boolean = LocalAsrModels.byId(modelId)?.let(::isInstalled) == true

    /** Starts download + extraction for the chosen model. No-op if busy or already installed. */
    fun install(modelId: String) {
        val model = LocalAsrModels.byId(modelId) ?: return
        if (jobs[modelId]?.isActive == true) return
        if (isInstalled(model)) {
            updateState(modelId, LocalModelState(phase = LocalModelPhase.INSTALLED, progress = 1f))
            return
        }
        if (_states.value.values.any { it.isBusy }) return
        jobs[modelId] = scope.launch {
            try {
                runInstall(model)
            } catch (e: kotlinx.coroutines.CancellationException) {
                updateState(modelId, LocalModelState(phase = LocalModelPhase.NOT_INSTALLED))
                throw e
            } catch (e: Exception) {
                runCatching { File(downloadCacheDir, "${model.id}.tar.bz2").delete() }
                updateState(
                    modelId,
                    LocalModelState(
                        phase = LocalModelPhase.FAILED,
                        error = (e.message ?: "下载失败").take(180),
                    ),
                )
            } finally {
                jobs.remove(modelId)
            }
        }
    }

    fun uninstall(modelId: String): Boolean {
        if (jobs[modelId]?.isActive == true) return false
        modelDir(modelId).deleteRecursively()
        updateState(modelId, LocalModelState())
        return true
    }

    private suspend fun runInstall(model: LocalAsrModel) {
        updateState(
            model.id,
            LocalModelState(
                phase = LocalModelPhase.DOWNLOADING,
                totalBytes = model.archiveSizeBytes,
            ),
        )
        val archive = File(downloadCacheDir, "${model.id}.tar.bz2")
        archive.parentFile?.mkdirs()
        archive.delete()
        try {
            withContext(Dispatchers.IO) {
                downloadArchive(model, archive)
                currentCoroutineContext().ensureActive()
                updateState(
                    model.id,
                    LocalModelState(
                        phase = LocalModelPhase.EXTRACTING,
                        progress = 1f,
                        downloadedBytes = model.archiveSizeBytes,
                        totalBytes = model.archiveSizeBytes,
                    ),
                )
                extractArchive(model, archive)
            }
            val installed = isInstalled(model)
            if (!installed) throw IOException("解压后缺少模型文件，请重试")
            updateState(
                model.id,
                LocalModelState(
                    phase = LocalModelPhase.INSTALLED,
                    progress = 1f,
                    downloadedBytes = model.archiveSizeBytes,
                    totalBytes = model.archiveSizeBytes,
                ),
            )
        } finally {
            runCatching { archive.delete() }
        }
    }

    private suspend fun downloadArchive(model: LocalAsrModel, target: File) {
        val request = Request.Builder()
            .url(model.archiveUrl)
            .header("User-Agent", "Lumina-Captions/1.2")
            .build()
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("下载失败（HTTP ${response.code}）")
            }
            val body = response.body ?: throw IOException("下载响应为空")
            val total = body.contentLength().takeIf { it > 0L } ?: model.archiveSizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastUpdate = 0L
            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastUpdate >= 250L) {
                            lastUpdate = now
                            updateState(
                                model.id,
                                LocalModelState(
                                    phase = LocalModelPhase.DOWNLOADING,
                                    progress = (downloaded.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f),
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                ),
                            )
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (model.sha256.isNotBlank() && !actual.equals(model.sha256, ignoreCase = true)) {
                throw IOException("模型文件校验失败（SHA-256 不匹配），请重试")
            }
            updateState(
                model.id,
                LocalModelState(
                    phase = LocalModelPhase.DOWNLOADING,
                    progress = 1f,
                    downloadedBytes = downloaded,
                    totalBytes = total,
                ),
            )
        }
    }

    private suspend fun extractArchive(model: LocalAsrModel, archive: File) {
        val staging = File(rootDir, "${model.id}.extracting")
        staging.deleteRecursively()
        staging.mkdirs()
        val allowed = model.requiredFiles.toSet()
        val maxFileBytes = 400L * 1024 * 1024
        var totalExtracted = 0L
        val maxTotalBytes = 600L * 1024 * 1024
        try {
            BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive))).use { bzip ->
                TarArchiveInputStream(bzip).use { tar ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = tar.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val baseName = File(entry.name).name
                        if (baseName !in allowed) continue
                        if (entry.size > maxFileBytes) throw IOException("模型文件过大，已中止解压")
                        val outFile = File(staging, baseName)
                        var written = 0L
                        FileOutputStream(outFile).use { out ->
                            val buffer = ByteArray(128 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = tar.read(buffer)
                                if (read < 0) break
                                written += read
                                totalExtracted += read
                                if (written > maxFileBytes || totalExtracted > maxTotalBytes) {
                                    throw IOException("模型解压超出空间限制")
                                }
                                out.write(buffer, 0, read)
                            }
                        }
                        if (written <= 0L) throw IOException("模型文件为空：$baseName")
                    }
                }
            }
            model.requiredFiles.forEach { name ->
                val file = File(staging, name)
                if (!file.isFile || file.length() <= 0L) throw IOException("压缩包缺少文件：$name")
            }
            val target = modelDir(model.id)
            target.deleteRecursively()
            rootDir.mkdirs()
            if (!staging.renameTo(target)) {
                // Some filesystems refuse rename across directories; fall back to copy + delete.
                staging.copyRecursively(target, overwrite = true)
                staging.deleteRecursively()
            }
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        }
    }

    private fun updateState(modelId: String, state: LocalModelState) {
        _states.update { current -> current + (modelId to state) }
    }
}
