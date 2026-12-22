package com.lumina.captions.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.min

class AudioExtractionException(message: String) : Exception(message)

data class AudioChunkFile(
    val index: Int,
    val file: File,
    val startOffsetMs: Long,
    val durationMs: Long,
)

data class ExtractionResult(
    val chunks: List<AudioChunkFile>,
    val totalDurationMs: Long,
    val trackDurationMs: Long,
)

/**
 * Decodes the first audio track of a video/audio URI with platform MediaExtractor + MediaCodec,
 * downmixes to mono, resamples to 16 kHz PCM16 and writes WAV chunks (default 25 s).
 * No FFmpeg dependency: APK stays small and codec coverage follows the device's native codecs.
 */
class AudioExtractor(private val context: Context) {

    suspend fun extract(
        uri: Uri,
        outputDir: File,
        chunkSeconds: Int,
        onProgress: (Float) -> Unit = {},
    ): ExtractionResult = withContext(Dispatchers.IO) {
        val chunkMs = chunkSeconds.coerceIn(10, 60) * 1000L
        outputDir.mkdirs()
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var sink: ChunkedWavSink? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (audioTrack < 0 && mime.startsWith("audio/")) {
                    audioTrack = i
                    inputFormat = format
                }
            }
            if (audioTrack < 0 || inputFormat == null) {
                throw AudioExtractionException("该文件不包含音频轨道，无法生成字幕")
            }
            extractor.selectTrack(audioTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw AudioExtractionException("无法识别音频编码格式")
            val trackDurationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                runCatching { inputFormat.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
            } else 0L
            val chunkBytes = WavUtils.pcmByteCount(chunkMs)
            sink = ChunkedWavSink(outputDir, chunkBytes)

            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                decodeRawTrack(extractor, inputFormat, sink, trackDurationUs, onProgress)
            } else {
                decoder = MediaCodec.createDecoderByType(mime)
                decoder.configure(inputFormat, null, null, 0)
                decoder.start()
                decodeWithCodec(extractor, decoder, inputFormat, sink, trackDurationUs, onProgress)
            }
            val chunks = sink.finish()
            val total = chunks.sumOf { it.durationMs }
            if (chunks.isEmpty() || total <= 0L) {
                throw AudioExtractionException("未能从该文件解码出有效音频（编码可能不受设备支持）")
            }
            onProgress(1f)
            ExtractionResult(
                chunks = chunks,
                totalDurationMs = total,
                trackDurationMs = trackDurationUs / 1000L,
            )
        } catch (e: CancellationException) {
            sink?.abort()
            throw e
        } catch (e: AudioExtractionException) {
            sink?.abort()
            throw e
        } catch (e: Exception) {
            sink?.abort()
            throw AudioExtractionException(
                "音频提取失败：${e.message?.take(120) ?: e.javaClass.simpleName}"
            )
        } finally {
            if (mimeCleanupNeeded(decoder)) {
                runCatching { decoder?.stop() }
            }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun mimeCleanupNeeded(decoder: MediaCodec?): Boolean = decoder != null

    private suspend fun decodeRawTrack(
        extractor: MediaExtractor,
        format: MediaFormat,
        sink: ChunkedWavSink,
        trackDurationUs: Long,
        onProgress: (Float) -> Unit,
    ) {
        val converter = createConverter(format)
        val buffer = ByteBuffer.allocate(64 * 1024)
        var lastProgress = -0.02f
        while (true) {
            coroutineContext.ensureActive()
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            buffer.position(0)
            buffer.limit(size)
            val bytes = ByteArray(size)
            buffer.get(bytes)
            sink.write(converter.convert(bytes))
            val pts = extractor.sampleTime.coerceAtLeast(0L)
            if (trackDurationUs > 0) {
                val p = (pts.toFloat() / trackDurationUs).coerceIn(0f, 1f)
                if (p - lastProgress >= 0.01f) {
                    lastProgress = p
                    onProgress(p)
                }
            }
            if (!extractor.advance()) break
        }
        sink.write(converter.flush())
    }

    private suspend fun decodeWithCodec(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        inputFormat: MediaFormat,
        sink: ChunkedWavSink,
        trackDurationUs: Long,
        onProgress: (Float) -> Unit,
    ) {
        var converter = createConverter(inputFormat)
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()
        var lastProgress = -0.02f
        var progressBytes = 0L
        val estimatedTotalBytes = if (trackDurationUs > 0) trackDurationUs / 1_000_000.0 * 32_000.0 else 0.0

        while (!outputDone) {
            coroutineContext.ensureActive()
            if (!inputDone) {
                val inIndex = decoder.dequeueInputBuffer(10_000L)
                if (inIndex >= 0) {
                    val inputBuffer = decoder.getInputBuffer(inIndex)
                    if (inputBuffer == null) {
                        decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime.coerceAtLeast(0L)
                            decoder.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            when (val outIndex = decoder.dequeueOutputBuffer(info, 10_000L)) {
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    converter = createConverter(decoder.outputFormat)
                }
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (inputDone) {
                        // Some decoders need a few empty polls after EOS; keep looping safely.
                        continue
                    }
                }
                else -> if (outIndex >= 0) {
                    val outputBuffer = decoder.getOutputBuffer(outIndex)
                    // A decoder may emit a format-change output buffer with size 0.
                    val isCodecConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (outputBuffer != null && info.size > 0 && !isCodecConfig) {
                        outputBuffer.position(info.offset)
                        outputBuffer.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        outputBuffer.get(bytes)
                        val pcm = converter.convert(bytes)
                        sink.write(pcm)
                        progressBytes += pcm.size
                        val progress = when {
                            trackDurationUs > 0 && estimatedTotalBytes > 0 -> {
                                (progressBytes / estimatedTotalBytes).toFloat()
                            }
                            else -> (info.presentationTimeUs.toFloat() / 1_000_000.0f / 300f)
                        }.coerceIn(0f, 1f)
                        if (progress - lastProgress >= 0.01f) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                    val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    decoder.releaseOutputBuffer(outIndex, false)
                    if (eos) outputDone = true
                }
            }
        }
        sink.write(converter.flush())
    }

    private fun createConverter(format: MediaFormat): MonoResampler {
        val rate = runCatching { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(48_000)
        val channels = runCatching { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(2)
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            runCatching { format.getInteger(MediaFormat.KEY_PCM_ENCODING) }
                .getOrDefault(AudioFormat.ENCODING_PCM_16BIT)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        return MonoResampler(rate, channels, encoding)
    }
}

/** Streams resampled PCM into sequential WAV chunk files and cleans up on abort. */
private class ChunkedWavSink(
    private val outputDir: File,
    private val targetChunkBytes: Int,
) {
    private val chunks = mutableListOf<AudioChunkFile>()
    private var writer: WavUtils.PcmWavWriter? = null
    private var currentFile: File? = null
    private var currentBytes = 0
    private var nextIndex = 0
    private var offsetMs = 0L

    init {
        openNext()
    }

    private fun openNext() {
        val file = File(outputDir, "chunk_%04d.wav".format(nextIndex))
        currentFile = file
        currentBytes = 0
        writer = WavUtils.PcmWavWriter(file)
    }

    fun write(pcm: ByteArray) {
        var offset = 0
        while (offset < pcm.size) {
            val activeWriter = writer ?: openNext().let { writer!! }
            val room = targetChunkBytes - currentBytes
            val take = min(room, pcm.size - offset)
            activeWriter.write(pcm, offset, take)
            offset += take
            currentBytes += take
            if (currentBytes >= targetChunkBytes) {
                closeCurrent(addChunk = true)
                openNext()
            }
        }
    }

    private fun closeCurrent(addChunk: Boolean) {
        val file = currentFile
        runCatching { writer?.close() }
        writer = null
        if (addChunk && file != null && currentBytes > 0) {
            val duration = WavUtils.pcmDurationMs(currentBytes)
            chunks += AudioChunkFile(nextIndex, file, offsetMs, duration)
            offsetMs += duration
            nextIndex++
        } else if (file != null) {
            runCatching { file.delete() }
        }
        currentFile = null
        currentBytes = 0
    }

    fun finish(): List<AudioChunkFile> {
        if (writer != null) {
            if (currentBytes > 0) closeCurrent(addChunk = true) else closeCurrent(addChunk = false)
        }
        return chunks.toList()
    }

    fun abort() {
        runCatching { writer?.close() }
        writer = null
        chunks.forEach { runCatching { it.file.delete() } }
        runCatching { currentFile?.delete() }
    }
}

/**
 * Stateful mono downmix + linear resampler. Handles decoder buffers that split frames/buffers.
 * Keeps one sample of history so interpolation stays continuous across calls.
 */
internal class MonoResampler(
    inputRate: Int,
    private val channels: Int,
    private val encoding: Int = AudioFormat.ENCODING_PCM_16BIT,
    private val outputRate: Int = WavUtils.SAMPLE_RATE,
) {
    private val inRate = if (inputRate in 4_000..192_000) inputRate else 48_000
    private val channelCount = channels.coerceAtLeast(1)
    private val step = inRate.toDouble() / outputRate
    private val isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT
    private var mono = FloatArray(8192)
    private var size = 0
    private var pos = 0.0
    private val carry = ByteArray(16)
    private var carrySize = 0

    fun convert(input: ByteArray): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        appendMono(input)
        return resample()
    }

    /** Emits the final sample (if still buffered) so the last few milliseconds aren't dropped. */
    fun flush(): ByteArray {
        if (size == 0) return ByteArray(0)
        val last = mono[size - 1].coerceIn(-1f, 1f)
        val sample = (last * 32767f).toInt().coerceIn(-32768, 32767)
        val out = ByteArray(4)
        out[0] = (sample and 0xFF).toByte()
        out[1] = ((sample shr 8) and 0xFF).toByte()
        out[2] = out[0]
        out[3] = out[1]
        return out
    }

    private fun bytesPerSample(): Int = if (isFloat) 4 else 2

    private fun appendMono(input: ByteArray) {
        val bps = bytesPerSample()
        val frameBytes = bps * channelCount
        var offset = 0
        // Join a partial frame carried from the previous buffer.
        if (carrySize > 0) {
            val need = frameBytes - carrySize
            val take = min(need, input.size)
            System.arraycopy(input, 0, carry, carrySize, take)
            carrySize += take
            offset += take
            if (carrySize == frameBytes) {
                appendFrame(carry, 0)
                carrySize = 0
            }
        }
        while (offset + frameBytes <= input.size) {
            appendFrame(input, offset)
            offset += frameBytes
        }
        val remaining = input.size - offset
        if (remaining > 0 && remaining < frameBytes) {
            System.arraycopy(input, offset, carry, 0, remaining)
            carrySize = remaining
        }
    }

    private fun appendFrame(bytes: ByteArray, offset: Int) {
        var sum = 0f
        if (isFloat) {
            val buf = ByteBuffer.wrap(bytes, offset, channelCount * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (c in 0 until channelCount) sum += buf.float
            ensureCapacity(1)
            mono[size++] = (sum / channelCount).coerceIn(-1f, 1f)
        } else {
            for (c in 0 until channelCount) {
                val idx = offset + c * 2
                val sample = ((bytes[idx + 1].toInt() shl 8) or (bytes[idx].toInt() and 0xFF)).toShort()
                sum += sample / 32768f
            }
            ensureCapacity(1)
            mono[size++] = (sum / channelCount).coerceIn(-1f, 1f)
        }
    }

    private fun ensureCapacity(extra: Int) {
        if (size + extra <= mono.size) return
        var newSize = mono.size * 2
        while (newSize < size + extra) newSize *= 2
        mono = mono.copyOf(newSize)
    }

    private fun resample(): ByteArray {
        if (size < 2) return ByteArray(0)
        val maxOut = if (pos <= size - 1) ((size - 1 - pos) / step).toInt() + 1 else 0
        if (maxOut <= 0) return ByteArray(0)
        val out = ByteArray(maxOut * 2)
        var produced = 0
        while (pos <= size - 1) {
            val index = pos.toInt()
            if (index + 1 >= size) break
            val frac = (pos - index).toFloat()
            val a = mono[index]
            val b = mono[index + 1]
            val sample = (a + (b - a) * frac).coerceIn(-1f, 1f)
            val value = (sample * 32767f).toInt().coerceIn(-32768, 32767)
            out[produced * 2] = (value and 0xFF).toByte()
            out[produced * 2 + 1] = ((value shr 8) and 0xFF).toByte()
            produced++
            pos += step
        }
        val drop = min(pos.toInt(), size - 1).coerceAtLeast(0)
        if (drop > 0) {
            System.arraycopy(mono, drop, mono, 0, size - drop)
            size -= drop
            pos -= drop
        }
        return if (produced * 2 == out.size) out else out.copyOf(produced * 2)
    }
}
