package com.lumina.captions.ui.realtime

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.CaptureMode
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.domain.model.RealtimeLatencyProfile
import com.lumina.captions.ui.components.GlassSwitch
import com.lumina.captions.overlay.SubtitleOverlayController
import com.lumina.captions.realtime.RealtimeCaptionService
import com.lumina.captions.realtime.RealtimeStatus
import com.lumina.captions.realtime.RealtimeSubtitle
import com.lumina.captions.realtime.RealtimeUiState
import com.lumina.captions.ui.common.rememberResumeTick
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.GlassSelectField
import com.lumina.captions.ui.components.LiveWaveform
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.OverlayStyleControls
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.theme.LocalLuminaExtra
import com.lumina.captions.ui.theme.LocalReduceMotion
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.formatPreciseTime
import kotlin.math.roundToInt

@Composable
fun RealtimeScreen(
    viewModel: RealtimeViewModel,
    onOpenProviders: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val resumeTick = rememberResumeTick()
    val overlayAllowed = remember(resumeTick) { Settings.canDrawOverlays(context) }
    val recordAllowed = remember(resumeTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val asrActive = providers.firstOrNull { it.kind == AiKind.ASR && it.isActive }
    val translationActive = providers.firstOrNull { it.kind == AiKind.TRANSLATION && it.isActive }
    val active = state.isActive
    val effectiveMode = if (active) state.captureMode else settings.captureMode
    var modeAwaitingRecord by remember { mutableStateOf(CaptureMode.INTERNAL_AUDIO) }
    var styleExpanded by rememberSaveable { mutableStateOf(false) }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    fun openOverlaySettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }.onFailure { toast("无法打开悬浮窗设置：${it.message}") }
    }

    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    RealtimeCaptionService.startIntent(context, CaptureMode.INTERNAL_AUDIO, result.resultCode, data),
                )
            }.onFailure { toast("启动实时字幕失败：${it.message}") }
        } else {
            toast("已取消屏幕/音频捕获授权，未开始实时字幕")
        }
    }
    val startMicService: () -> Unit = {
        runCatching {
            ContextCompat.startForegroundService(context, RealtimeCaptionService.startIntent(context, CaptureMode.MICROPHONE))
        }.onFailure { toast("启动麦克风采集失败：${it.message}") }
    }
    val recordPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            toast("需要「录音」权限才能采集内部音频或麦克风，请在权限引导中授权")
        } else if (modeAwaitingRecord == CaptureMode.INTERNAL_AUDIO) {
            runCatching { RealtimeCaptionService.createScreenCaptureIntent(context) }
                .onSuccess { projectionLauncher.launch(it) }
                .onFailure { toast("无法创建屏幕捕获授权请求：${it.message}") }
        } else {
            startMicService()
        }
    }

    val beginStart: () -> Unit = {
        val mode = settings.captureMode
        when {
            asrActive == null || translationActive == null -> {
                toast("请先在「AI 服务」中启用语音识别与翻译服务")
                onOpenProviders()
            }
            mode == CaptureMode.INTERNAL_AUDIO && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> {
                viewModel.setCaptureMode(CaptureMode.MICROPHONE)
                toast("Android 10 以下不支持内部音频采集，已切换为麦克风模式，请再次点击开始")
            }
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> {
                modeAwaitingRecord = mode
                recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            mode == CaptureMode.INTERNAL_AUDIO -> {
                runCatching { RealtimeCaptionService.createScreenCaptureIntent(context) }
                    .onSuccess { projectionLauncher.launch(it) }
                    .onFailure { toast("无法创建屏幕捕获授权请求：${it.message}") }
            }
            else -> startMicService()
        }
    }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "实时字幕",
            subtitle = "内部音频采集 · VAD 分段 · 悬浮双语字幕",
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
            item(key = "control") {
                RealtimeControlCard(
                    state = state,
                    mode = effectiveMode,
                    asrActive = asrActive,
                    translationActive = translationActive,
                    sourceLanguage = settings.sourceLanguage,
                    targetLanguage = settings.targetLanguage,
                    subtitleMode = settings.subtitleMode,
                    meterFlow = viewModel.meter,
                    onSourceLanguage = viewModel::setSourceLanguage,
                    onTargetLanguage = viewModel::setTargetLanguage,
                    onSubtitleMode = viewModel::setSubtitleMode,
                    onCaptureMode = viewModel::setCaptureMode,
                    latencyProfile = RealtimeLatencyProfile.fromName(settings.realtimeLatencyProfile),
                    onLatencyProfile = { profile -> viewModel.updateSettings { it.copy(realtimeLatencyProfile = profile.name) } },
                    autoPauseEnabled = settings.autoPauseOnExternalSilence,
                    onAutoPauseChange = { enabled -> viewModel.updateSettings { it.copy(autoPauseOnExternalSilence = enabled) } },
                    onOpenProviders = onOpenProviders,
                    onStart = beginStart,
                    onPause = { viewModel.pause(context) },
                    onResume = { viewModel.resume(context) },
                    onStop = { viewModel.stop(context) },
                )
            }

            if (!overlayAllowed && !state.paused) {
                item(key = "overlay_banner") {
                    BannerMessage(
                        text = "尚未开启悬浮窗权限：实时字幕只能在当前应用内预览，切换到视频 App 后不会悬浮显示。",
                        severity = BannerSeverity.Warning,
                        actionText = "授权悬浮窗",
                        onAction = { openOverlaySettings() },
                    )
                }
            }
            if (!recordAllowed) {
                item(key = "record_banner") {
                    BannerMessage(
                        text = "尚未授予「录音」权限。Android 采集系统内部音频同样要求录音权限；点击开始时会再次请求。",
                        severity = BannerSeverity.Info,
                    )
                }
            }
            state.error?.let { error ->
                item(key = "error_banner") {
                    BannerMessage(text = error, severity = BannerSeverity.Error)
                }
            }
            state.captureWarning?.let { warning ->
                if (!state.paused) {
                    item(key = "capture_warning") {
                        BannerMessage(
                            text = warning,
                            severity = BannerSeverity.Warning,
                            actionText = "查看权限与降级说明",
                            onAction = onOpenPermissions,
                        )
                    }
                }
            }
            state.pipelineWarning?.let { warning ->
                item(key = "pipeline_warning") {
                    BannerMessage(
                        text = warning,
                        severity = BannerSeverity.Warning,
                        actionText = "检查 AI 服务",
                        onAction = onOpenProviders,
                    )
                }
            }

            item(key = "preview") {
                RealtimePreviewCard(
                    current = state.current,
                    mode = settings.subtitleMode,
                    paused = state.paused || state.autoPaused,
                    autoPaused = state.autoPaused,
                )
            }

            item(key = "style") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(18.dp),
                ) {
                    val chevron by animateFloatAsState(
                        targetValue = if (styleExpanded) 180f else 0f,
                        animationSpec = tween(if (LocalReduceMotion.current) 0 else 240),
                        label = "styleChevron",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { styleExpanded = !styleExpanded }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.primary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = colors.primary, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("悬浮窗样式", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Text(
                                "${settings.overlay.widthDp} dp · ${(settings.overlay.opacity * 100).roundToInt()}% · ${settings.overlay.theme.labelZh}" +
                                    if (settings.overlay.clickThrough) " · 穿透中" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = if (styleExpanded) "收起样式设置" else "展开样式设置",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.graphicsLayer { rotationZ = chevron },
                        )
                    }
                    AnimatedVisibility(visible = styleExpanded) {
                        Column(Modifier.padding(top = 14.dp)) {
                            OverlayStyleControls(
                                overlay = settings.overlay,
                                onUpdate = viewModel::updateOverlay,
                            )
                        }
                    }
                }
            }

            item(key = "history_header") {
                SectionTitle(
                    title = "历史字幕",
                    subtitle = "本次会话最近确认的片段（不写入长期存储）",
                    trailing = {
                        if (state.history.isNotEmpty()) {
                            GlassChip(text = "${state.history.size} 条", selected = false)
                        }
                    },
                )
            }
            if (state.history.isEmpty()) {
                item(key = "history_empty") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(18.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (active) "正在聆听音频。语音经 VAD 确认后，双语字幕会依次显示在这里和悬浮窗中。" else "开始实时字幕后，已确认的双语片段会保留在这里，方便回看。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                val history = state.history.asReversed().take(12)
                items(history.size, key = { "history_${history[it].sequence}_${history[it].timestamp}" }) { index ->
                    HistoryItemCard(history[index])
                }
            }
        }
    }
}

