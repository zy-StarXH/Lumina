package com.lumina.captions.di

import android.content.Context
import androidx.room.Room
import com.lumina.captions.data.db.AppDatabase
import com.lumina.captions.data.prefs.SettingsRepository
import com.lumina.captions.data.repo.ProviderRepository
import com.lumina.captions.data.repo.TaskRepository
import com.lumina.captions.data.repo.UsageRepository
import com.lumina.captions.data.security.SecretVault
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.provider.AiGateway
import com.lumina.captions.provider.asr.AsrRegistry
import com.lumina.captions.provider.asr.local.LocalModelManager
import com.lumina.captions.provider.asr.local.LocalSherpaAsrProvider
import com.lumina.captions.provider.translate.TranslationRegistry
import com.lumina.captions.video.TaskScheduler
import com.lumina.captions.video.VideoProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Manual dependency graph (single-module Clean Architecture with repositories, providers and
 * services depending on abstractions through this container). Avoids annotation-processor
 * overhead while keeping construction in one auditable place.
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "lumina.db",
    ).addMigrations(com.lumina.captions.data.db.MIGRATION_1_2).build()

    val settingsRepository = SettingsRepository(appContext, appScope)
    val secretVault = SecretVault(appContext)
    val providerRepository = ProviderRepository(database.providerDao(), secretVault, appScope)
    val usageRepository = UsageRepository(database.usageDao(), appScope)
    val taskRepository = TaskRepository(
        database.videoTaskDao(),
        database.subtitleCueDao(),
        appContext,
        appScope,
    )

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    val localModelManager = LocalModelManager(appContext, httpClient, appScope)
    val localAsrProvider = LocalSherpaAsrProvider(localModelManager)
    val asrRegistry = AsrRegistry(httpClient, localAsrProvider)
    val translationRegistry = TranslationRegistry(httpClient)
    val gateway = AiGateway(
        providerRepository = providerRepository,
        usageRepository = usageRepository,
        settingsRepository = settingsRepository,
        asrRegistry = asrRegistry,
        translationRegistry = translationRegistry,
    )
    val scheduler = TaskScheduler(appContext)
    val videoProcessor = VideoProcessor(
        context = appContext,
        taskRepository = taskRepository,
        providerRepository = providerRepository,
        settingsRepository = settingsRepository,
        gateway = gateway,
    )

    fun bootstrap() {
        appScope.launch {
            runCatching { providerRepository.ensureSeeded() }
            runCatching { cleanupTransientFiles() }
            runCatching { scheduler.resumePending(taskRepository.getUnfinished()) }
        }
    }

    private suspend fun cleanupTransientFiles() {
        // Completed tasks don't need extracted audio; interrupted tasks keep theirs for resume.
        taskRepository.tasks.value.filter { it.status == TaskStatus.COMPLETED }.forEach { task ->
            runCatching { File(appContext.filesDir, "tasks/${task.id}/audio").deleteRecursively() }
        }
        runCatching { File(appContext.cacheDir, "realtime_tmp").deleteRecursively() }
        runCatching {
            appContext.cacheDir.listFiles { file ->
                file.name.startsWith("thumb_import_") && System.currentTimeMillis() - file.lastModified() > 24 * 3600_000L
            }?.forEach { it.delete() }
        }
    }
}
