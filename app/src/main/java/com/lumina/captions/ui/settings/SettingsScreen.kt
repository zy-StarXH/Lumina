package com.lumina.captions.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.AppSettings
import com.lumina.captions.domain.model.CaptureMode
import com.lumina.captions.domain.model.Languages
import com.lumina.captions.domain.model.PerformanceMode
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.domain.model.ThemeMode
import com.lumina.captions.domain.model.UsageRecord
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassDialog
import com.lumina.captions.ui.components.GlassProgressBar
import com.lumina.captions.ui.components.GlassSelectField
import com.lumina.captions.ui.components.GlassTextField
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.OverlayStyleControls
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.components.ToggleRow
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.formatDateTime
import com.lumina.captions.util.formatDuration
import com.lumina.captions.util.formatUsd
import java.util.Locale
import kotlin.math.roundToInt

private enum class ConfirmAction { ClearUsage, ClearKeys, ResetSettings }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenProviders: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val settings = state.settings
    val usage = state.usage
    var confirmAction by remember { mutableStateOf<ConfirmAction?>(null) }
    var limitText by remember(settings.spendLimitUsd) {
        mutableStateOf(if (settings.spendLimitUsd == 0.0) "0" else settings.spendLimitUsd.toString())
    }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "设置",
            subtitle = "外观动效、字幕语言、悬浮窗、用量与隐私",
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // ---------------- Appearance ----------------
            item(key = "appearance") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(title = "外观与动效", subtitle = "深色/浅色主题、性能与过渡动画")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(18.dp)) {
                        Text("主题", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                GlassChip(
                                    text = mode.labelZh,
                                    selected = settings.themeMode == mode,
                                    onClick = { viewModel.update { it.copy(themeMode = mode) } },
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("性能模式", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PerformanceMode.entries.forEach { mode ->
                                GlassChip(
                                    text = mode.labelZh,
                                    selected = settings.performanceMode == mode,
                                    onClick = { viewModel.update { it.copy(performanceMode = mode) } },
                                    accent = colors.secondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when (settings.performanceMode) {
                                PerformanceMode.SMOOTH -> "优先高刷新率与完整过渡动效，适合插电或短时间使用。"
                                PerformanceMode.BALANCED -> "默认模式：保留轻量动效与字幕平滑过渡，兼顾流畅与耗电。"
                                PerformanceMode.POWER_SAVER -> "降低动画频率、关闭流光扫过与高刷新率请求，适合长时间实时字幕。"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        ToggleRow(
                            title = "减少动画",
                            subtitle = "关闭卡片弹性缩放、字幕淡入与悬浮窗律动（系统无障碍偏好优先）",
                            checked = settings.reduceMotion,
                            onCheckedChange = { value -> viewModel.update { it.copy(reduceMotion = value) } },
                        )
                        Spacer(Modifier.height(12.dp))
                        ToggleRow(
                            title = "高刷新率",
                            subtitle = "在流畅/均衡模式下请求屏幕支持的最高刷新率；省电模式与系统省电时自动关闭",
                            checked = settings.highRefreshRate,
                            onCheckedChange = { value -> viewModel.update { it.copy(highRefreshRate = value) } },
                        )
                        Spacer(Modifier.height(12.dp))
                        ToggleRow(
                            title = "触感反馈",
                            subtitle = "点击卡片与按钮时触发轻微系统触感",
                            checked = settings.hapticsEnabled,
                            onCheckedChange = { value -> viewModel.update { it.copy(hapticsEnabled = value) } },
                        )
                    }
                }
            }

            // ---------------- Subtitles & translation ----------------
            item(key = "subtitles") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(title = "字幕与翻译", subtitle = "默认语言、分段长度、术语表与翻译指令")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(18.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassSelectField(
                                label = "默认源语言",
                                selectedText = Languages.byCode(settings.sourceLanguage).displayName,
                                options = Languages.all.map { it.displayName },
                                onSelect = { index -> viewModel.update { it.copy(sourceLanguage = Languages.all[index].code) } },
                                modifier = Modifier.weight(1f),
                            )
                            GlassSelectField(
                                label = "默认目标语言",
                                selectedText = Languages.byCode(settings.targetLanguage).displayName,
                                options = Languages.targets.map { it.displayName },
                                onSelect = { index -> viewModel.update { it.copy(targetLanguage = Languages.targets[index].code) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("默认字幕显示", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubtitleDisplayMode.entries.forEach { mode ->
                                GlassChip(
                                    text = mode.labelZh,
                                    selected = settings.subtitleMode == mode,
                                    onClick = {
                                        viewModel.update { it.copy(subtitleMode = mode, overlay = it.overlay.copy(mode = mode)) }
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("视频音频分段长度", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 20, 25, 30, 40).forEach { seconds ->
                                GlassChip(
                                    text = "${seconds}s",
                                    selected = settings.videoSegmentSeconds == seconds,
                                    onClick = { viewModel.update { it.copy(videoSegmentSeconds = seconds) } },
                                    accent = colors.secondary,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "更短的分段让时间戳更细、并行度更高，但 API 请求数更多；25 秒是通用默认值。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        GlassTextField(
                            value = settings.glossaryText,
                            onValueChange = { value -> viewModel.update { it.copy(glossaryText = value) } },
                            label = "自定义术语表（每行：原文=译文）",
                            placeholder = "Lumina=流光字幕\nTransformer=变换器模型\nSenpai=前辈",
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            minLines = 3,
                            supportingText = "实时字幕与视频翻译都会把术语表加入翻译提示词；以 =、: 或 → 分隔",
                        )
                        Spacer(Modifier.height(10.dp))
                        GlassTextField(
                            value = settings.customTranslationPrompt,
                            onValueChange = { value -> viewModel.update { it.copy(customTranslationPrompt = value) } },
                            label = "附加翻译指令",
                            placeholder = "例如：保留角色称呼，语气自然口语化，适合中文字幕。",
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            minLines = 2,
                            supportingText = "附加到内置字幕翻译提示词后，对所有翻译服务生效",
                        )
                    }
                }
            }

            // ---------------- Realtime & overlay ----------------
            item(key = "overlay") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(title = "实时字幕与悬浮窗", subtitle = "默认音频来源与悬浮字幕样式")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(18.dp)) {
                        Text("默认音频来源", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CaptureMode.entries.forEach { mode ->
                                GlassChip(
                                    text = mode.labelZh,
                                    selected = settings.captureMode == mode,
                                    onClick = { viewModel.update { it.copy(captureMode = mode) } },
                                    leadingDot = true,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "内部音频模式通过 MediaProjection 授权的 AudioPlaybackCapture 采集其他 App 媒体音量；若目标应用禁止采集或受 DRM 保护，实时页会提示静音，可改用麦克风模式。",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(18.dp))
                        OverlayStyleControls(
                            overlay = settings.overlay,
                            onUpdate = viewModel::updateOverlay,
                        )
                    }
                }
            }

            // ---------------- Usage & cost ----------------
            item(key = "usage") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(
                        title = "用量与费用",
                        subtitle = "按你填写的模型单价估算，实际以服务商账单为准",
                        trailing = {
                            GlassChip(text = "调整单价", onClick = onOpenProviders, icon = Icons.Rounded.Key)
                        },
                    )
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), glowColor = extra.success, contentPadding = PaddingValues(18.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            UsageStatBox(
                                label = "本月估算",
                                value = formatUsd(usage.monthCostUsd),
                                accent = colors.primary,
                                modifier = Modifier.weight(1f),
                            )
                            UsageStatBox(
                                label = "累计估算",
                                value = formatUsd(usage.totalCostUsd),
                                accent = colors.secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (extra.dark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.5f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            MiniStat("API 调用", "${usage.totalCalls} 次")
                            MiniStat("识别音频", formatDuration((usage.asrSeconds * 1000).toLong()))
                            MiniStat("翻译 tokens", String.format(Locale.US, "%.1fk", usage.translationTokens / 1000.0))
                        }
                        Spacer(Modifier.height(14.dp))
                        ToggleRow(
                            title = "启用每月消费上限",
                            subtitle = "估算费用达到上限后，在下次 AI 请求前阻止并明确提示；演示模式不受限",
                            checked = settings.spendLimitEnabled,
                            onCheckedChange = { value -> viewModel.update { it.copy(spendLimitEnabled = value) } },
                        )
                        if (settings.spendLimitEnabled) {
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                GlassTextField(
                                    value = limitText,
                                    onValueChange = { raw ->
                                        val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(8)
                                        limitText = filtered
                                        filtered.toDoubleOrNull()?.let { parsed ->
                                            viewModel.update { it.copy(spendLimitUsd = parsed.coerceIn(0.0, 100000.0)) }
                                        }
                                    },
                                    label = "每月上限（美元）",
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                                Column(horizontalAlignment = Alignment.End) {
                                    val cap = settings.spendLimitUsd
                                    val ratio = if (cap > 0) (usage.monthCostUsd / cap).toFloat() else 1f
                                    Text(
                                        "${(ratio.coerceIn(0f, 9f) * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (usage.monthCostUsd >= cap) colors.error else colors.primary,
                                    )
                                    Text("已用额度", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            val cap = settings.spendLimitUsd
                            val ratio = if (cap > 0) (usage.monthCostUsd / cap).toFloat() else 1f
                            GlassProgressBar(
                                progress = ratio.coerceIn(0f, 1f),
                                active = false,
                                colorStart = if (ratio >= 1f) colors.error else colors.primary,
                                colorEnd = if (ratio >= 1f) colors.error else colors.secondary,
                            )
                            if (usage.monthCostUsd >= cap) {
                                Spacer(Modifier.height(10.dp))
                                BannerMessage(
                                    text = "本月估算费用已达到上限，新的真实 AI 请求会被阻止。可调高上限、关闭限额，或等待下月重置。",
                                    severity = BannerSeverity.Warning,
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("最近用量记录", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                            if (usage.records.isNotEmpty()) {
                                GlassChip(
                                    text = "清除记录",
                                    icon = Icons.Rounded.DeleteOutline,
                                    onClick = { confirmAction = ConfirmAction.ClearUsage },
                                )
                            }
                        }
                        if (usage.records.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "还没有调用记录。使用真实 AI 服务后，这里会显示每次识别/翻译的估算费用；演示模式不产生费用。",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        } else {
                            Spacer(Modifier.height(6.dp))
                            usage.records.take(6).forEachIndexed { index, record ->
                                if (index > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = if (extra.dark) 0.07f else 0.45f))
                                    )
                                }
                                UsageRow(record)
                            }
                            if (usage.records.size > 6) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "仅显示最近 6 条，共 ${usage.records.size} 条记录",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // ---------------- Data & privacy ----------------
            item(key = "privacy") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(title = "数据与隐私", subtitle = "本地优先、最小化上传、密钥加密")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), glowColor = extra.success, contentPadding = PaddingValues(18.dp)) {
                        PrivacyRow(Icons.Rounded.Lock, "API Key 加密", "使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密，密文存于应用私有存储；不写入 Room、日志或系统备份。")
                        Spacer(Modifier.height(12.dp))
                        PrivacyRow(Icons.Rounded.Security, "不上传完整视频", "视频与音频提取全部在本机完成；仅将识别所需的 16 kHz 单声道音频分片，以及翻译所需的字幕文本发送给你启用的服务商。")
                        Spacer(Modifier.height(12.dp))
                        PrivacyRow(Icons.Rounded.DeleteOutline, "实时音频不落盘保存", "实时字幕的临时 WAV 在每次识别请求完成后立即删除；字幕历史只保存在本次会话内存中，最多保留 40 条。")
                        Spacer(Modifier.height(12.dp))
                        PrivacyRow(Icons.Rounded.Shield, "强制 HTTPS 与密钥脱敏", "所有真实 AI 服务地址必须为 HTTPS；服务端错误信息在展示前会移除疑似 Key / Token 片段。")
                        Spacer(Modifier.height(14.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassButton(
                                text = "权限引导",
                                onClick = onOpenPermissions,
                                style = GlassButtonStyle.Tonal,
                                leadingIcon = Icons.Rounded.Shield,
                                height = 40.dp,
                            )
                            GlassButton(
                                text = "清理临时文件",
                                onClick = viewModel::cleanupTemporaryFiles,
                                style = GlassButtonStyle.Secondary,
                                leadingIcon = Icons.Rounded.DeleteOutline,
                                height = 40.dp,
                            )
                            GlassButton(
                                text = "清除全部 API Key",
                                onClick = { confirmAction = ConfirmAction.ClearKeys },
                                style = GlassButtonStyle.Danger,
                                leadingIcon = Icons.Rounded.Key,
                                height = 40.dp,
                            )
                            GlassButton(
                                text = "重置所有设置",
                                onClick = { confirmAction = ConfirmAction.ResetSettings },
                                style = GlassButtonStyle.Danger,
                                height = 40.dp,
                            )
                        }
                    }
                }
            }

            // ---------------- About ----------------
            item(key = "about") {
                GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(colors.primary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Lumina 字幕 1.2.0", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Text(
                                "Minimal Black & White · Kotlin / Jetpack Compose / Media3 / Room",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "本地优先的 AI 视频字幕与翻译工具：实时内部音频采集、悬浮双语字幕、视频断点续跑、多服务商自由组合。应用内不包含任何共享 API Key；请使用你自己的服务商密钥，并遵守当地法律与各平台使用条款。",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        lineHeight = 17.sp,
                    )
                }
            }
        }
    }

    confirmAction?.let { action ->
        val title = when (action) {
            ConfirmAction.ClearUsage -> "清除用量记录？"
            ConfirmAction.ClearKeys -> "清除全部 API Key？"
            ConfirmAction.ResetSettings -> "重置所有设置？"
        }
        val body = when (action) {
            ConfirmAction.ClearUsage -> "将删除所有本地用量与费用估算记录，已产生的实际账单不受影响。"
            ConfirmAction.ClearKeys -> "将销毁 Android Keystore 密钥并删除全部已保存的 API Key，正在使用真实服务的配置会切回离线演示模式；所有服务商模板与字幕任务保持不变。"
            ConfirmAction.ResetSettings -> "主题、语言、字幕、悬浮窗、用量上限与提示词等偏好将恢复默认；视频任务、字幕、API 配置与密钥不会删除。"
        }
        GlassDialog(onDismissRequest = { confirmAction = null }) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.height(10.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "取消",
                    onClick = { confirmAction = null },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                )
                GlassButton(
                    text = "确认",
                    onClick = {
                        when (action) {
                            ConfirmAction.ClearUsage -> viewModel.clearUsage()
                            ConfirmAction.ClearKeys -> viewModel.clearAllKeys()
                            ConfirmAction.ResetSettings -> viewModel.resetSettings()
                        }
                        confirmAction = null
                    },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Danger,
                )
            }
        }
    }
}

@Composable
private fun UsageStatBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(accent.copy(alpha = if (extra.dark) 0.12f else 0.09f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = if (extra.dark) accent else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun UsageRow(record: UsageRecord) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${record.providerName} · ${record.kind.labelZh}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${record.model} · ${if (record.units >= 1000) String.format(Locale.US, "%.1f", record.units / 1000.0) + "k" else String.format(Locale.US, "%.1f", record.units)} ${record.unitLabel} · ${formatDateTime(record.timestamp)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(formatUsd(record.costUsd), style = MaterialTheme.typography.labelLarge, color = colors.primary)
    }
}

@Composable
private fun PrivacyRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(colors.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 16.sp)
        }
    }
}
