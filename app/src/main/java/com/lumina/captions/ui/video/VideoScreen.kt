package com.lumina.captions.ui.video

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassDialog
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.GlassProgressBar
import com.lumina.captions.ui.components.GlassSelectField
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.components.rememberFileBitmap
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.ImportBus
import com.lumina.captions.util.formatBytes
import com.lumina.captions.util.formatDateTime
import com.lumina.captions.util.formatDuration
import com.lumina.captions.util.formatRelativeTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoScreen(
    viewModel: VideoViewModel,
    onOpenEditor: (Long) -> Unit,
    onOpenPlayer: (Long) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val sharedUri by ImportBus.uri.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    var deleteTarget by remember { mutableStateOf<VideoTask?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onUriPicked(uri)
    }
    val launchPicker: () -> Unit = {
        runCatching { picker.launch(arrayOf("video/*", "audio/*")) }
            .onFailure { Toast.makeText(context, "无法打开系统文件选择器：${it.message}", Toast.LENGTH_LONG).show() }
    }

    LaunchedEffect(sharedUri) {
        val uri = sharedUri
        if (uri != null) {
            ImportBus.consume()
            viewModel.onUriPicked(uri)
        }
    }
    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }

    val asrActive = providers.firstOrNull { it.kind == AiKind.ASR && it.isActive }
    val translationActive = providers.firstOrNull { it.kind == AiKind.TRANSLATION && it.isActive }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "视频翻译",
            subtitle = "导入视频 · 后台识别翻译 · 可编辑与多格式导出",
            actions = {
                GlassIconButton(
                    icon = Icons.Rounded.VerifiedUser,
                    contentDescription = "权限引导",
                    onClick = onOpenPermissions,
                )
                GlassIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = "AI 服务",
                    onClick = onOpenProviders,
                )
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "import") {
                when {
                    importing -> ImportingCard()
                    draft != null -> ImportDraftCard(
                        draft = draft!!,
                        busy = busy,
                        asrActive = asrActive,
                        translationActive = translationActive,
                        onSourceLanguage = { viewModel.updateDraftLanguages(source = it, target = null) },
                        onTargetLanguage = { viewModel.updateDraftLanguages(source = null, target = it) },
                        onStart = viewModel::startDraft,
                        onClear = viewModel::clearDraft,
                        onOpenProviders = onOpenProviders,
                    )
                    else -> ImportPickerCard(onPick = launchPicker)
                }
            }

            item(key = "queue_header") {
                SectionTitle(
                    title = "任务队列",
                    subtitle = if (tasks.isEmpty()) "任务会在后台排队处理，可暂停、继续与断点恢复"
                    else "共 ${tasks.size} 个任务 · 支持暂停/继续/断点续跑/取消",
                    trailing = {
                        GlassChip(
                            text = "选择视频",
                            icon = Icons.Rounded.Add,
                            onClick = launchPicker,
                        )
                    },
                )
            }

            if (tasks.isEmpty()) {
                item(key = "empty_queue") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        contentPadding = PaddingValues(22.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colors.secondary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(28.dp))
                            }
                            Spacer(Modifier.height(12.dp))
                            Text("队列还是空的", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "导入一个视频后，Lumina 会在本地提取音频并分段，只把必要的音频片段发送给你配置的 AI 服务，不会上传完整视频。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    VideoTaskCard(
                        task = task,
                        onOpenEditor = { onOpenEditor(task.id) },
                        onOpenPlayer = { onOpenPlayer(task.id) },
                        onPause = { viewModel.pauseTask(task) },
                        onResume = { viewModel.resumeTask(task) },
                        onCancel = { viewModel.cancelTask(task) },
                        onRetry = { viewModel.retryTask(task) },
                        onDelete = { deleteTarget = task },
                    )
                }
            }

            item(key = "tip") {
                BannerMessage(
                    text = "格式支持取决于设备系统解码器（MP4/WebM 通常最佳，MKV/MOV 视编码而定）。处理完成后会自动删除临时音频；字幕与编辑记录保留在本地数据库。",
                    severity = BannerSeverity.Info,
                )
            }
        }
    }

    deleteTarget?.let { task ->
        GlassDialog(onDismissRequest = { deleteTarget = null }) {
            Text("删除任务", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.height(10.dp))
            Text(
                "将删除「${task.displayName}」的任务记录、全部字幕与临时音频。原始视频文件不会受到影响，此操作不可撤销。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "取消",
                    onClick = { deleteTarget = null },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                )
                GlassButton(
                    text = "确认删除",
                    onClick = {
                        viewModel.deleteTask(task)
                        deleteTarget = null
                    },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Danger,
                )
            }
        }
    }
}

