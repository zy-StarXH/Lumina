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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import com.lumina.captions.ui.theme.LuminaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Glass surfaces & buttons
// ---------------------------------------------------------------------------------------------

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(28.dp),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    glowColor: Color = MaterialTheme.colorScheme.primary,
    contentPadding: PaddingValues = PaddingValues(20.dp),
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
        targetValue = if (pressed && !reduceMotion) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f),
        label = "glassPress",
    )
    val glow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 220),
        label = "glassGlow",
    )
    val base = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .shadow(
            elevation = if (dark) 14.dp else 8.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = if (dark) 0.42f else 0.16f),
            spotColor = glowColor.copy(alpha = if (dark) 0.28f else 0.20f),
        )
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = listOf(GlassBrushes.cardTop(dark), GlassBrushes.cardBottom(dark)),
                start = Offset.Zero,
                end = Offset.Infinite,
            )
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    GlassBrushes.borderStart(dark),
                    GlassBrushes.borderEnd(dark),
                    glowColor.copy(alpha = if (dark) 0.22f else 0.14f),
                )
            ),
            shape = shape,
        )
        .drawWithContent {
            // Soft specular bloom near the top-left edge + a touch glow while pressed.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (dark) 0.085f else 0.42f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.18f, -size.height * 0.05f),
                    radius = size.maxDimension * 0.85f,
                )
            )
            drawContent()
            if (glow > 0f) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.20f * glow), Color.Transparent),
                        center = Offset(size.width * 0.25f, size.height * 0.15f),
                        radius = size.maxDimension,
                    )
                )
            }
        }
    val interactionModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = ripple(color = glowColor.copy(alpha = 0.32f)),
            enabled = enabled,
        ) {
            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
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
        targetValue = if (pressed && !reduceMotion) 0.955f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "btnScale",
    )
    val shape = RoundedCornerShape(50)
    val gradient = Brush.linearGradient(
        listOf(extra.gradientStart, extra.gradientMid, extra.gradientEnd)
    )
    val contentColor: Color
    val backgroundModifier: Modifier
    val borderColor: Color
    when (style) {
        GlassButtonStyle.Primary -> {
            contentColor = extra.onGradient
            backgroundModifier = Modifier.background(gradient)
            borderColor = Color.White.copy(alpha = 0.35f)
        }
        GlassButtonStyle.Secondary -> {
            contentColor = colors.onSurface
            backgroundModifier = Modifier.background(
                if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.62f)
            )
            borderColor = Color.White.copy(alpha = if (dark) 0.30f else 0.9f)
        }
        GlassButtonStyle.Tonal -> {
            contentColor = colors.primary
            backgroundModifier = Modifier.background(colors.primary.copy(alpha = if (dark) 0.16f else 0.12f))
            borderColor = colors.primary.copy(alpha = 0.42f)
        }
        GlassButtonStyle.Ghost -> {
            contentColor = colors.primary
            backgroundModifier = Modifier
            borderColor = Color.Transparent
        }
        GlassButtonStyle.Danger -> {
            contentColor = colors.error
            backgroundModifier = Modifier.background(colors.error.copy(alpha = if (dark) 0.15f else 0.10f))
            borderColor = colors.error.copy(alpha = 0.38f)
        }
    }
    val alpha = if (enabled) 1f else 0.42f
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .shadow(
                elevation = if (style == GlassButtonStyle.Primary && enabled) 12.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = extra.gradientMid.copy(alpha = 0.35f),
                spotColor = extra.gradientEnd.copy(alpha = 0.38f),
            )
            .clip(shape)
            .then(backgroundModifier)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = if (style == GlassButtonStyle.Primary) Color.White.copy(alpha = 0.45f) else contentColor.copy(alpha = 0.28f)),
                enabled = enabled && !loading,
            ) {
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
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
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
                Spacer(Modifier.width(10.dp))
            } else if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Spacer(Modifier.width(6.dp))
                Icon(trailingIcon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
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
    size: Dp = 44.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    background: Color? = null,
) {
    val extra = LocalLuminaExtra.current
    val dark = extra.dark
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "iconPress",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .clip(CircleShape)
            .background(background ?: if (dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.65f))
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.26f else 0.9f), CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = tint.copy(alpha = 0.3f)),
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.48f))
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
    val shape = RoundedCornerShape(50)
    val bg = if (selected) accent.copy(alpha = if (dark) 0.20f else 0.14f)
    else if (dark) Color.White.copy(alpha = 0.075f) else Color.White.copy(alpha = 0.58f)
    val border = if (selected) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = if (dark) 0.20f else 0.85f)
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        selected -> if (dark) accent else accent
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val interaction = remember { MutableInteractionSource() }
    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = ripple(color = accent.copy(alpha = 0.3f)),
            enabled = enabled,
            onClick = onClick,
        )
    } else Modifier
    Row(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .then(clickMod)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingDot) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else fg)
            )
            Spacer(Modifier.width(7.dp))
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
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
    val container = if (dark) Color.White.copy(alpha = 0.065f) else Color.White.copy(alpha = 0.62f)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        label = label?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } },
        placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant.copy(alpha = 0.65f)) } },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        trailingIcon = trailingIcon,
        supportingText = supportingText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
        isError = isError,
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.onSurface,
            unfocusedTextColor = colors.onSurface,
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container.copy(alpha = 0.45f),
            cursorColor = colors.primary,
            focusedBorderColor = colors.primary.copy(alpha = 0.85f),
            unfocusedBorderColor = Color.White.copy(alpha = if (dark) 0.20f else 0.9f),
            disabledBorderColor = Color.White.copy(alpha = 0.10f),
            focusedLabelColor = colors.primary,
            unfocusedLabelColor = colors.onSurfaceVariant,
            errorBorderColor = colors.error,
            errorLabelColor = colors.error,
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
    Box(modifier) {
        OutlinedTextField(
            value = selectedText.ifBlank { placeholder },
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
            trailingIcon = {
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp),
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = colors.onSurface,
                unfocusedTextColor = colors.onSurface,
                disabledTextColor = colors.onSurface.copy(alpha = 0.55f),
                focusedContainerColor = if (dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.65f),
                unfocusedContainerColor = if (dark) Color.White.copy(alpha = 0.065f) else Color.White.copy(alpha = 0.62f),
                disabledContainerColor = if (dark) Color.White.copy(alpha = 0.035f) else Color.White.copy(alpha = 0.40f),
                focusedBorderColor = colors.primary.copy(alpha = 0.85f),
                unfocusedBorderColor = Color.White.copy(alpha = if (dark) 0.20f else 0.9f),
                disabledBorderColor = Color.White.copy(alpha = 0.12f),
                focusedLabelColor = colors.primary,
                unfocusedLabelColor = colors.onSurfaceVariant,
                disabledLabelColor = colors.onSurfaceVariant.copy(alpha = 0.6f),
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        // A read-only OutlinedTextField consumes taps for focus/keyboard, so a transparent
        // overlay handles taps uniformly and opens the menu reliably.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(18.dp))
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 240.dp, max = 380.dp)
                .background(GlassBrushes.dialogSurface(LocalLuminaExtra.current.dark)),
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
            checkedThumbColor = extra.onGradient,
            checkedTrackColor = colors.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.onSurfaceVariant,
            uncheckedTrackColor = if (extra.dark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.55f),
            uncheckedBorderColor = Color.White.copy(alpha = if (extra.dark) 0.26f else 0.9f),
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
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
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
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            GlassIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                onClick = onBack,
                size = 42.dp,
            )
            Spacer(Modifier.width(12.dp))
        } else if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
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
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = if (extra.dark) 0.12f else 0.10f))
            .border(1.dp, accent.copy(alpha = 0.32f), shape)
            .padding(start = 14.dp, top = 11.dp, bottom = 11.dp, end = if (onDismiss != null) 6.dp else 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 2.dp, vertical = 3.dp),
                )
            }
        }
        if (onDismiss != null) {
            IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "关闭提示", tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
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
    val reduceMotion = LocalReduceMotion.current
    val powerSaver = LocalPowerSaver.current
    val shape = RoundedCornerShape(50)
    val dark = LocalLuminaExtra.current.dark
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(height)
                .clip(shape)
                .background(Brush.horizontalGradient(listOf(colorStart, colorEnd)))
        )
        if (active && fraction > 0f && fraction < 1f && !reduceMotion) {
            val transition = rememberInfiniteTransition(label = "shimmer")
            val shift by transition.animateFloat(
                initialValue = -0.3f,
                targetValue = 1.3f,
                animationSpec = infiniteRepeatable(tween(if (powerSaver) 2200 else 1500, easing = LinearEasing), RepeatMode.Restart),
                label = "shimmerShift",
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val bandWidth = size.width * 0.26f
                        val x = size.width * shift
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent),
                                startX = x - bandWidth,
                                endX = x + bandWidth,
                            )
                        )
                    }
            )
        }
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
    val shape = RoundedCornerShape(30.dp)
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
                    .shadow(26.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                    .clip(shape)
                    .background(GlassBrushes.dialogSurface(dark))
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) 0.42f else 0.95f), Color.White.copy(alpha = 0.08f))),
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
// Waveform meter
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
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    val primary = colors.primary
    val secondary = colors.secondary
    val idleColor = colors.onSurfaceVariant.copy(alpha = 0.45f)
    if (active && !paused && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "waveform")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "wavePhase",
        )
        Canvas(modifier) {
            drawBars(meter, active, paused, phase, primary, secondary, idleColor, extra.dark)
        }
    } else {
        Canvas(modifier) {
            drawBars(meter, active, paused, 0.8f, primary, secondary, idleColor, extra.dark)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBars(
    meter: AudioMeter,
    active: Boolean,
    paused: Boolean,
    phase: Float,
    primary: Color,
    secondary: Color,
    idleColor: Color,
    dark: Boolean,
) {
    val barCount = 44
    val gap = size.width * 0.012f
    val barWidth = (size.width - gap * (barCount - 1)) / barCount
    val centerY = size.height / 2f
    val amplitude = meter.amplitude.coerceIn(0f, 1f)
    for (i in 0 until barCount) {
        val t = i / (barCount - 1f)
        val centerEnvelope = 0.35f + 0.65f * sin(t * PI.toFloat())
        val wave1 = sin(phase + i * 0.48f)
        val wave2 = sin(phase * 1.7f - i * 0.31f + 1.2f)
        val dynamic = if (active && !paused) {
            (0.18f + 0.22f * abs(wave1) + 0.12f * abs(wave2) + (if (meter.isSpeaking) 0.35f else 0.05f))
        } else {
            0.10f
        }
        val energy = (dynamic * (0.45f + amplitude.coerceAtMost(0.5f) * 2.2f)) * centerEnvelope
        val barHeight = (size.height * energy.coerceIn(0.05f, 0.95f)).coerceAtLeast(3f)
        val x = i * (barWidth + gap) + barWidth / 2f
        val color = when {
            !active || paused -> idleColor
            else -> androidx.compose.ui.graphics.lerp(primary, secondary, t)
        }.copy(alpha = if (active && !paused) 0.95f else 0.55f)
        drawLine(
            color = color,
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
