package com.lumina.captions.video

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lumina.captions.LuminaApp
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.util.NotificationHelper
import kotlinx.coroutines.CancellationException

/**
 * WorkManager long-running worker for one video task. Foreground notification shows stage and
 * progress; WorkManager persists the work item across app restarts. Pause/cancel is implemented
 * by cancelling the unique work item (checkpoints in Room make resume idempotent).
 */
class VideoTaskWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getLong(KEY_TASK_ID, -1L)
        if (taskId <= 0L) return Result.failure()
        val container = (applicationContext as LuminaApp).container
        val initial = container.taskRepository.getTask(taskId) ?: return Result.failure()

        var lastPercent = -1
        var lastStage: String? = null
        var lastNotifyAt = 0L

        suspend fun notifyProgress(name: String, stageLabel: String, percent: Int, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && percent == lastPercent && stageLabel == lastStage && now - lastNotifyAt < 1000L) return
            if (!force && now - lastNotifyAt < 700L) return
            lastPercent = percent
            lastStage = stageLabel
            lastNotifyAt = now
            val notification = NotificationHelper.videoNotification(applicationContext, name, stageLabel, percent)
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(
                    NotificationHelper.VIDEO_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                ForegroundInfo(NotificationHelper.VIDEO_NOTIFICATION_ID, notification)
            }
            runCatching { setForeground(info) }
        }

        try {
            notifyProgress(initial.displayName, "准备中", (initial.progress * 100).toInt().coerceIn(0, 100), force = true)
            val ok = container.videoProcessor.process(taskId) { task ->
                val percent = (task.progress * 100).toInt().coerceIn(0, 100)
                notifyProgress(task.displayName, "${task.stage.labelZh} · $percent%", percent)
            }
            val finished = container.taskRepository.getTask(taskId)
            if (ok) {
                NotificationHelper.alert(
                    applicationContext,
                    "字幕生成完成",
                    "「${finished?.displayName ?: initial.displayName}」已生成 ${container.taskRepository.cueCount(taskId)} 条字幕，可进入编辑与导出。",
                )
                return Result.success()
            } else if (finished?.status == TaskStatus.FAILED) {
                NotificationHelper.alert(
                    applicationContext,
                    "字幕任务失败",
                    "「${finished.displayName}」：${finished.errorMessage ?: "未知错误"}。已完成的进度会保留，可在任务卡片中重试。",
                )
                return Result.failure()
            }
            return Result.failure()
        } catch (e: CancellationException) {
            // Paused/cancelled: status is owned by the UI action, checkpoints stay intact.
            throw e
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"

        fun inputData(taskId: Long) = workDataOf(KEY_TASK_ID to taskId)
    }
}
