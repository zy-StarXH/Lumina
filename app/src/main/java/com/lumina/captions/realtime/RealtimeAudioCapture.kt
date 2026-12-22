package com.lumina.captions.realtime

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import androidx.core.content.ContextCompat
import com.lumina.captions.audio.WavUtils
import com.lumina.captions.domain.model.CaptureMode

class AudioCaptureException(message: String) : Exception(message)

/**
 * Builds and owns the 16 kHz mono PCM16 AudioRecord for either:
 *  - INTERNAL_AUDIO: AudioPlaybackCapture (Android 10+, requires MediaProjection + RECORD_AUDIO),
 *    mixing eligible apps' USAGE_MEDIA / GAME / UNKNOWN playback. Apps that opt out or DRM audio
 *    will be silent by platform design; the service detects this and offers microphone mode.
 *  - MICROPHONE: ordinary AudioRecord MIC fallback selected by the user.
 */
class RealtimeAudioCapture(
    private val context: Context,
    private val mode: CaptureMode,
    private val mediaProjection: MediaProjection?,
    val sampleRate: Int = WavUtils.SAMPLE_RATE,
) {
    private var record: AudioRecord? = null

    @Volatile
    var released: Boolean = false
        private set

    val bufferSizeBytes: Int
        get() = (AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096) * 2).coerceAtLeast(8192)

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (record != null) return
        if (!hasRecordPermission()) {
            throw AudioCaptureException("缺少录音权限，无法采集音频（内部音频采集同样需要录音权限）")
        }
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val builder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSizeBytes)
        when (mode) {
            CaptureMode.INTERNAL_AUDIO -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    throw AudioCaptureException("当前系统版本低于 Android 10，不支持内部音频采集，请改用麦克风模式")
                }
                val projection = mediaProjection
                    ?: throw AudioCaptureException("未获得屏幕/音频捕获授权，请重新开始并允许录制或投射")
                val captureConfig = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                builder.setAudioPlaybackCaptureConfig(captureConfig)
            }
            CaptureMode.MICROPHONE -> {
                builder.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
        }
        val created = try {
            builder.build()
        } catch (e: SecurityException) {
            throw AudioCaptureException("系统拒绝音频采集授权：${e.message?.take(80) ?: "权限不足"}")
        } catch (e: IllegalArgumentException) {
            throw AudioCaptureException("当前设备不支持所选音频采集方式：${e.message?.take(80) ?: "参数错误"}")
        } catch (e: UnsupportedOperationException) {
            throw AudioCaptureException("当前设备不支持所选音频采集方式")
        }
        try {
            created.startRecording()
        } catch (e: IllegalStateException) {
            runCatching { created.release() }
            throw AudioCaptureException("无法启动音频采集：${e.message?.take(80) ?: "状态异常"}")
        } catch (e: SecurityException) {
            runCatching { created.release() }
            throw AudioCaptureException("系统拒绝了音频采集权限：${e.message?.take(80) ?: "权限不足"}")
        }
        if (created.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            runCatching { created.release() }
            throw AudioCaptureException("音频采集器未进入录制状态，可能被其他应用占用或系统限制")
        }
        record = created
    }

    /** Blocks until [buffer] is filled (or an error occurs) and returns the byte count or negative error. */
    fun read(buffer: ByteArray, length: Int = buffer.size): Int {
        val active = record ?: return AudioRecord.ERROR_INVALID_OPERATION
        return active.read(buffer, 0, length)
    }

    private val clientSilencedMethod: java.lang.reflect.Method? by lazy {
        runCatching { AudioRecord::class.java.getMethod("isClientSilenced") }.getOrNull()
    }

    /**
     * Best-effort capture-policy mute check. Hidden/private API presence varies by OEM build, so
     * the lookup is cached once and always complemented by PCM RMS silence detection.
     */
    fun isSilencedByPolicy(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val method = clientSilencedMethod ?: return false
        val active = record ?: return false
        return runCatching { method.invoke(active) as? Boolean == true }.getOrDefault(false)
    }

    fun release() {
        if (released) return
        released = true
        val active = record
        record = null
        if (active != null) {
            runCatching { if (active.recordingState == AudioRecord.RECORDSTATE_RECORDING) active.stop() }
            runCatching { active.release() }
        }
    }
}
