package com.lumina.captions.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lumina.captions.domain.model.OverlayConfig
import com.lumina.captions.domain.model.OverlayTheme
import com.lumina.captions.overlay.SubtitleOverlayController
import com.lumina.captions.ui.theme.LuminaTheme
import kotlin.math.roundToInt

/**
 * Shared style controls for the floating subtitle capsule, used both on the Realtime tab and in
 * Settings. Changes are written to DataStore and applied to a live overlay immediately.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OverlayStyleControls(
    overlay: OverlayConfig,
    onUpdate: ((OverlayConfig) -> OverlayConfig) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LuminaTheme.extra
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {

        ControlLabel("玻璃主题")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OverlayTheme.entries.forEach { theme ->
                GlassChip(
                    text = theme.labelZh,
                    selected = overlay.theme == theme,
                    onClick = { onUpdate { it.copy(theme = theme) } },
                    leadingDot = true,
                )
            }
        }

        LabeledSlider(
            label = "悬浮窗宽度",
            valueText = "${overlay.widthDp} dp",
            value = overlay.widthDp.toFloat(),
            valueRange = SubtitleOverlayController.MIN_WIDTH_DP.toFloat()..SubtitleOverlayController.MAX_WIDTH_DP.toFloat(),
            steps = 15,
            onValueChange = { raw -> onUpdate { it.copy(widthDp = raw.roundToInt()) } },
        )

        LabeledSlider(
            label = "玻璃不透明度",
            valueText = "${(overlay.opacity * 100).roundToInt()}%",
            value = overlay.opacity,
            valueRange = 0.30f..1.0f,
            steps = 13,
            onValueChange = { raw -> onUpdate { it.copy(opacity = (raw * 100).roundToInt() / 100f) } },
        )

        LabeledSlider(
            label = "原文字号",
            valueText = "${overlay.sourceFontSp} sp",
            value = overlay.sourceFontSp.toFloat(),
            valueRange = 10f..26f,
            steps = 15,
            onValueChange = { raw -> onUpdate { it.copy(sourceFontSp = raw.roundToInt()) } },
        )

        LabeledSlider(
            label = "译文字号",
            valueText = "${overlay.translationFontSp} sp",
            value = overlay.translationFontSp.toFloat(),
            valueRange = 15f..38f,
            steps = 22,
            onValueChange = { raw -> onUpdate { it.copy(translationFontSp = raw.roundToInt()) } },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("译文最大行数", style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                Text("过长文本自动省略号截断", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassIconButton(
                    icon = Icons.Rounded.Remove,
                    contentDescription = "减少行数",
                    onClick = { onUpdate { it.copy(maxLines = (it.maxLines - 1).coerceIn(1, 4)) } },
                    size = 34.dp,
                    enabled = overlay.maxLines > 1,
                )
                Text(
                    "${overlay.maxLines} 行",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.width(38.dp),
                )
                GlassIconButton(
                    icon = Icons.Rounded.Add,
                    contentDescription = "增加行数",
                    onClick = { onUpdate { it.copy(maxLines = (it.maxLines + 1).coerceIn(1, 4)) } },
                    size = 34.dp,
                    enabled = overlay.maxLines < 4,
                )
            }
        }

        ToggleRow(
            title = "锁定位置",
            subtitle = "禁止拖动和调整宽度，控制按钮仍可使用",
            checked = overlay.locked,
            onCheckedChange = { locked -> onUpdate { it.copy(locked = locked) } },
        )
        ToggleRow(
            title = "点击穿透",
            subtitle = "悬浮窗不拦截触摸，操作下方视频；需回到应用内关闭",
            checked = overlay.clickThrough,
            onCheckedChange = { through -> onUpdate { it.copy(clickThrough = through) } },
        )
        ToggleRow(
            title = "最小化为悬浮球",
            subtitle = "只保留音频律动小球，点击小球恢复胶囊并设为贴边安全位置",
            checked = overlay.minimized,
            onCheckedChange = { minimized -> onUpdate { it.copy(minimized = minimized) } },
        )
        if (overlay.clickThrough) {
            BannerMessage(
                text = "点击穿透已开启：悬浮窗按 Android 12+ 规范将整体不透明度限制在 80% 以内，触摸会落到下方应用。请在本页或「设置」中关闭穿透后再拖动。",
                severity = BannerSeverity.Info,
            )
        }
        if (!extra.dark) {
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun ControlLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var local by remember(value) { mutableFloatStateOf(value.coerceIn(valueRange.start, valueRange.endInclusive)) }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = colors.primary)
        }
        Slider(
            value = local,
            onValueChange = { raw ->
                local = raw
                onValueChange(raw)
            },
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.onSurfaceVariant.copy(alpha = 0.25f),
                activeTickColor = colors.primary.copy(alpha = 0.4f),
                inactiveTickColor = colors.onSurfaceVariant.copy(alpha = 0.25f),
            ),
        )
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
