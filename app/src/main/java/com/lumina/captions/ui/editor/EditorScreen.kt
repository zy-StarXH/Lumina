package com.lumina.captions.ui.editor

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lumina.captions.domain.model.CueStatus
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.subtitle.ExportContent
import com.lumina.captions.domain.subtitle.ExportFormat
import com.lumina.captions.domain.subtitle.SubtitleFormatter
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassDialog
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.GlassTextField
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.formatDuration
import com.lumina.captions.util.formatPreciseTime
import com.lumina.captions.util.formatTimecodeInput
import com.lumina.captions.util.sanitizeFileName
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onOpenPlayer: (Long) -> Unit = {},
) {
    val task by viewModel.task.collectAsStateWithLifecycle()
    val cues by viewModel.cues.collectAsStateWithLifecycle()
    val busyCueId by viewModel.busyCueId.collectAsStateWithLifecycle()
    val exporting by viewModel.exporting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val reduceMotion = LuminaTheme.reduceMotion

    var searchQuery by remember { mutableStateOf("") }
    var expandedCueId by remember { mutableStateOf<Long?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    var exportFormat by remember { mutableStateOf(ExportFormat.SRT) }
    var exportContent by remember { mutableStateOf(ExportContent.BILINGUAL) }
    var pendingExport by remember { mutableStateOf<Pair<ExportFormat, ExportContent>?>(null) }

    val mediaUri = remember(task?.uri) { task?.uri?.let { runCatching { Uri.parse(it) }.getOrNull() } }
    var playerError by remember(mediaUri) { mutableStateOf<String?>(null) }
    val player: ExoPlayer? = remember(mediaUri) {
        mediaUri?.let { uri ->
            runCatching {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                    playWhenReady = false
                }
            }.getOrNull()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player?.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playerError = error.message ?: "无法加载视频预览"
            }
        }
        player?.addListener(listener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player?.removeListener(listener)
            player?.release()
        }
    }
    var positionMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        if (player == null) return@LaunchedEffect
        while (isActive) {
            positionMs = runCatching { player.currentPosition }.getOrDefault(0L)
            delay(120L)
        }
    }
    val activeCue = cues.firstOrNull { positionMs >= it.startMs + (task?.subtitleOffsetMs ?: 0L) && positionMs < (it.endMs + (task?.subtitleOffsetMs ?: 0L)).coerceAtLeast(it.startMs + (task?.subtitleOffsetMs ?: 0L) + 1) }
    val filtered = remember(cues, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) cues else cues.filter { it.text.contains(q, ignoreCase = true) || it.translation.contains(q, ignoreCase = true) }
    }
    val listState = rememberLazyListState()
    val activeId = activeCue?.id
    LaunchedEffect(activeId, expandedCueId, filtered) {
        val id = activeId ?: return@LaunchedEffect
        if (expandedCueId != null) return@LaunchedEffect
        val index = filtered.indexOfFirst { it.id == id }
        if (index >= 0) {
            if (reduceMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val pending = pendingExport
        pendingExport = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null && pending != null) {
            viewModel.writeExport(context.contentResolver, uri, pending.first, pending.second)
        } else {
            Toast.makeText(context, "已取消导出", Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }

    fun beginExport(format: ExportFormat, content: ExportContent) {
        val t = task ?: return
        val ext = format.extension
        val targetCode = Languages.byCode(t.targetLanguage).code
        val name = "${sanitizeFileName(t.displayName)}.$targetCode.$ext"
        pendingExport = format to content
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = format.mimeType
            putExtra(Intent.EXTRA_TITLE, name)
        }
        runCatching { exportLauncher.launch(intent) }
            .onFailure {
                pendingExport = null
                Toast.makeText(context, "无法打开保存位置选择器：${it.message}", Toast.LENGTH_LONG).show()
            }
        showExportDialog = false
    }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "字幕编辑",
            subtitle = task?.displayName ?: "加载中…",
            onBack = onBack,
            actions = {
                GlassIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    contentDescription = "播放视频",
                    onClick = { task?.let { onOpenPlayer(it.id) } },
                    enabled = task != null,
                    tint = colors.primary,
                )
                GlassIconButton(
                    icon = Icons.Rounded.Schedule,
                    contentDescription = "字幕时间轴偏移",
                    onClick = { showOffsetDialog = true },
                    enabled = task != null,
                )
                GlassIconButton(
                    icon = Icons.Rounded.FileDownload,
                    contentDescription = "导出字幕",
                    onClick = { showExportDialog = true },
                    enabled = task != null,
                    tint = colors.primary,
                )
            },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
        ) {
            // Player + synced caption preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (player != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = true
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShutterBackgroundColor(android.graphics.Color.BLACK)
                                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                                this.player = player
                            }
                        },
                        update = { it.player = player },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(34.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(if (task == null) "正在加载任务…" else "无法打开视频预览", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.65f))
                    }
                }
                if (playerError != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "视频预览加载失败：${playerError}\n文件访问权限可能已失效；字幕编辑与导出仍可使用。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
                activeCue?.let { cue ->
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 18.dp, vertical = 44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.58f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val primary = cue.translation.ifBlank { cue.text }
                        Text(
                            primary,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (cue.translation.isNotBlank() && cue.text.isNotBlank()) {
                            Text(
                                cue.text,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.82f),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "搜索原文或译文…",
                singleLine = true,
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.DeleteSweep,
                            contentDescription = "清除搜索",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier
                                .clickable { searchQuery = "" }
                                .padding(6.dp),
                        )
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (searchQuery.isNotBlank()) "匹配 ${filtered.size} / ${cues.size} 条字幕"
                        else "共 ${cues.size} 条字幕 · 点击卡片定位，展开可编辑",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (task != null) {
                        Text(
                            "${Languages.byCode(task?.sourceLanguage ?: "auto").labelZh} → ${Languages.byCode(task?.targetLanguage ?: "zh").labelZh} · ${formatDuration(task?.durationMs ?: 0L)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                GlassChip(
                    text = "导出",
                    icon = Icons.Rounded.FileDownload,
                    onClick = { showExportDialog = true },
                    accent = colors.primary,
                )
            }
            Spacer(Modifier.height(8.dp))

            if (task?.status == TaskStatus.FAILED) {
                BannerMessage(
                    text = "任务尚未完成：${task?.errorMessage ?: "处理失败"}。请返回任务列表重试后再编辑完整字幕。",
                    severity = BannerSeverity.Warning,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }

            if (cues.isEmpty()) {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(22.dp),
                ) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            when {
                                task == null -> "正在加载任务…"
                                task?.status == TaskStatus.COMPLETED -> "没有识别到字幕内容"
                                else -> "字幕仍在生成中"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "原始音频可能没有可识别的语音。可返回任务列表查看任务状态，或更换识别服务后重试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 30.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { cue ->
                        val displayIndex = cues.indexOfFirst { it.id == cue.id } + 1
                        CueCard(
                            cue = cue,
                            displayIndex = displayIndex,
                            isActive = cue.id == activeCue?.id,
                            expanded = expandedCueId == cue.id,
                            busy = busyCueId == cue.id,
                            onToggle = {
                                expandedCueId = if (expandedCueId == cue.id) null else cue.id
                                player?.seekTo(cue.startMs)
                            },
                            onPlay = {
                                player?.seekTo(cue.startMs)
                                player?.play()
                            },
                            onSave = { start, end, source, translation ->
                                viewModel.saveCue(cue, start, end, source, translation)
                            },
                            onRetranslate = { viewModel.retranslateCue(cue) },
                            onRetranscribe = { viewModel.retranscribeCue(cue) },
                        )
                    }
                }
            }
        }
    }

    if (showExportDialog) {
        GlassDialog(onDismissRequest = { showExportDialog = false }) {
            Text("导出字幕", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                "选择格式与内容后，在系统文件选择器中指定保存位置。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text("字幕格式", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Spacer(Modifier.height(7.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFormat.entries.forEach { format ->
                    GlassChip(
                        text = format.labelZh,
                        selected = exportFormat == format,
                        onClick = { exportFormat = format },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("导出内容", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Spacer(Modifier.height(7.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportContent.entries.forEach { content ->
                    GlassChip(
                        text = content.labelZh,
                        selected = exportContent == content,
                        onClick = { exportContent = content },
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            val missingTranslation = cues.count { it.translation.isBlank() }
            val t = task
            val previewCount = SubtitleFormatter.visibleCues(cues, exportContent, t?.subtitleOffsetMs ?: 0L).size
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (extra.dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    "文件名：${t?.let { "${sanitizeFileName(it.displayName)}.${Languages.byCode(it.targetLanguage).code}.${exportFormat.extension}" } ?: "-"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "将导出 $previewCount 条字幕" + if (exportContent != ExportContent.SOURCE && missingTranslation > 0) "（其中 $missingTranslation 条尚未翻译，将被跳过）" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (previewCount == 0) colors.error else colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "取消",
                    onClick = { showExportDialog = false },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                )
                GlassButton(
                    text = "选择保存位置",
                    onClick = { beginExport(exportFormat, exportContent) },
                    modifier = Modifier.weight(1.3f),
                    loading = exporting,
                    enabled = previewCount > 0,
                    leadingIcon = Icons.Rounded.FileDownload,
                )
            }
        }
    }

    if (showOffsetDialog) {
        val offsetMs = task?.subtitleOffsetMs ?: 0L
        GlassDialog(onDismissRequest = { showOffsetDialog = false }) {
            Text("字幕时间轴偏移", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(
                PlayerOffsetFormatter.label(offsetMs) + "（正数延后字幕、负数提前字幕，导出文件同样生效）",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1000L to "-1 秒", -500L to "-0.5 秒", -100L to "-0.1 秒", 100L to "+0.1 秒", 500L to "+0.5 秒", 1000L to "+1 秒").forEach { (d, label) ->
                    GlassChip(text = label, selected = false, onClick = { viewModel.updateSubtitleOffset(offsetMs + d) })
                }
                GlassChip(text = "归零", selected = offsetMs == 0L, onClick = { viewModel.updateSubtitleOffset(0L) })
            }
            Spacer(Modifier.height(18.dp))
            GlassButton(
                text = "完成",
                onClick = { showOffsetDialog = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CueCard(
    cue: SubtitleCue,
    displayIndex: Int,
    isActive: Boolean,
    expanded: Boolean,
    busy: Boolean,
    onToggle: () -> Unit,
    onPlay: () -> Unit,
    onSave: (Long, Long, String, String) -> Unit,
    onRetranslate: () -> Unit,
    onRetranscribe: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val reduceMotion = LuminaTheme.reduceMotion
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 220),
        label = "cueChevron",
    )
    val shape = RoundedCornerShape(24.dp)
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isActive) {
                    Modifier.border(1.dp, colors.primary.copy(alpha = 0.55f), shape)
                } else Modifier
            ),
        shape = shape,
        onClick = onToggle,
        glowColor = if (isActive) colors.primary else colors.secondary,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.width(56.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isActive) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(colors.primary))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        "#$displayIndex",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isActive) colors.primary else colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(formatPreciseTime(cue.startMs), style = MaterialTheme.typography.labelSmall, color = colors.primary)
                Text(formatPreciseTime(cue.endMs), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant.copy(alpha = 0.8f))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                if (cue.translation.isNotBlank()) {
                    Text(cue.translation, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                    Spacer(Modifier.height(3.dp))
                }
                Text(
                    cue.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = if (expanded) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cue.translation.isBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("尚未翻译", style = MaterialTheme.typography.labelSmall, color = extra.warning)
                }
                if (cue.status == CueStatus.EDITED) {
                    Spacer(Modifier.height(4.dp))
                    Text("已手动编辑", style = MaterialTheme.typography.labelSmall, color = extra.info.copy(alpha = 0.85f))
                }
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassIconButton(
                    icon = Icons.Rounded.PlayArrow,
                    contentDescription = "从该句开始播放",
                    onClick = onPlay,
                    size = 34.dp,
                    tint = colors.primary,
                )
                GlassIconButton(
                    icon = if (expanded) Icons.Rounded.Edit else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "收起编辑" else "编辑该句",
                    onClick = onToggle,
                    size = 34.dp,
                    tint = if (expanded) colors.secondary else colors.onSurfaceVariant,
                    modifier = if (!expanded) Modifier.graphicsLayer { rotationZ = 0f } else Modifier,
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(top = 12.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color.White.copy(alpha = if (extra.dark) 0.10f else 0.5f))
                )
                Spacer(Modifier.height(12.dp))
                CueEditor(
                    cue = cue,
                    busy = busy,
                    onSave = onSave,
                    onRetranslate = onRetranslate,
                    onRetranscribe = onRetranscribe,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CueEditor(
    cue: SubtitleCue,
    busy: Boolean,
    onSave: (Long, Long, String, String) -> Unit,
    onRetranslate: () -> Unit,
    onRetranscribe: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var startInput by remember(cue.id, cue.updatedAt) { mutableStateOf(formatTimecodeInput(cue.startMs)) }
    var endInput by remember(cue.id, cue.updatedAt) { mutableStateOf(formatTimecodeInput(cue.endMs)) }
    var sourceInput by remember(cue.id, cue.updatedAt) { mutableStateOf(cue.text) }
    var translationInput by remember(cue.id, cue.updatedAt) { mutableStateOf(cue.translation) }
    var error by remember(cue.id) { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(
                value = startInput,
                onValueChange = { startInput = it; error = null },
                label = "开始时间",
                placeholder = "00:00:00,000",
                modifier = Modifier.weight(1f),
                readOnly = busy,
            )
            GlassTextField(
                value = endInput,
                onValueChange = { endInput = it; error = null },
                label = "结束时间",
                placeholder = "00:00:02,500",
                modifier = Modifier.weight(1f),
                readOnly = busy,
            )
        }
        GlassTextField(
            value = sourceInput,
            onValueChange = { sourceInput = it; error = null },
            label = "原文字幕",
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            minLines = 2,
            readOnly = busy,
        )
        GlassTextField(
            value = translationInput,
            onValueChange = { translationInput = it },
            label = "译文",
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            minLines = 2,
            readOnly = busy,
        )
        error?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = colors.error)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassButton(
                text = "保存修改",
                onClick = {
                    val start = SubtitleFormatter.parseTimecode(startInput)
                    val end = SubtitleFormatter.parseTimecode(endInput)
                    when {
                        start == null || end == null -> error = "时间格式无效，请使用 HH:MM:SS,mmm 或 MM:SS.mmm"
                        end <= start -> error = "结束时间必须晚于开始时间"
                        sourceInput.isBlank() -> error = "原文字幕不能为空"
                        else -> {
                            error = null
                            onSave(start, end, sourceInput, translationInput)
                        }
                    }
                },
                enabled = !busy,
                style = GlassButtonStyle.Primary,
                leadingIcon = Icons.Rounded.Edit,
                height = 40.dp,
            )
            GlassButton(
                text = "重新翻译",
                onClick = onRetranslate,
                enabled = !busy,
                loading = busy,
                style = GlassButtonStyle.Secondary,
                leadingIcon = Icons.Rounded.Refresh,
                height = 40.dp,
            )
            GlassButton(
                text = "重新识别",
                onClick = onRetranscribe,
                enabled = !busy,
                style = GlassButtonStyle.Secondary,
                leadingIcon = Icons.Rounded.Subtitles,
                height = 40.dp,
            )
        }
        Text(
            "时间格式 HH:MM:SS,mmm。重新翻译会结合前后句上下文；重新识别会从原视频截取该句音频（约 ±0.15 秒）重新调用语音识别，并自动重译。",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 16.sp,
        )
    }
}


private object PlayerOffsetFormatter {
    fun label(offsetMs: Long): String {
        val absS = java.util.Locale.US.let { String.format(it, "%.1f", kotlin.math.abs(offsetMs) / 1000.0) }.removeSuffix(".0")
        return when {
            offsetMs > 0 -> "当前：延后 ${absS} 秒"
            offsetMs < 0 -> "当前：提前 ${absS} 秒"
            else -> "当前：未偏移（0 秒）"
        }
    }
}
