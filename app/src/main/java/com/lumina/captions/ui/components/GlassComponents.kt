package com.lumina.captions.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumina.captions.ui.theme.GlassBrushes
import com.lumina.captions.ui.theme.LocalHapticsEnabled
import com.lumina.captions.ui.theme.LocalLuminaExtra
import com.lumina.captions.ui.theme.LocalPowerSaver
import com.lumina.captions.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Surfaces & controls — minimal black/white Apple-style system
// ---------------------------------------------------------------------------------------------

@Composable
fun GroupedSurfaceColor(): Color {
    val dark = LocalLuminaExtra.current.dark
    return if (dark) Color(0xFF141416) else Color(0xFFF5F5F7)
}

@Composable
fun SecondaryFillColor(): Color {
    val dark = LocalLuminaExtra.current.dark
    return if (dark) Color(0xFF1C1C1E) else Color(0xFFEDEDF0)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    glowColor: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val reduceMotion = LocalReduceMotion.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 700f),
        label = "cardPress",
    )
    val base = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .background(GroupedSurfaceColor())
        .border(
            width = 0.8.dp,
            color = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f),
            shape = shape,
        )
    val interactionModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = ripple(color = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)),
            enabled = enabled,
        ) {
            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }
    } else Modifier

    Box(base.then(interactionModifier)) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

enum class GlassButtonStyle { Primary, Secondary, Tonal, Ghost, Danger }

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: GlassButtonStyle = GlassButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = 50.dp,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val colors = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "buttonPress",
    )
    val shape = RoundedCornerShape(50)
    val contentColor: Color
    val background: Color
    val borderColor: Color
    when (style) {
        GlassButtonStyle.Primary -> {
            contentColor = extra.onGradient
            background = if (dark) Color.White else Color.Black
            borderColor = Color.Transparent
        }
        GlassButtonStyle.Secondary -> {
            contentColor = colors.onSurface
            background = if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA)
            borderColor = Color.Transparent
        }
        GlassButtonStyle.Tonal -> {
            contentColor = colors.onSurface
            background = if (dark) Color(0xFF1C1C1E) else Color.White
            borderColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f)
        }
        GlassButtonStyle.Ghost -> {
            contentColor = colors.primary
            background = Color.Transparent
            borderColor = Color.Transparent
        }
        GlassButtonStyle.Danger -> {
            contentColor = colors.error
            background = colors.error.copy(alpha = if (dark) 0.14f else 0.10f)
            borderColor = Color.Transparent
        }
    }
    val alpha = if (enabled) 1f else 0.38f
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(shape)
            .background(background)
            .border(if (borderColor == Color.Transparent) 0.dp else 0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = if (style == GlassButtonStyle.Primary) {
                    if (dark) Color.Black.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.16f)
                } else {
                    contentColor.copy(alpha = 0.14f)
                }),
                enabled = enabled && !loading,
            ) {
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .defaultMinSize(minHeight = height)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
                Spacer(Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(5.dp))
                Icon(trailingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(17.dp))
            }
        }
    }
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    background: Color? = null,
) {
    val dark = LocalLuminaExtra.current.dark
    val reduceMotion = LocalReduceMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 700f),
        label = "iconPress",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.35f
            }
            .clip(CircleShape)
            .background(background ?: if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7))
            .border(0.8.dp, if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = tint.copy(alpha = 0.14f)),
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    accent: Color = MaterialTheme.colorScheme.primary,
    leadingDot: Boolean = false,
    icon: ImageVector? = null,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(50)
    val bg = when {
        selected -> colors.onSurface
        else -> if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    }
    val fg = when {
        !enabled -> colors.onSurface.copy(alpha = 0.4f)
        selected -> colors.background
        else -> colors.onSurfaceVariant
    }
    val interaction = remember { MutableInteractionSource() }
    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = ripple(color = if (selected) colors.background.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0.10f)),
            enabled = enabled,
            onClick = onClick,
        )
    } else Modifier
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .then(clickMod)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingDot) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else fg)
            )
            Spacer(Modifier.width(6.dp))
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: String? = null,
    isError: Boolean = false,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val colors = MaterialTheme.colorScheme
    val container = if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        label = label?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } },
        placeholder = placeholder?.let {
            { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = 0.6f)) }
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        trailingIcon = trailingIcon,
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
        isError = isError,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
            disabledTextColor = colors.onSurface.copy(alpha = 0.55f),
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container,
            cursorColor = colors.primary,
            focusedBorderColor = colors.primary,
            unfocusedBorderColor = Color.Transparent,
            disabledBorderColor = Color.Transparent,
            focusedLabelColor = colors.primary,
            unfocusedLabelColor = colors.onSurfaceVariant,
            disabledLabelColor = colors.onSurfaceVariant,
            errorBorderColor = colors.error,
            errorLabelColor = colors.error,
            focusedSupportingTextColor = colors.onSurfaceVariant,
            unfocusedSupportingTextColor = colors.onSurfaceVariant,
        ),
    )
}

@Composable
fun GlassSelectField(
    label: String,
    selectedText: String,
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "请选择",
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val dark = LocalLuminaExtra.current.dark
    val shape = RoundedCornerShape(14.dp)
    Box(modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7))
                .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = ripple(color = colors.onSurface.copy(alpha = 0.08f))) {
                    expanded = true
                }
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = selectedText.ifBlank { placeholder },
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.4f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 240.dp, max = 420.dp)
                .background(GlassBrushes.dialogSurface(dark)),
        ) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (option == selectedText) colors.primary else colors.onSurface,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                    colors = MenuDefaults.itemColors(textColor = colors.onSurface),
                )
            }
        }
    }
}

