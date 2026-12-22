package com.lumina.captions.ui.permissions

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.lumina.captions.ui.common.rememberResumeTick
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassCard
import com.lumina.captions.ui.components.GlassChip
import com.lumina.captions.ui.components.LuminaTopBar
import com.lumina.captions.ui.components.SectionTitle
import com.lumina.captions.ui.theme.LuminaTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    val resumeTick = rememberResumeTick()
    var refresh by remember { mutableIntStateOf(0) }
    val tick = resumeTick + refresh

    val recordGranted = remember(tick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notificationGranted = remember(tick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val overlayGranted = remember(tick) { Settings.canDrawOverlays(context) }
    val batteryIgnored = remember(tick) {
        val pm = context.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    val recordLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        if (!granted) toast("未授予录音权限：内部音频采集与麦克风模式都无法工作，可稍后再次授权")
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refresh++
        if (!granted) toast("未授予通知权限：前台服务仍会运行，但通知栏不会显示控制与进度")
    }

    fun openIntent(intent: Intent, fallbackMessage: String) {
        runCatching { context.startActivity(intent) }.onFailure { toast("$fallbackMessage：${it.message}") }
    }

    Column(Modifier.fillMaxSize()) {
        LuminaTopBar(
            title = "权限与兼容性引导",
            subtitle = "Android 16 / ColorOS 16 权限说明与降级策略",
            onBack = onBack,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "intro") {
                BannerMessage(
                    text = "Lumina 只申请实际使用的能力，并逐项说明用途；你可以随时在系统设置中撤回。不 Root、不绕过系统安全机制，对禁止内部音频采集的应用只提供用户主动选择的麦克风备选方案。",
                    severity = BannerSeverity.Info,
                )
            }

            item(key = "record") {
                PermissionCard(
                    icon = Icons.Rounded.Mic,
                    tint = extra.info,
                    title = "录音权限（必需）",
                    description = "Android 10+ 的系统规定：使用 AudioPlaybackCapture 采集其他 App 的内部音频同样需要 RECORD_AUDIO 权限。麦克风备选模式也使用该权限。Lumina 不会在未开始实时字幕时录音。",
                    granted = recordGranted,
                    grantedText = "已授权",
                    missingText = "未授权",
                    actionText = "授权录音",
                    onAction = { recordLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                )
            }

            item(key = "overlay") {
                PermissionCard(
                    icon = Icons.Rounded.OpenInFull,
                    tint = colors.secondary,
                    title = "悬浮窗权限（跨应用字幕）",
                    description = "用于在其他视频 App 上方显示可拖动、可缩放的液态玻璃字幕胶囊。未授权时，实时字幕仍可在应用内预览，但切到其他 App 后不会悬浮显示。系统或目标应用可能隐藏悬浮窗（如部分全屏/DRM 场景）。",
                    granted = overlayGranted,
                    grantedText = "已开启",
                    missingText = "未开启",
                    actionText = "打开悬浮窗设置",
                    onAction = {
                        openIntent(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                            "无法打开悬浮窗设置",
                        )
                    },
                )
            }

            item(key = "notifications") {
                PermissionCard(
                    icon = Icons.Rounded.Notifications,
                    tint = extra.warning,
                    title = "通知权限（前台服务状态与任务进度）",
                    description = "实时字幕运行时会在通知栏显示持续状态与暂停/结束按钮；视频字幕任务会在后台显示进度并在完成或失败时提醒。Android 13+ 需要你授权通知；即使拒绝，前台服务仍会运行，但通知栏不显示内容。",
                    granted = notificationGranted,
                    grantedText = "已授权",
                    missingText = "未授权",
                    actionText = "授权通知",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openIntent(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                                "无法打开通知设置",
                            )
                        }
                    },
                )
            }

            item(key = "battery") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    glowColor = if (batteryIgnored) extra.success else extra.warning,
                    contentPadding = PaddingValues(18.dp),
                ) {
                    PermissionHeader(
                        icon = Icons.Rounded.BatterySaver,
                        tint = extra.warning,
                        title = "电池优化与后台运行（ColorOS 重点）",
                        description = "实时字幕依赖前台服务持续采集音频与悬浮窗显示；视频字幕依赖 WorkManager 后台任务。部分厂商系统会在锁屏或切到后台后冻结应用，导致实时字幕中断、视频任务暂停。",
                        granted = batteryIgnored,
                        grantedText = "已优化",
                        missingText = "建议允许后台运行",
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (extra.dark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("ColorOS 建议设置（菜单名称随版本略有差异，以真机为准）", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                        Text("1. 系统设置 > 电池 > 更多设置 > 应用耗电管理 / 允许后台运行：将 Lumina 设为「允许后台运行」并关闭「睡眠待机优化」。", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 17.sp)
                        Text("2. 系统设置 > 应用 > 自启动：允许 Lumina 自启动（部分 ColorOS 版本路径为 手机管家 > 权限隐私）。", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 17.sp)
                        Text("3. 最近任务卡片下拉或点击菜单，将 Lumina 锁定，避免一键清理时被关闭。", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 17.sp)
                        Text("4. 若开启「应用速冻」或极致省电，请将 Lumina 加入白名单，否则长时间后台任务可能被暂停。", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 17.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton(
                            text = "电池优化设置",
                            onClick = {
                                openIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "无法打开电池优化设置")
                            },
                            style = GlassButtonStyle.Tonal,
                            leadingIcon = Icons.Rounded.BatterySaver,
                            height = 40.dp,
                        )
                        GlassButton(
                            text = "应用详情",
                            onClick = {
                                openIntent(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                                    "无法打开应用详情",
                                )
                            },
                            style = GlassButtonStyle.Secondary,
                            height = 40.dp,
                        )
                    }
                }
            }

            item(key = "projection_info") {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    glowColor = extra.info,
                    contentPadding = PaddingValues(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(extra.info.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = extra.info, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("内部音频采集（MediaProjection）", style = MaterialTheme.typography.titleMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
                                GlassChip(text = "每次授权", selected = true, accent = extra.info)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "不是常驻权限：每次点击「开始实时字幕」时由系统弹出「录制或投射」确认，授权仅对本次会话有效。Lumina 请求整屏捕获配置以混合所有允许采集的媒体音频，不创建虚拟画面、不读取屏幕内容。",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                lineHeight = 17.sp,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("可能静音或无法采集的情况（系统限制，不会绕过）：", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = colors.onSurface)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "• 应用在 AudioAttributes 或 manifest 中声明禁止捕获（allowAudioPlaybackCapture=false）\n" +
                                    "• DRM 保护的视频/音乐、通话、通知、导航提示音、语音助手、工作资料应用\n" +
                                    "• 视频暂停、静音、音量过低或处于后台静音\n" +
                                    "• Android 10 以下设备（仅支持麦克风模式）\n" +
                                    "遇到约 8.5 秒静音且无有效语音时，Lumina 会明确提示；可结束本次后切换「麦克风」模式，由你主动选择通过扬声器拾音。",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }

            item(key = "device") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle(title = "设备与系统检查", subtitle = "当前运行环境与能力评估")
                    GlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), contentPadding = PaddingValues(18.dp)) {
                        DeviceRow(Icons.Rounded.PhoneAndroid, "设备", "${Build.MANUFACTURER} ${Build.MODEL}")
                        Spacer(Modifier.height(9.dp))
                        DeviceRow(Icons.Rounded.Shield, "系统版本", "Android ${Build.VERSION.RELEASE}（API ${Build.VERSION.SDK_INT}）")
                        Spacer(Modifier.height(9.dp))
                        DeviceRow(Icons.Rounded.GraphicEq, "内部音频采集", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "系统支持 AudioPlaybackCapture（仍需目标应用允许）" else "系统低于 Android 10，仅支持麦克风模式")
                        Spacer(Modifier.height(9.dp))
                        DeviceRow(Icons.Rounded.CheckCircle, "实时字幕前台服务", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) "已声明 mediaProjection + microphone 类型" else "已声明前台服务")
                        Spacer(Modifier.height(9.dp))
                        DeviceRow(Icons.Rounded.BatterySaver, "视频任务后台运行", "WorkManager + dataSync 前台服务；Android 15+ 有 6 小时/24 小时配额限制")
                    }
                }
            }

            item(key = "privacy_note") {
                BannerMessage(
                    text = "最小权限与透明运行：实时字幕运行期间通知栏常驻显示来源（内部音频/麦克风）与「结束」按钮；结束或暂停后不会继续识别；未获得授权时不会尝试任何绕过。",
                    severity = BannerSeverity.Success,
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    description: String,
    granted: Boolean,
    grantedText: String,
    missingText: String,
    actionText: String,
    onAction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        glowColor = if (granted) extra.success else tint,
        contentPadding = PaddingValues(18.dp),
    ) {
        PermissionHeader(
            icon = icon,
            tint = tint,
            title = title,
            description = description,
            granted = granted,
            grantedText = grantedText,
            missingText = missingText,
        )
        if (!granted) {
            Spacer(Modifier.height(12.dp))
            GlassButton(
                text = actionText,
                onClick = onAction,
                style = GlassButtonStyle.Primary,
                leadingIcon = icon,
                height = 42.dp,
            )
        }
    }
}

@Composable
private fun PermissionHeader(
    icon: ImageVector,
    tint: Color,
    title: String,
    description: String,
    granted: Boolean,
    grantedText: String,
    missingText: String,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(6.dp))
                GlassChip(
                    text = if (granted) grantedText else missingText,
                    selected = true,
                    accent = if (granted) extra.success else extra.warning,
                    leadingDot = true,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(description, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun DeviceRow(icon: ImageVector, label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.padding(top = 1.dp).size(17.dp))
        Spacer(Modifier.width(9.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurface, modifier = Modifier.width(118.dp))
        Text(value, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f), lineHeight = 16.sp)
    }
}
