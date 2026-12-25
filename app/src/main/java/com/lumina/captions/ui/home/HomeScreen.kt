package com.lumina.captions.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.domain.model.AiKind
import com.lumina.captions.domain.model.ProviderConfig
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.domain.model.VideoTask
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassIconButton
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.components.rememberFileBitmap
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.util.formatDuration
import com.lumina.captions.util.formatRelativeTime
import com.lumina.captions.util.formatUsd

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigate: (String) -> Unit,
    onOpenEditor: (Long) -> Unit,
    onOpenPlayer: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "Lumina",
            subtitle = "字幕与翻译",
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
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 124.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            item(key = "title") {
                Column {
                    Text(
                        "实时字幕与视频翻译",
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "系统音频实时识别，或导入视频在后台生成字幕。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            if (state.realtime.isActive) {
                item(key = "live_status") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onNavigate("realtime") },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (state.realtime.paused) extra.warning else extra.success)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (state.realtime.paused) "实时字幕已暂停" else "实时字幕运行中",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text("返回", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                        }
                    }
                }
            }

            item(key = "modes") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ModeTile(
                        modifier = Modifier.weight(1f),
                        title = "实时字幕",
                        description = "内部音频\n悬浮字幕",
                        icon = Icons.Rounded.GraphicEq,
                        onClick = { onNavigate("realtime") },
                    )
                    ModeTile(
                        modifier = Modifier.weight(1f),
                        title = "视频翻译",
                        description = "导入视频\n识别与导出",
                        icon = Icons.Rounded.Movie,
                        onClick = { onNavigate("video") },
                    )
                }
            }

            item(key = "services") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(
                        title = "AI 服务",
                        trailing = {
                            Text(
                                "管理",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onNavigate("providers") }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        },
                    )
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        ProviderSummaryRow(
                            icon = Icons.Rounded.Mic,
                            label = "语音识别",
                            provider = state.asrActive,
                            onClick = { onNavigate("providers") },
                        )
                        HairlineDivider()
                        ProviderSummaryRow(
                            icon = Icons.Rounded.Translate,
                            label = "字幕翻译",
                            provider = state.translationActive,
                            onClick = { onNavigate("providers") },
                        )
                        val demoActive = state.asrActive?.builtInDemo == true || state.translationActive?.builtInDemo == true
                        if (demoActive) {
                            Spacer(Modifier.height(2.dp))
                            BannerMessage(
                                text = "当前为离线演示模式，不会调用真实 AI 服务。",
                                severity = BannerSeverity.Info,
                                actionText = "配置服务",
                                onAction = { onNavigate("providers") },
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                    }
                }
            }

            item(key = "recent") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(
                        title = "最近任务",
                        trailing = if (state.tasks.isNotEmpty()) {
                            {
                                Text(
                                    "全部",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onNavigate("video") }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                )
                            }
                        } else null,
                    )
                    if (state.tasks.isEmpty()) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onNavigate("video") },
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(21.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("还没有视频任务", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.onSurface)
                                    Text("导入视频开始生成字幕", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    } else {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            state.tasks.take(3).forEachIndexed { index, task ->
                                if (index > 0) HairlineDivider()
                                TaskRow(
                                    task = task,
                                    onClick = {
                                        if (task.status == TaskStatus.COMPLETED) onOpenPlayer(task.id) else onNavigate("video")
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "permissions") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onNavigate("permissions") },
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("权限与后台设置", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.onSurface)
                            Text("录音、悬浮窗、通知与 ColorOS 后台运行", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }

            item(key = "usage") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onNavigate("settings") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("本月估算用量", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text(
                        "${formatUsd(state.monthCostUsd)}  ›",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LogoMark() {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(colors.onBackground)
            .border(0.8.dp, colors.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Subtitles,
            contentDescription = "Lumina",
            tint = colors.background,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun ModeTile(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    GlassCard(
        modifier = modifier.height(136.dp),
        onClick = onClick,
        contentPadding = PaddingValues(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, lineHeight = 16.sp)
    }
}

@Composable
private fun ProviderSummaryRow(
    icon: ImageVector,
    label: String,
    provider: ProviderConfig?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            Text(
                provider?.name ?: "未启用",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val (statusText, dotColor) = when {
            provider == null -> "未配置" to colors.onSurfaceVariant
            provider.isLocal -> "本地" to extra.info
            provider.builtInDemo -> "演示" to extra.warning
            provider.apiKey.isNotBlank() -> "已启用" to extra.success
            else -> "缺少 Key" to colors.error
        }
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(6.dp))
        Text(statusText, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Spacer(Modifier.width(2.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun TaskRow(task: VideoTask, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val thumbnail = rememberFileBitmap(task.thumbnailPath, 256)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbnail != null) {
                Image(bitmap = thumbnail, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(task.displayName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                if (task.status == TaskStatus.RUNNING) "${task.stage.labelZh} · ${(task.progress * 100).toInt()}%"
                else "${formatDuration(task.durationMs)} · ${formatRelativeTime(task.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val statusColor = when (task.status) {
            TaskStatus.COMPLETED -> extra.success
            TaskStatus.FAILED -> colors.error
            TaskStatus.PAUSED -> extra.warning
            TaskStatus.CANCELLED -> colors.onSurfaceVariant
            else -> colors.onSurface
        }
        Text(task.status.labelZh, style = MaterialTheme.typography.labelMedium, color = statusColor)
        Spacer(Modifier.width(2.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
    }
}

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    val dark = LuminaTheme.extra.dark
    Box(
        modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f))
    )
}