@Composable
private fun RealtimeControlCard(
    state: RealtimeUiState,
    mode: CaptureMode,
    asrActive: ProviderConfig?,
    translationActive: ProviderConfig?,
    sourceLanguage: String,
    targetLanguage: String,
    subtitleMode: SubtitleDisplayMode,
    meterFlow: kotlinx.coroutines.flow.StateFlow<com.lumina.captions.ui.components.AudioMeter>,
    onSourceLanguage: (String) -> Unit,
    onTargetLanguage: (String) -> Unit,
    onSubtitleMode: (SubtitleDisplayMode) -> Unit,
    onCaptureMode: (CaptureMode) -> Unit,
    latencyProfile: RealtimeLatencyProfile,
    onLatencyProfile: (RealtimeLatencyProfile) -> Unit,
    autoPauseEnabled: Boolean,
    onAutoPauseChange: (Boolean) -> Unit,
    onOpenProviders: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val active = state.isActive
    val statusColor = when {
        state.status == RealtimeStatus.ERROR -> colors.error
        state.paused -> extra.warning
        state.status == RealtimeStatus.RUNNING -> extra.success
        state.status == RealtimeStatus.STARTING || state.status == RealtimeStatus.STOPPING -> extra.info
        else -> colors.onSurfaceVariant
    }
    val headline = when {
        state.status == RealtimeStatus.ERROR -> "实时字幕已停止"
        state.status == RealtimeStatus.STARTING -> "正在准备音频采集…"
        state.paused -> "字幕已暂停"
        state.autoPaused -> "外部播放已暂停 · 已停止请求"
        state.status == RealtimeStatus.RUNNING -> "正在聆听视频声音"
        state.status == RealtimeStatus.STOPPING -> "正在结束…"
        else -> "准备开始实时字幕"
    }
    val subline = when {
        state.status == RealtimeStatus.ERROR -> state.error ?: "可重新开始或检查权限/服务配置"
        pausedOrIdle(state) -> state.message
        else -> "VAD 自动检测语音并分段，确认后结合上下文翻译"
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        glowColor = statusColor,
        contentPadding = PaddingValues(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusColor.copy(alpha = 0.15f))
                        .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(50))
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        when {
                            state.autoPaused -> "外部已暂停"
                            state.status == RealtimeStatus.RUNNING && !state.paused -> "LIVE 识别中"
                            else -> state.status.labelZh
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (extra.dark) statusColor else colors.onSurface,
                    )
                }
                GlassChip(
                    text = state.translationLatencyMs?.let { "译文 ${"%.1f".format(it / 1000f)}s" }
                        ?: state.latencyMs?.let { "原文 ${"%.1f".format(it / 1000f)}s" }
                        ?: "延迟自动测量",
                    accent = extra.info,
                    leadingDot = false,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(headline, style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
        Spacer(Modifier.height(5.dp))
        Text(subline, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, lineHeight = 19.sp)

        LiveWaveform(
            meterFlow = meterFlow,
            active = state.status == RealtimeStatus.RUNNING,
            paused = state.paused,
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
                .padding(vertical = 8.dp),
        )

        // Languages
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSelectField(
                label = "源语言",
                selectedText = Languages.byCode(sourceLanguage).displayName,
                options = Languages.all.map { it.displayName },
                onSelect = { index -> onSourceLanguage(Languages.all[index].code) },
                enabled = !active,
                modifier = Modifier.weight(1f),
            )
            GlassSelectField(
                label = "目标语言",
                selectedText = Languages.byCode(targetLanguage).displayName,
                options = Languages.targets.map { it.displayName },
                onSelect = { index -> onTargetLanguage(Languages.targets[index].code) },
                enabled = !active,
                modifier = Modifier.weight(1f),
            )
        }
        if (active) {
            Spacer(Modifier.height(6.dp))
            Text(
                "语言与音频来源在本次会话中固定；结束字幕后可修改并重新开始。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))

        Text("字幕显示", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtitleDisplayMode.entries.forEach { option ->
                GlassChip(
                    text = option.labelZh,
                    selected = subtitleMode == option,
                    onClick = { onSubtitleMode(option) },
                    icon = if (option == SubtitleDisplayMode.BILINGUAL) Icons.Rounded.Subtitles else null,
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Text("音频来源", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CaptureMode.entries.forEach { option ->
                GlassChip(
                    text = option.labelZh,
                    selected = mode == option,
                    enabled = !active,
                    onClick = { onCaptureMode(option) },
                    leadingDot = true,
                    accent = if (option == CaptureMode.INTERNAL_AUDIO) extra.info else colors.secondary,
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            when {
                mode == CaptureMode.INTERNAL_AUDIO && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                    "当前系统低于 Android 10，不支持内部音频捕获，请选择麦克风模式。"
                mode == CaptureMode.INTERNAL_AUDIO ->
                    "通过系统 AudioPlaybackCapture 采集其他 App 的媒体音量，需要每次会话授权；禁止采集或 DRM 内容会自动提示静音，可改用麦克风。"
                else ->
                    "通过麦克风拾取扬声器声音，适合系统禁止内部采集的应用；请保持环境安静并靠近声源。"
            },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 16.sp,
        )

        Spacer(Modifier.height(16.dp))
        Text("识别延迟档位", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RealtimeLatencyProfile.entries.forEach { profile ->
                GlassChip(
                    text = profile.labelZh,
                    selected = latencyProfile == profile,
                    onClick = { onLatencyProfile(profile) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when (latencyProfile) {
                RealtimeLatencyProfile.LOW_LATENCY -> "句尾静音约 0.38s 即定稿，临时片约 1.2s；识别与翻译并行、预译结果自动复用，最省等待。"
                RealtimeLatencyProfile.BALANCED -> "句尾静音约 0.50s 定稿，临时片约 1.5s；兼顾断句完整与出字速度。"
                RealtimeLatencyProfile.ECONOMY -> "句尾静音约 0.62s 定稿，临时片约 2.0s；减少识别次数，最省模型额度。"
            } + (if (active) "（运行中切换即时生效）" else ""),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("外部暂停时自动停止请求（省额度）", style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (state.autoPaused) "已检测到外部播放暂停：模型请求已停止，恢复播放自动继续"
                    else "结合系统播放器状态与静音检测，暂停约 1.2–1.5s 后停止识别翻译，恢复声音自动继续",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.autoPaused) extra.warning else colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            GlassSwitch(checked = autoPauseEnabled, onCheckedChange = onAutoPauseChange)
        }
        Spacer(Modifier.height(14.dp))

        // Active services
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(if (extra.dark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.5f))
                .border(1.dp, Color.White.copy(alpha = if (extra.dark) 0.12f else 0.8f), RoundedCornerShape(18.dp))
                .clickable(onClick = onOpenProviders)
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ServiceLine(
                    icon = Icons.Rounded.Mic,
                    tint = extra.info,
                    label = "识别",
                    provider = asrActive,
                )
                ServiceLine(
                    icon = Icons.Rounded.GraphicEq,
                    tint = colors.secondary,
                    label = "翻译",
                    provider = translationActive,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "管理 AI 服务", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }

        Spacer(Modifier.height(16.dp))
        if (!active) {
            GlassButton(
                text = if (state.status == RealtimeStatus.ERROR) "重新开始实时字幕" else "开始实时字幕",
                onClick = onStart,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Rounded.PlayArrow,
                style = GlassButtonStyle.Primary,
                height = 54.dp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "内部音频模式会先请求录音权限，再弹出系统「录制或投射」确认；请选择共享整个屏幕并允许音频采集。",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(
                    text = if (state.paused) "恢复字幕" else "暂停字幕",
                    onClick = if (state.paused) onResume else onPause,
                    modifier = Modifier.weight(1f),
                    leadingIcon = if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    style = if (state.paused) GlassButtonStyle.Primary else GlassButtonStyle.Secondary,
                    height = 52.dp,
                )
                GlassButton(
                    text = "结束字幕",
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Rounded.Stop,
                    style = GlassButtonStyle.Danger,
                    height = 52.dp,
                )
            }
        }
    }
}

private fun pausedOrIdle(state: RealtimeUiState): Boolean =
    state.status == RealtimeStatus.IDLE || state.status == RealtimeStatus.PAUSED || state.status == RealtimeStatus.RUNNING

@Composable
private fun ServiceLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    provider: ProviderConfig?,
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            provider?.let { "${it.name} · ${it.model}" } ?: "未启用",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (provider?.builtInDemo == true) {
            Text("演示", style = MaterialTheme.typography.labelSmall, color = LuminaTheme.extra.warning)
        }
    }
}

private data class PreviewData(
    val sequence: Long,
    val source: String,
    val translation: String,
    val isFinal: Boolean,
    val translationError: String?,
)

@Composable
private fun RealtimePreviewCard(
    current: RealtimeSubtitle?,
    mode: SubtitleDisplayMode,
    paused: Boolean,
    autoPaused: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val reduceMotion = LocalReduceMotion.current
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        glowColor = colors.primary,
        contentPadding = PaddingValues(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("实时字幕预览", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            when {
                autoPaused -> GlassChip(text = "外部已暂停", accent = extra.warning, leadingDot = true, selected = true)
                paused -> GlassChip(text = "已暂停", accent = extra.warning, leadingDot = true, selected = true)
                current == null -> GlassChip(text = "等待语音", leadingDot = true)
                current.isFinal -> GlassChip(text = "已确认", accent = extra.success, selected = true, leadingDot = true)
                else -> GlassChip(text = "临时识别", accent = colors.primary, selected = true, leadingDot = true)
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 132.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(if (extra.dark) Color.Black.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.45f))
                .border(1.dp, Color.White.copy(alpha = if (extra.dark) 0.10f else 0.8f), RoundedCornerShape(22.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (current == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = colors.primary, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("字幕会实时出现在这里", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "临时识别结果平滑替换，确认后的译文结合最近上下文生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val preview = PreviewData(
                    sequence = current.sequence,
                    source = current.source,
                    translation = current.translation,
                    isFinal = current.isFinal,
                    translationError = current.translationError,
                )
                AnimatedContent(
                    targetState = preview,
                    transitionSpec = {
                        if (reduceMotion) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (fadeIn(tween(240)) + slideInVertically(tween(280)) { it / 9 }) togetherWith
                                (fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 12 })
                        }
                    },
                    label = "subtitlePreview",
                ) { item ->
                    val src = item.source.trim()
                    val tr = item.translation.trim()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        when (mode) {
                            SubtitleDisplayMode.SOURCE -> PreviewPrimary(text = src.ifBlank { "…" })
                            SubtitleDisplayMode.TRANSLATION -> {
                                if (tr.isNotBlank()) {
                                    PreviewPrimary(text = tr)
                                    if (src.isNotBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                        PreviewSecondary(text = src)
                                    }
                                } else {
                                    PreviewSecondary(text = src.ifBlank { "识别中…" })
                                    Spacer(Modifier.height(6.dp))
                                    PreviewPrimary(text = "翻译中…", muted = true)
                                }
                            }
                            SubtitleDisplayMode.BILINGUAL -> {
                                if (tr.isNotBlank()) {
                                    if (src.isNotBlank()) {
                                        PreviewSecondary(text = src)
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    PreviewPrimary(text = tr)
                                } else {
                                    PreviewSecondary(text = "翻译中…")
                                    Spacer(Modifier.height(6.dp))
                                    PreviewPrimary(text = src.ifBlank { "识别中…" })
                                }
                            }
                        }
                        if (!item.translationError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "翻译失败：${item.translationError}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewPrimary(text: String, muted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold),
        color = if (muted) colors.onSurfaceVariant else if (extra.dark) Color.White else colors.onSurface,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun PreviewSecondary(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun HistoryItemCard(item: RealtimeSubtitle) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        glowColor = colors.secondary,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val timeLabel = remember(item.timestamp) {
                java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(item.timestamp))
            }
            Text(
                timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                modifier = Modifier.width(60.dp),
            )
            Column(Modifier.weight(1f)) {
                if (item.translation.isNotBlank()) {
                    Text(item.translation, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                    Spacer(Modifier.height(3.dp))
                }
                Text(
                    item.source,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!item.translationError.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("翻译失败：${item.translationError}", style = MaterialTheme.typography.labelSmall, color = colors.error)
                }
            }
            item.latencyMs?.let { latency ->
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${"%.1f".format(latency / 1000f)}s", style = MaterialTheme.typography.labelMedium, color = extra.info)
                    Text("延迟", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}
