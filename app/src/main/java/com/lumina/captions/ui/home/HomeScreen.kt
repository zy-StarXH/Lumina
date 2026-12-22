package com.lumina.captions.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.GlassProgressBar
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.components.rememberFileBitmap
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.formatDuration
import com.lumina.captions.util.formatUsd
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigate: (String) -> Unit,
    onOpenEditor: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "Lumina 字幕",
            subtitle = "让每一帧声音，都被看懂",
            leading = { LogoMark() },
            actions = {
                GlassIconButton(
                    icon = Icons.Rounded.VerifiedUser,
                    contentDescription = "权限引导",
                    onClick = { onNavigate("permissions") },
                )
                GlassIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = "AI 服务",
                    onClick = { onNavigate("providers") },
                )
            },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 132.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "hero") {
                HeroCard(
                    asrName = state.asrActive?.name ?: "未启用",
                    translationName = state.translationActive?.name ?: "未启用",
                    realtimeActive = state.realtime.isActive,
                    realtimePaused = state.realtime.paused,
                    onOpenRealtime = { onNavigate("realtime") },
                    onOpenProviders = { onNavigate("providers") },
                )
            }

            item(key = "modes") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "实时字幕",
                        description = "捕获系统内部音频，悬浮窗同步显示双语字幕",
                        badge = "LIVE",
                        icon = Icons.Rounded.GraphicEq,
                        tintA = Color(0xFF22D3EE),
                        tintB = Color(0xFF3B82F6),
                        onClick = { onNavigate("realtime") },
                    )
                    ModeCard(
                        modifier = Modifier.weight(1f),
                        title = "视频翻译",
                        description = "导入视频，自动识别、翻译并导出多格式字幕",
                        badge = "STUDIO",
                        icon = Icons.Rounded.Movie,
                        tintA = Color(0xFFA78BFA),
                        tintB = Color(0xFFF472B6),
                        onClick = { onNavigate("video") },
                    )
                }
            }

            item(key = "services") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(
                        title = "AI 服务",
                        subtitle = "识别与翻译模型独立配置、独立切换",
                        trailing = {
                            GlassChip(
                                text = "管理",
                                onClick = { onNavigate("providers") },
                                icon = Icons.Rounded.ChevronRight,
                            )
                        },
                    )
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        glowColor = colors.secondary,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
                    ) {
                        ProviderRow(
                            kindLabel = "语音识别 ASR",
                            icon = Icons.Rounded.Mic,
                            accent = extra.info,
                            provider = state.asrActive,
                            onClick = { onNavigate("providers") },
                        )
                        Box(
                            Modifier
                                .padding(vertical = 12.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = if (extra.dark) 0.08f else 0.5f))
                        )
                        ProviderRow(
                            kindLabel = "字幕翻译",
                            icon = Icons.Rounded.Translate,
                            accent = colors.secondary,
                            provider = state.translationActive,
                            onClick = { onNavigate("providers") },
                        )
                        val demoActive = state.asrActive?.builtInDemo == true || state.translationActive?.builtInDemo == true
                        if (demoActive) {
                            Spacer(Modifier.height(12.dp))
                            BannerMessage(
                                text = "当前为离线演示模式：全流程可体验，但不会调用真实 AI 服务。填写 API Key 后启用任意真实服务即可切换。",
                                severity = BannerSeverity.Info,
                                actionText = "配置真实服务",
                                onAction = { onNavigate("providers") },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "本月估算用量",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                "${formatUsd(state.monthCostUsd)}  ·  查看明细",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onNavigate("settings") }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            item(key = "recent_header") {
                SectionTitle(
                    title = "最近任务",
                    subtitle = if (state.totalTasks > 0) "共 ${state.totalTasks} 个视频任务" else "导入一个视频，开始生成字幕",
                    trailing = if (state.totalTasks > 0) {
                        {
                            GlassChip(
                                text = "全部",
                                onClick = { onNavigate("video") },
                                icon = Icons.Rounded.ChevronRight,
                            )
                        }
                    } else null,
                )
            }

            if (state.tasks.isEmpty()) {
                item(key = "empty_tasks") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate("video") },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(22.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(colors.secondary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(26.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text("还没有视频字幕任务", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "支持 MP4 / MKV / MOV / WebM 等系统可解码格式，后台断点续传",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                items(state.tasks.take(3), key = { "task_${it.id}" }) { task ->
                    HomeTaskCard(
                        task = task,
                        onClick = {
                            if (task.status == TaskStatus.COMPLETED) onOpenEditor(task.id) else onNavigate("video")
                        },
                    )
                }
            }

            item(key = "guide") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    glowColor = extra.info,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("首次使用？完成权限与后台设置", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "悬浮窗、通知、录音与 ColorOS 电池优化逐项说明，确保实时字幕稳定运行。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        GlassButton(
                            text = "去设置",
                            onClick = { onNavigate("permissions") },
                            style = GlassButtonStyle.Tonal,
                            height = 42.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogoMark() {
    val extra = LuminaTheme.extra
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(extra.gradientStart, extra.gradientMid, extra.gradientEnd)))
            .border(1.dp, Color.White.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Subtitles, contentDescription = "Lumina 字幕", tint = extra.onGradient, modifier = Modifier.size(23.dp))
    }
}

@Composable
private fun HeroCard(
    asrName: String,
    translationName: String,
    realtimeActive: Boolean,
    realtimePaused: Boolean,
    onOpenRealtime: () -> Unit,
    onOpenProviders: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val dark = extra.dark
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(34.dp),
        glowColor = colors.secondary,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(22.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    "LIQUID GLASS · AI CAPTIONS",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold),
                    color = extra.info.copy(alpha = 0.9f),
                )
                Spacer(Modifier.height(10.dp))
                val gradient = Brush.linearGradient(listOf(extra.gradientStart, extra.gradientMid, extra.gradientEnd))
                Text(
                    text = "看懂任何\n语言的视频",
                    style = MaterialTheme.typography.headlineLarge.copy(fontSize = 29.sp, lineHeight = 36.sp),
                    color = Color.White,
                    modifier = Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(brush = gradient, blendMode = BlendMode.SrcIn)
                        },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "系统音频实时转写与翻译，或导入完整视频生成可编辑字幕。识别与翻译模型自由组合。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    lineHeight = 19.sp,
                )
            }
            Spacer(Modifier.width(8.dp))
            HeroOrb(modifier = Modifier.size(104.dp))
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(text = "VAD 动态分段", leadingDot = true, accent = extra.info)
            GlassChip(text = "上下文翻译", leadingDot = true, accent = colors.secondary)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(text = "11+ AI 适配器", leadingDot = true, accent = extra.success)
            GlassChip(text = "Keystore 加密", leadingDot = true, accent = extra.warning)
        }
        Spacer(Modifier.height(16.dp))
        // Compact live service strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = if (dark) 0.14f else 0.8f), RoundedCornerShape(18.dp))
                .clickable(onClick = onOpenProviders)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (asrName.contains("演示") || translationName.contains("演示")) extra.warning else extra.success)
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "识别 · ${asrName.take(18)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "翻译 · ${translationName.take(18)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        if (realtimeActive || realtimePaused) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(extra.info.copy(alpha = 0.14f))
                    .border(1.dp, extra.info.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenRealtime)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (realtimePaused) extra.warning else extra.info)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (realtimePaused) "实时字幕已暂停 · 点击返回控制" else "实时字幕运行中 · 点击返回控制",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = extra.info, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