@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = extra.success,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = if (extra.dark) Color(0xFF39393D) else Color(0xFFE9E9EB),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

// ---------------------------------------------------------------------------------------------
// Layout helpers
// ---------------------------------------------------------------------------------------------

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

@Composable
fun LuminaTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = 38.dp,
            )
            Spacer(Modifier.width(12.dp))
        } else if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        }
    }
}

enum class BannerSeverity { Info, Success, Warning, Error }

@Composable
fun BannerMessage(
    text: String,
    modifier: Modifier = Modifier,
    severity: BannerSeverity = BannerSeverity.Info,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val extra = LocalLuminaExtra.current
    val colors = MaterialTheme.colorScheme
    val accent = when (severity) {
        BannerSeverity.Info -> extra.info
        BannerSeverity.Success -> extra.success
        BannerSeverity.Warning -> extra.warning
        BannerSeverity.Error -> colors.error
    }
    val icon = when (severity) {
        BannerSeverity.Warning -> Icons.Rounded.WarningAmber
        BannerSeverity.Error -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.Info
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (extra.dark) Color(0xFF1C1C1E) else Color(0xFFF5F5F7))
            .border(0.8.dp, accent.copy(alpha = 0.28f), shape)
            .padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = if (onDismiss != null) 6.dp else 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.padding(top = 1.dp).size(17.dp))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurface, lineHeight = 18.sp)
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 2.dp, vertical = 3.dp),
                )
            }
        }
        if (onDismiss != null) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭提示", tint = colors.onSurfaceVariant, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    active: Boolean = true,
    colorStart: Color = MaterialTheme.colorScheme.primary,
    colorEnd: Color = MaterialTheme.colorScheme.secondary,
) {
    val fraction = progress.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(50)
    val dark = LocalLuminaExtra.current.dark
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(if (dark) Color(0xFF2C2C2E) else Color(0xFFE5E5EA))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(height)
                .clip(shape)
                .background(colorStart)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Dialog shell
// ---------------------------------------------------------------------------------------------

@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val shape = RoundedCornerShape(24.dp)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                )
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .shadow(30.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
                    .clip(shape)
                    .background(GlassBrushes.dialogSurface(dark))
                    .border(
                        0.8.dp,
                        if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f),
                        shape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(22.dp),
                content = content,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Waveform meter (monochrome)
// ---------------------------------------------------------------------------------------------

data class AudioMeter(val amplitude: Float = 0f, val isSpeaking: Boolean = false)

@Composable
fun LiveWaveform(
    meterFlow: StateFlow<AudioMeter>,
    active: Boolean,
    modifier: Modifier = Modifier,
    paused: Boolean = false,
) {
    val meter by meterFlow.collectAsStateWithLifecycle()
    val reduceMotion = LocalReduceMotion.current
    val color = MaterialTheme.colorScheme.onSurface
    if (active && !paused && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "waveform")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "wavePhase",
        )
        Canvas(modifier) {
            drawWaveBars(meter, active = true, paused = false, phase = phase, color = color)
        }
    } else {
        Canvas(modifier) {
            drawWaveBars(meter, active = active, paused = paused, phase = 0.8f, color = color)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWaveBars(
    meter: AudioMeter,
    active: Boolean,
    paused: Boolean,
    phase: Float,
    color: Color,
) {
    val barCount = 40
    val gap = size.width * 0.014f
    val barWidth = (size.width - gap * (barCount - 1)) / barCount
    val centerY = size.height / 2f
    val amplitude = meter.amplitude.coerceIn(0f, 1f)
    for (i in 0 until barCount) {
        val t = i / (barCount - 1f)
        val centerEnvelope = 0.35f + 0.65f * sin(t * PI.toFloat())
        val wave1 = sin(phase + i * 0.48f)
        val wave2 = sin(phase * 1.7f - i * 0.31f + 1.2f)
        val dynamic = if (active && !paused) {
            0.18f + 0.22f * abs(wave1) + 0.12f * abs(wave2) + (if (meter.isSpeaking) 0.35f else 0.05f)
        } else {
            0.10f
        }
        val energy = (dynamic * (0.45f + amplitude.coerceAtMost(0.5f) * 2.2f)) * centerEnvelope
        val barHeight = (size.height * energy.coerceIn(0.05f, 0.95f)).coerceAtLeast(3f)
        val x = i * (barWidth + gap) + barWidth / 2f
        val alpha = when {
            !active || paused -> 0.22f
            else -> 0.35f + 0.6f * centerEnvelope
        }
        drawLine(
            color = color.copy(alpha = alpha),
            start = Offset(x, centerY - barHeight / 2f),
            end = Offset(x, centerY + barHeight / 2f),
            strokeWidth = barWidth,
            cap = StrokeCap.Round,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Bitmap helpers
// ---------------------------------------------------------------------------------------------

@Composable
fun rememberFileBitmap(path: String?, maxSize: Int = 512): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path, maxSize) {
        value = if (path.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > maxSize || bounds.outHeight / sample > maxSize) sample *= 2
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(path, options)?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bitmap
}
