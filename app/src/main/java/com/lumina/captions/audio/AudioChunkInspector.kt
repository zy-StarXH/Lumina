package com.lumina.captions.audio

import java.io.File

/** Reconstructs chunk metadata from previously extracted WAV files for resumable tasks. */
object AudioChunkInspector {
    private val nameRegex = Regex("chunk_(\\d+)\\.wav")

    fun inspect(audioDir: File): List<AudioChunkFile> {
        if (!audioDir.isDirectory) return emptyList()
        val files = audioDir.listFiles()?.mapNotNull { file ->
            val match = nameRegex.matchEntire(file.name) ?: return@mapNotNull null
            val index = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
            val info = WavUtils.readWavInfo(file) ?: return@mapNotNull null
            if (info.dataBytes <= 0 || info.durationMs <= 0) return@mapNotNull null
            Triple(index, file, info.durationMs)
        }?.sortedBy { it.first } ?: return emptyList()
        var offset = 0L
        return files.map { (index, file, duration) ->
            val chunk = AudioChunkFile(index, file, offset, duration)
            offset += duration
            chunk
        }
    }
}
