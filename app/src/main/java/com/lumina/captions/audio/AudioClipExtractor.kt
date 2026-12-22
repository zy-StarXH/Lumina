package com.lumina.captions.audio

import android.content.Context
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
import kotlin.coroutines.coroutineContext

/**
 * Extracts a short mono 16 kHz PCM16 clip around a single subtitle cue so the editor can
 * re-recognize just that sentence. Decoding starts at the beginning of the audio stream and
 * discards samples before the clip window (bounded memory, no temporary whole-file chunks).
 */
class AudioClipExtractor(private val context: Context) {

    suspend fun extract(
        uri: Uri,
        outputFile: File,
        clipStartMs: Long,
        clipEndMs: Long,
    ): Long = withContext(Dispatchers.IO) {
        val startMs = clipStartMs.coerceAtLeast(0L)
        val endMs = clipEndMs.coerceAtLeast(startMs + 300L).coerceAtMost(startMs + 30_000L)
        val clipStartBytes = (startMs * WavUtils.SAMPLE_RATE / 1000L) * 2L
        val clipEndBytes = (endMs * WavUtils.SAMPLE_RATE / 1000L) * 2L

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var writer: WavUtils.PcmWavWriter? = null
        val lock = Any()
        var written = 0L
        var emitted = 0L
        var reachedEnd = false

        fun consume(pcm: ByteArray) {
            if (pcm.isEmpty() || reachedEnd) return
            synchronized(lock) {
                val chunkStart = emitted
                val chunkEnd = emitted + pcm.size
                emitted = chunkEnd
                val from = maxOf(chunkStart, clipStartBytes)
                val to = minOf(chunkEnd, clipEndBytes)
                if (to > from) {
                    val offset = (from - chunkStart).toInt()
                    val length = (to - from).toInt()
                    writer?.write(pcm, offset, length)
                    written += length
                }
                if (chunkEnd >= clipEndBytes) reachedEnd = true
            }
        }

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
                throw AudioExtractionException("该文件不包含音频轨道，无法重新识别")
            }
            extractor.selectTrack(audioTrack)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw AudioExtractionException("无法识别音频编码格式")
            outputFile.parentFile?.mkdirs()
            writer = WavUtils.PcmWavWriter(outputFile)

            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                val converter = createConverter(inputFormat)
                val buffer = ByteBuffer.allocate(64 * 1024)
                while (!reachedEnd) {
                    coroutineContext.ensureActive()
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    buffer.position(0)
                    buffer.limit(size)
                    val bytes = ByteArray(size)
                    buffer.get(bytes)
                    consume(converter.convert(bytes))
                    if (!extractor.advance()) break
                }
                if (!reachedEnd) consume(converter.flush())
            } else {
                val codec = MediaCodec.createDecoderByType(mime).also { decoder = it }
                codec.configure(inputFormat, null, null, 0)
                codec.start()
                var converter = createConverter(inputFormat)
                var inputDone = false
                var outputDone = false
                val info = MediaCodec.BufferInfo()
                while (!outputDone && !reachedEnd) {
                    coroutineContext.ensureActive()
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(10_000L)
                        if (inIndex >= 0) {
                            val inputBuffer = codec.getInputBuffer(inIndex)
                            if (inputBuffer == null) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val sampleSize = extractor.readSampleData(inputBuffer, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }
                    when (val outIndex = codec.dequeueOutputBuffer(info, 10_000L)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> converter = createConverter(codec.outputFormat)
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outIndex >= 0) {
                            val outBuffer = codec.getOutputBuffer(outIndex)
                            val config = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (outBuffer != null && info.size > 0 && !config) {
                                outBuffer.position(info.offset)
                                outBuffer.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                outBuffer.get(bytes)
                                consume(converter.convert(bytes))
                            }
                            val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            codec.releaseOutputBuffer(outIndex, false)
                            if (eos) outputDone = true
                        }
                    }
                }
                if (!reachedEnd) consume(converter.flush())
            }
            writer?.close()
            writer = null
            if (written <= 0L) {
                throw AudioExtractionException("未能从原视频提取到该句对应的音频片段")
            }
            WavUtils.pcmDurationMs(written.toInt())
        } catch (e: CancellationException) {
            throw e
        } catch (e: AudioExtractionException) {
            throw e
        } catch (e: Exception) {
            throw AudioExtractionException("提取单句音频失败：${e.message?.take(100) ?: e.javaClass.simpleName}")
        } finally {
            runCatching { writer?.close() }
            if (written <= 0L) runCatching { outputFile.delete() }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun createConverter(format: MediaFormat): MonoResampler {
        val rate = runCatching { format.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(48_000)
        val channels = runCatching { format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(2)
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            runCatching { format.getInteger(MediaFormat.KEY_PCM_ENCODING) }
                .getOrDefault(android.media.AudioFormat.ENCODING_PCM_16BIT)
        } else {
            android.media.AudioFormat.ENCODING_PCM_16BIT
        }
        return MonoResampler(rate, channels, encoding)
    }
}
