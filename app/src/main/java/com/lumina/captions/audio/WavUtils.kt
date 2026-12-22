package com.lumina.captions.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Minimal PCM16 WAV writer/reader helpers shared by extraction, realtime and mock providers. */
object WavUtils {
    const val SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BITS_PER_SAMPLE = 16
    const val HEADER_SIZE = 44

    fun pcmByteCount(durationMs: Long, sampleRate: Int = SAMPLE_RATE): Int =
        ((durationMs.coerceAtLeast(0L) * sampleRate / 1000L) * 2L).toInt()

    fun pcmDurationMs(byteCount: Int, sampleRate: Int = SAMPLE_RATE): Long =
        if (byteCount <= 0) 0L else byteCount.toLong() * 1000L / (sampleRate.toLong() * 2L)

    fun writePcm16Wav(file: File, pcm: ByteArray, sampleRate: Int = SAMPLE_RATE, channels: Int = CHANNELS) {
        file.parentFile?.mkdirs()
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            raf.write(header(pcm.size, sampleRate, channels))
            raf.write(pcm)
        }
    }

    fun writeSilentWav(file: File, durationMs: Long, sampleRate: Int = SAMPLE_RATE) {
        writePcm16Wav(file, ByteArray(pcmByteCount(durationMs, sampleRate)), sampleRate)
    }

    /** Streams raw PCM16 bytes into a freshly headed WAV file. */
    class PcmWavWriter(
        private val file: File,
        private val sampleRate: Int = SAMPLE_RATE,
        private val channels: Int = CHANNELS,
    ) : AutoCloseable {
        private val raf = RandomAccessFile(file.apply { parentFile?.mkdirs() }, "rw")
        private var dataBytes: Long = 0L

        init {
            raf.setLength(0)
            raf.write(ByteArray(HEADER_SIZE))
        }

        fun write(buffer: ByteArray, offset: Int, length: Int) {
            if (length <= 0) return
            raf.write(buffer, offset, length)
            dataBytes += length
        }

        override fun close() {
            raf.seek(0)
            raf.write(header(dataBytes.toInt(), sampleRate, channels))
            raf.setLength(HEADER_SIZE + dataBytes)
            raf.close()
        }
    }

    fun readWavInfo(file: File): WavInfo? {
        if (!file.exists() || file.length() < HEADER_SIZE) return null
        return runCatching {
            val bytes = ByteArray(HEADER_SIZE)
            RandomAccessFile(file, "r").use { it.readFully(bytes) }
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            buf.position(22)
            val channels = buf.short.toInt()
            val rate = buf.int
            buf.position(34)
            val bits = buf.short.toInt()
            val dataBytes = file.length() - HEADER_SIZE
            WavInfo(rate, channels, bits, dataBytes.toInt(), pcmDurationMs(dataBytes.toInt(), rate))
        }.getOrNull()
    }

    private fun header(dataBytes: Int, sampleRate: Int, channels: Int): ByteArray {
        val byteRate = sampleRate * channels * BITS_PER_SAMPLE / 8
        val blockAlign = channels * BITS_PER_SAMPLE / 8
        return ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }.array()
    }
}

data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val dataBytes: Int,
    val durationMs: Long,
)
