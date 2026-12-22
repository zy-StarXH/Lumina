package com.lumina.captions.video

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

class TaskScheduler(context: Context) {
    private val appContext = context.applicationContext

    fun enqueue(taskId: Long, replace: Boolean = true) {
        val request = OneTimeWorkRequestBuilder<VideoTaskWorker>()
            .setInputData(VideoTaskWorker.inputData(taskId))
            .addTag(TAG)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            workName(taskId),
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }

    /** Cancels WorkManager work only; the caller updates the task status (PAUSED/CANCELLED). */
    fun cancel(taskId: Long) {
        WorkManager.getInstance(appContext).cancelUniqueWork(workName(taskId))
    }

    /** Called on app cold start to re-attach interrupted or queued tasks. */
    fun resumePending(tasks: List<VideoTask>) {
        tasks.filter { it.status == TaskStatus.QUEUED || it.status == TaskStatus.RUNNING }
            .forEach { enqueue(it.id, replace = true) }
    }

    fun observe(taskId: Long): Flow<WorkInfo?> =
        WorkManager.getInstance(appContext).getWorkInfosForUniqueWorkFlow(workName(taskId))
            .map { it.firstOrNull() }

    companion object {
        const val TAG = "lumina_video_task"

        fun workName(taskId: Long): String = "lumina_video_task_$taskId"
    }
}
