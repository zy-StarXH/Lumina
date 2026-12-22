package com.lumina.captions.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import com.lumina.captions.MainActivity
import com.lumina.captions.R
import com.lumina.captions.domain.model.CaptureMode
import com.lumina.captions.realtime.RealtimeCaptionService
import com.lumina.captions.realtime.RealtimeStatus
import com.lumina.captions.realtime.RealtimeUiState

object NotificationHelper {
    const val CHANNEL_REALTIME = "lumina_realtime"
    const val CHANNEL_VIDEO = "lumina_video_tasks"
    const val CHANNEL_ALERTS = "lumina_alerts"
    const val REALTIME_NOTIFICATION_ID = 1001
    const val VIDEO_NOTIFICATION_ID = 2001
    const val ALERT_NOTIFICATION_ID = 3001

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val realtime = NotificationChannel(
            CHANNEL_REALTIME,
            "实时字幕",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "实时字幕运行状态与暂停/结束控制"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        val video = NotificationChannel(
            CHANNEL_VIDEO,
            "视频字幕任务",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "后台视频字幕生成进度"
            setShowBadge(false)
        }
        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "任务提醒",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "视频任务完成或失败提醒"
        }
        manager.createNotificationChannels(listOf(realtime, video, alerts))
    }

    fun realtimeNotification(context: Context, state: RealtimeUiState): Notification {
        val modeLabel = if (state.captureMode == CaptureMode.INTERNAL_AUDIO) "内部音频" else "麦克风"
        val title = when (state.status) {
            RealtimeStatus.PAUSED -> "Lumina 实时字幕 · 已暂停（$modeLabel）"
            RealtimeStatus.ERROR -> "Lumina 实时字幕 · 已停止"
            else -> "Lumina 实时字幕 · $modeLabel"
        }
        val current = state.current
        val body: String = when {
            state.status == RealtimeStatus.PAUSED -> "点击通知返回应用，或在此恢复字幕"
            state.status == RealtimeStatus.ERROR -> state.error.orEmpty().ifBlank { "捕获或 AI 服务异常，已停止" }
            !state.error.isNullOrBlank() -> state.error.orEmpty()
            !state.warning.isNullOrBlank() -> state.warning.orEmpty()
            current != null && current.translation.isNotBlank() -> current.translation
            current != null && current.source.isNotBlank() -> current.source
            else -> "正在聆听音频，等待语音…"
        }
        val builder = Notification.Builder(context, CHANNEL_REALTIME)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.parseColor("#67E8F9"))
            .setContentTitle(title)
            .setContentText(body.take(120))
            .setStyle(Notification.BigTextStyle().bigText(body.take(300)))
            .setContentIntent(contentIntent(context, "realtime", 1))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(state.status != RealtimeStatus.ERROR)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(
                Notification.Action.Builder(
                    if (state.paused) R.drawable.ic_play else R.drawable.ic_pause,
                    if (state.paused) "恢复" else "暂停",
                    actionIntent(context, RealtimeCaptionService.ACTION_TOGGLE_PAUSE, 11),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    R.drawable.ic_stop,
                    "结束",
                    actionIntent(context, RealtimeCaptionService.ACTION_STOP, 12),
                ).build()
            )
        return builder.build()
    }

    fun videoNotification(
        context: Context,
        taskName: String,
        stageLabel: String,
        progressPercent: Int,
    ): Notification {
        val percent = progressPercent.coerceIn(0, 100)
        return Notification.Builder(context, CHANNEL_VIDEO)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.parseColor("#8B5CF6"))
            .setContentTitle("Lumina 视频字幕 · $percent%")
            .setContentText("$taskName · $stageLabel")
            .setContentIntent(contentIntent(context, "video", 2))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setProgress(100, percent, false)
            .build()
    }

    fun alert(context: Context, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = Notification.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(Color.parseColor("#67E8F9"))
            .setContentTitle(title)
            .setContentText(text.take(140))
            .setStyle(Notification.BigTextStyle().bigText(text.take(500)))
            .setContentIntent(contentIntent(context, "video", 3))
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(ALERT_NOTIFICATION_ID, notification) }
    }

    private fun contentIntent(context: Context, destination: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NAVIGATE, destination)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, RealtimeCaptionService::class.java).setAction(action)
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