@Composable
private fun ImportPickerCard(onPick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        onClick = onPick,
        glowColor = colors.secondary,
        contentPadding = PaddingValues(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(colors.onBackground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = colors.background, modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("导入视频文件", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), color = colors.onSurface)
                Spacer(Modifier.height(4.dp))
                Text(
                    "选择本地视频或音频，自动生成带时间戳原文与译文，并支持预览、编辑和导出。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.secondary)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(text = "MP4 / MKV / MOV / WebM", accent = colors.secondary, leadingDot = true)
            GlassChip(text = "≤ 支持系统解码的格式", accent = extra.info, leadingDot = true)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "也支持从相册/文件管理器通过「分享」发送到 Lumina；仅发送必要的音频分片给 AI 服务，完整视频始终留在本机。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun ImportingCard() {
    val colors = MaterialTheme.colorScheme
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp, color = colors.primary)
            Spacer(Modifier.width(16.dp))
            Column {
                Text("正在读取视频信息…", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Text("读取时长、分辨率与首帧缩略图", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ImportDraftCard(
    draft: ImportDraft,
    busy: Boolean,
    asrActive: ProviderConfig?,
    translationActive: ProviderConfig?,
    onSourceLanguage: (String) -> Unit,
    onTargetLanguage: (String) -> Unit,
    onStart: () -> Unit,
    onClear: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val info = draft.info
    val thumbnail = rememberFileBitmap(info.thumbnailPath, 512)
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        glowColor = colors.secondary,
        contentPadding = PaddingValues(18.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .width(124.dp)
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = "视频缩略图",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(30.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(formatDuration(info.durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    info.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    buildString {
                        append(formatBytes(info.sizeBytes))
                        if (info.width > 0 && info.height > 0) append(" · ${info.width}×${info.height}")
                        append(" · ${formatDuration(info.durationMs)}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip(text = "更换视频", icon = Icons.Rounded.Refresh, onClick = onClear)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSelectField(
                label = "源语言",
                selectedText = Languages.byCode(draft.sourceLanguage).displayName,
                options = Languages.all.map { it.displayName },
                onSelect = { onSourceLanguage(Languages.all[it].code) },
                modifier = Modifier.weight(1f),
            )
            GlassSelectField(
                label = "目标语言",
                selectedText = Languages.byCode(draft.targetLanguage).displayName,
                options = Languages.targets.map { it.displayName },
                onSelect = { onTargetLanguage(Languages.targets[it].code) },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (extra.dark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.5f))
                .clickable(onClick = onOpenProviders)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "识别：${asrActive?.let { "${it.name} · ${it.model}" } ?: "未启用"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "翻译：${translationActive?.let { "${it.name} · ${it.model}" } ?: "未启用"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("切换", style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
        }
        if (asrActive?.builtInDemo == true || translationActive?.builtInDemo == true) {
            Spacer(Modifier.height(10.dp))
            BannerMessage(
                text = "当前至少一项服务为离线演示模式：字幕内容来自内置示例词库，仅用于体验流程。",
                severity = BannerSeverity.Info,
            )
        }
        Spacer(Modifier.height(16.dp))
        GlassButton(
            text = "开始生成字幕",
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
            loading = busy,
            leadingIcon = Icons.Rounded.PlayArrow,
            height = 52.dp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "任务加入后台队列后，可离开此页面；进度会显示在任务卡片与通知栏，App 重启后会自动恢复未完成任务。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 16.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoTaskCard(
    task: VideoTask,
    onOpenEditor: () -> Unit,
    onOpenPlayer: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val thumbnail = rememberFileBitmap(task.thumbnailPath, 384)
    val statusColor = taskStatusColor(task.status)
    val active = task.status == TaskStatus.RUNNING || task.status == TaskStatus.QUEUED
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        glowColor = statusColor,
        onClick = if (task.status == TaskStatus.COMPLETED) onOpenPlayer else null,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(28.dp))
                }
                if (task.status == TaskStatus.COMPLETED) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        task.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassChip(text = task.status.labelZh, selected = true, accent = statusColor, leadingDot = true)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${formatDuration(task.durationMs)} · ${Languages.byCode(task.sourceLanguage).labelZh} → ${Languages.byCode(task.targetLanguage).labelZh}" +
                        if (task.width > 0 && task.height > 0) " · ${task.width}×${task.height}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "${formatBytes(task.sizeBytes)} · ${formatRelativeTime(task.createdAt)}创建 · ${formatDateTime(task.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (task.status == TaskStatus.RUNNING || task.status == TaskStatus.QUEUED || task.status == TaskStatus.PAUSED) {
            Spacer(Modifier.height(12.dp))
            val progress = if (task.status == TaskStatus.QUEUED && task.progress <= 0f) 0f else task.progress
            GlassProgressBar(
                progress = progress,
                active = task.status == TaskStatus.RUNNING,
                colorStart = if (task.status == TaskStatus.PAUSED) extra.warning else colors.primary,
                colorEnd = if (task.status == TaskStatus.PAUSED) extra.warning else colors.secondary,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    when (task.status) {
                        TaskStatus.QUEUED -> "排队中 · 等待后台线程"
                        TaskStatus.PAUSED -> "已暂停 · 断点已保留"
                        else -> "${task.stage.labelZh} · ${(task.progress * 100).toInt()}%"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (task.status == TaskStatus.PAUSED) extra.warning else colors.primary,
                )
                if (task.chunkCount > 0) {
                    Text(
                        "已识别 ${task.completedChunks.size}/${task.chunkCount} 段",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (task.status == TaskStatus.COMPLETED) {
            Spacer(Modifier.height(10.dp))
            Text(
                "点击卡片直接播放已生成字幕的视频，或在下方编辑导出",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }

        task.errorMessage?.takeIf { task.status == TaskStatus.FAILED }?.let { error ->
            Spacer(Modifier.height(10.dp))
            BannerMessage(
                text = error,
                severity = BannerSeverity.Error,
            )
        }

        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (task.status) {
                TaskStatus.QUEUED -> {
                    TaskAction("边生成边播", Icons.Rounded.PlayArrow, GlassButtonStyle.Secondary, onOpenPlayer)
                    TaskAction("取消", Icons.Rounded.Stop, GlassButtonStyle.Danger, onCancel)
                }
                TaskStatus.RUNNING -> {
                    TaskAction("边生成边播", Icons.Rounded.PlayArrow, GlassButtonStyle.Secondary, onOpenPlayer)
                    TaskAction("暂停", Icons.Rounded.Pause, GlassButtonStyle.Secondary, onPause)
                    TaskAction("取消", Icons.Rounded.Stop, GlassButtonStyle.Danger, onCancel)
                }
                TaskStatus.PAUSED -> {
                    TaskAction("边生成边播", Icons.Rounded.PlayArrow, GlassButtonStyle.Secondary, onOpenPlayer)
                    TaskAction("继续", Icons.Rounded.PlayArrow, GlassButtonStyle.Primary, onResume)
                    TaskAction("取消", Icons.Rounded.Stop, GlassButtonStyle.Danger, onCancel)
                }
                TaskStatus.FAILED -> {
                    TaskAction(if (task.completedChunks.isNotEmpty()) "断点续跑" else "重试", Icons.Rounded.Refresh, GlassButtonStyle.Primary, onRetry)
                    TaskAction("删除", Icons.Rounded.DeleteOutline, GlassButtonStyle.Danger, onDelete)
                }
                TaskStatus.CANCELLED -> {
                    TaskAction("重新开始", Icons.Rounded.Refresh, GlassButtonStyle.Tonal, onRetry)
                    TaskAction("删除", Icons.Rounded.DeleteOutline, GlassButtonStyle.Danger, onDelete)
                }
                TaskStatus.COMPLETED -> {
                    TaskAction("播放视频", Icons.Rounded.PlayArrow, GlassButtonStyle.Primary, onOpenPlayer)
                    TaskAction("编辑与导出", Icons.Rounded.Edit, GlassButtonStyle.Secondary, onOpenEditor)
                    TaskAction("删除", Icons.Rounded.DeleteOutline, GlassButtonStyle.Danger, onDelete)
                }
            }
        }
    }
}

@Composable
private fun TaskAction(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    style: GlassButtonStyle,
    onClick: () -> Unit,
) {
    GlassButton(
        text = text,
        onClick = onClick,
        style = style,
        leadingIcon = icon,
        height = 38.dp,
    )
}

@Composable
private fun taskStatusColor(status: TaskStatus): Color {
    val extra = LuminaTheme.extra
    val colors = MaterialTheme.colorScheme
    return when (status) {
        TaskStatus.COMPLETED -> extra.success
        TaskStatus.FAILED -> colors.error
        TaskStatus.PAUSED -> extra.warning
        TaskStatus.RUNNING, TaskStatus.QUEUED -> colors.primary
        TaskStatus.CANCELLED -> colors.onSurfaceVariant
    }
}