private fun HeroOrb(modifier: Modifier = Modifier) {
    val extra = LuminaTheme.extra
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.52f, h * 0.5f)
        // Outer glass ring
        drawCircle(
            brush = Brush.sweepGradient(
                listOf(Color.White.copy(alpha = 0.55f), extra.gradientStart.copy(alpha = 0.15f), Color.White.copy(alpha = 0.42f), extra.gradientEnd.copy(alpha = 0.25f), Color.White.copy(alpha = 0.55f)),
                center = center,
            ),
            radius = w * 0.47f,
            center = center,
            style = Stroke(width = w * 0.018f),
        )
        // Main liquid sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.55f), extra.gradientStart.copy(alpha = 0.75f), extra.gradientMid.copy(alpha = 0.85f), extra.gradientEnd.copy(alpha = 0.9f)),
                center = Offset(center.x - w * 0.12f, center.y - h * 0.14f),
                radius = w * 0.55f,
            ),
            radius = w * 0.34f,
            center = center,
        )
        // Inner refraction crescents
        drawArc(
            brush = Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent), center = center),
            startAngle = 195f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = Offset(center.x - w * 0.27f, center.y - h * 0.27f),
            size = androidx.compose.ui.geometry.Size(w * 0.54f, h * 0.54f),
            style = Stroke(width = w * 0.028f),
        )
        // Satellite droplets
        drawCircle(
            brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), extra.gradientStart.copy(alpha = 0.7f)), center = Offset(w * 0.89f, h * 0.2f), radius = w * 0.12f),
            radius = w * 0.075f,
            center = Offset(w * 0.87f, h * 0.2f),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.34f),
            radius = w * 0.035f,
            center = Offset(w * 0.16f, h * 0.8f),
        )
        // Tiny waveform glyph inside the orb
        val wave = Path()
        val startX = center.x - w * 0.16f
        val endX = center.x + w * 0.16f
        var x = startX
        var first = true
        while (x <= endX) {
            val t = (x - startX) / (endX - startX)
            val y = center.y + sin(t * 3f * PI.toFloat()) * h * 0.07f * sin(t * PI.toFloat())
            if (first) {
                wave.moveTo(x, y)
                first = false
            } else {
                wave.lineTo(x, y)
            }
            x += w * 0.02f
        }
        drawPath(wave, Color.White.copy(alpha = 0.85f), style = Stroke(width = w * 0.022f))
    }
}

@Composable
private fun ModeCard(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
    badge: String,
    icon: ImageVector,
    tintA: Color,
    tintB: Color,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    GlassCard(
        modifier = modifier.height(212.dp),
        shape = RoundedCornerShape(30.dp),
        onClick = onClick,
        glowColor = tintA,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(tintA.copy(alpha = 0.35f), tintB.copy(alpha = 0.28f))))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(25.dp))
            }
            Text(
                badge,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontWeight = FontWeight.Bold),
                color = tintA,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp), color = colors.onSurface)
        Spacer(Modifier.height(5.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
            color = colors.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (badge == "LIVE") "开始实时字幕" else "导入视频",
                style = MaterialTheme.typography.labelMedium,
                color = if (extra.dark) tintA else tintB,
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = if (extra.dark) tintA else tintB, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun ProviderRow(
    kindLabel: String,
    icon: ImageVector,
    accent: Color,
    provider: ProviderConfig?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(kindLabel, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                provider?.name ?: "未启用服务",
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                provider?.let { "${it.model} · ${it.baseUrl.removePrefix("https://").ifBlank { "内置离线" }}" } ?: "点击前往 AI 服务配置",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        val (label, tint) = when {
            provider == null -> "未配置" to colors.error
            provider.builtInDemo -> "演示模式" to extra.warning
            provider.apiKey.isNotBlank() -> "就绪" to extra.success
            else -> "缺少 Key" to colors.error
        }
        GlassChip(text = label, selected = true, accent = tint, leadingDot = true)
    }
}

@Composable
private fun HomeTaskCard(
    task: VideoTask,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val thumbnail = rememberFileBitmap(task.thumbnailPath, 256)
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 86.dp, height = 62.dp)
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
                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${formatDuration(task.durationMs)} · ${task.sourceLanguage.uppercase()} → ${task.targetLanguage.uppercase()} · ${SubtitleDisplayMode.BILINGUAL.labelZh}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (task.status == TaskStatus.RUNNING) {
                    Spacer(Modifier.height(8.dp))
                    GlassProgressBar(progress = task.progress, active = true, height = 6.dp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${task.stage.labelZh} · ${(task.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                    TaskStatusDot(task.status)
                }
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun TaskStatusDot(status: TaskStatus) {
    val extra = LuminaTheme.extra
    val colors = MaterialTheme.colorScheme
    val tint = when (status) {
        TaskStatus.COMPLETED -> extra.success
        TaskStatus.FAILED -> colors.error
        TaskStatus.PAUSED -> extra.warning
        TaskStatus.RUNNING, TaskStatus.QUEUED -> colors.primary
        TaskStatus.CANCELLED -> colors.onSurfaceVariant
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(6.dp))
        Text(status.labelZh, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}
