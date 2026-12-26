package com.lumina.captions.ui.player

import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.lumina.captions.domain.model.SubtitleCue
import com.lumina.captions.domain.model.SubtitleDisplayMode
import com.lumina.captions.domain.model.TaskStatus
import com.lumina.captions.ui.components.BannerMessage
import com.lumina.captions.ui.components.BannerSeverity
import com.lumina.captions.ui.components.GlassButton
import com.lumina.captions.ui.components.GlassButtonStyle
import com.lumina.captions.ui.components.GlassDialog
import com.lumina.captions.ui.components.GlassSwitch
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.ui.theme.findActivity
import com.lumina.captions.util.Immersive
import com.lumina.captions.util.formatDuration
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val PlayerBlue = Color(0xFF0A84FF)
private val ControlPillBg = Color(0xFF1C1C1E).copy(alpha = 0.86f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenEditor: (Long) -> Unit,
) {
    val task by viewModel.task.collectAsStateWithLifecycle()
    val sortedCues by viewModel.sortedCues.collectAsStateWithLifecycle()
    val subtitleMode by viewModel.subtitleMode.collectAsStateWithLifecycle()
    val fontScale by viewModel.fontScale.collectAsStateWithLifecycle()
    val subtitleBgStyle by viewModel.subtitleBgStyle.collectAsStateWithLifecycle()
    val pauseGenerationWithPlayer by viewModel.pauseGenerationWithPlayer.collectAsStateWithLifecycle()
    val sourceReachable by viewModel.sourceReachable.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = context.findActivity()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val dark = LuminaTheme.extra.dark
    val haptic = LocalHapticFeedback.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val originalWindowBrightness = remember(activity) { activity?.window?.attributes?.screenBrightness ?: -1f }

    var fullscreen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionTick by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var showOffsetDialog by remember { mutableStateOf(false) }
    var speedDialogVisible by remember { mutableStateOf(false) }
    var styleDialogVisible by remember { mutableStateOf(false) }
    var fillScreen by remember { mutableStateOf(false) }
    var boostActive by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubStartPositionMs by remember { mutableLongStateOf(0L) }
    var scrubTargetMs by remember { mutableLongStateOf(0L) }
    var verticalHud by remember { mutableStateOf<VerticalHud?>(null) }
    var transientHud by remember { mutableStateOf<TransientHud?>(null) }
    var lastTapUpTime by remember { mutableLongStateOf(0L) }
    var lastTapX by remember { mutableFloatStateOf(0f) }
    val pendingTapJob = remember { mutableStateOf<Job?>(null) }
    var brightnessTouched by remember { mutableStateOf(false) }
    val effectiveSpeed = if (boostActive) maxOf(2f, speed) else speed

    val mediaUri = remember(task?.uri, sourceReachable) {
        if (!sourceReachable) null
        else task?.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }
    var playerError by remember(mediaUri) { mutableStateOf<String?>(null) }
    var initialSeekDone by remember(mediaUri) { mutableStateOf(false) }

    val player: ExoPlayer? = remember(mediaUri) {
        mediaUri?.let { uri ->
            runCatching {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(uri))
                    prepare()
                    val t = viewModel.task.value
                    val dur = t?.durationMs ?: 0L
                    val lastPos = t?.lastPositionMs ?: 0L
                    val validWindow = if (dur > 6000L) lastPos in 3000L until (dur - 3000L) else lastPos >= 3000L
                    if (validWindow) seekTo(lastPos)
                    initialSeekDone = true
                    playWhenReady = true
                }
            }.onFailure { playerError = it.message ?: "无法创建播放器" }
                .getOrNull()
        }
    }

    var isPlaying by remember(player) { mutableStateOf(player?.isPlaying ?: false) }
    var positionMs by remember(player) { mutableLongStateOf(0L) }
    var bufferedMs by remember(player) { mutableLongStateOf(0L) }
    var durationMs by remember(player) { mutableLongStateOf(task?.durationMs ?: 0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableStateOf(0f) }

    val rebindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            playerError = null
            viewModel.rebindVideo(uri)
        }
    }
    val launchRebind: () -> Unit = {
        runCatching { rebindLauncher.launch(arrayOf("video/*", "audio/*")) }
            .onFailure {
                Toast.makeText(context, "无法打开文件选择器：${it.message}", Toast.LENGTH_LONG).show()
            }
    }

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(fullscreen, task?.width, task?.height) {
        val act = activity ?: return@LaunchedEffect
        if (fullscreen) {
            Immersive.enter(act)
            val w = task?.width ?: 0
            val h = task?.height ?: 0
            act.requestedOrientation = if (w > h || w == 0) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        } else {
            Immersive.exit(act, lightBars = !dark)
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler(enabled = fullscreen) { fullscreen = false }

    DisposableEffect(Unit) {
        onDispose {
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                Immersive.exit(act, lightBars = !dark)
                if (brightnessTouched) {
                    val attr = act.window.attributes
                    attr.screenBrightness = originalWindowBrightness
                    act.window.attributes = attr
                }
            }
        }
    }

    LaunchedEffect(player, effectiveSpeed) {
        runCatching { player?.setPlaybackSpeed(effectiveSpeed) }
    }

    DisposableEffect(player, lifecycleOwner) {
        val currentPlayer = player
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                scope.launch { viewModel.syncGenerationWithPlayback(playing) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = currentPlayer?.duration ?: 0L
                if (dur > 0L) durationMs = dur
            }

            override fun onPlayerError(error: PlaybackException) {
                playerError = error.message ?: "视频播放失败，请检查文件格式或重新选择文件"
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val pos = currentPlayer?.currentPosition ?: 0L
                    currentPlayer?.pause()
                    viewModel.savePosition(pos)
                }
                Lifecycle.Event.ON_START -> viewModel.checkSourceReachable()
                else -> Unit
            }
        }
        currentPlayer?.addListener(listener)
        isPlaying = currentPlayer?.isPlaying ?: false
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val pos = currentPlayer?.currentPosition ?: 0L
            currentPlayer?.pause()
            currentPlayer?.removeListener(listener)
            viewModel.savePosition(pos)
            scope.launch(kotlinx.coroutines.NonCancellable) { viewModel.syncGenerationWithPlayback(false) }
            currentPlayer?.release()
        }
    }

    LaunchedEffect(player, dragging) {
        val p = player ?: return@LaunchedEffect
        while (isActive) {
            val dur = runCatching { p.duration }.getOrDefault(0L)
            if (dur > 0L) durationMs = dur
            val max = (if (durationMs > 0L) durationMs else (task?.durationMs ?: 0L)).coerceAtLeast(1L)
            positionMs = runCatching { p.currentPosition }.getOrDefault(0L).coerceIn(0L, max)
            bufferedMs = runCatching { p.bufferedPosition }.getOrDefault(0L).coerceIn(0L, max)
            isPlaying = p.isPlaying
            delay(if (dragging) 60L else 180L)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, lastInteractionTick, dragging, scrubbing, boostActive) {
        if (controlsVisible && isPlaying && !dragging && !scrubbing && !boostActive) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(transientHud) {
        val current = transientHud ?: return@LaunchedEffect
        delay(700L)
        if (transientHud == current) transientHud = null
    }

    val offsetMs = task?.subtitleOffsetMs ?: 0L
    val effectivePositionMs = when {
        scrubbing -> scrubTargetMs
        dragging -> dragPosition.toLong()
        else -> positionMs
    }
    val activeCue = remember(sortedCues, effectivePositionMs, offsetMs) {
        PlayerCueLookup.findInSorted(sortedCues, effectivePositionMs, offsetMs)
    }

    fun maxSeekMs(): Long = (if (durationMs > 0L) durationMs else (task?.durationMs ?: 0L)).coerceAtLeast(1L)

    fun seekToClamped(targetMs: Long) {
        val max = if (durationMs > 0L) durationMs else (task?.durationMs ?: 0L)
        val t = if (max > 0L) targetMs.coerceIn(0L, max) else targetMs.coerceAtLeast(0L)
        player?.seekTo(t)
        positionMs = t
    }

    fun seekBy(deltaMs: Long) {
        val base = player?.currentPosition ?: positionMs
        seekToClamped(base + deltaMs)
    }

    fun applySpeed(value: Float) {
        speed = value
        player?.setPlaybackSpeed(if (boostActive) maxOf(2f, value) else value)
    }

    fun scrubWindowMs(): Long {
        val d = maxSeekMs()
        return if (d <= 30_000L) d else (d / 2).coerceIn(30_000L, 300_000L)
    }

    fun volumeFraction(): Float {
        val am = audioManager ?: return 0f
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max else 0f
    }

    fun setVolumeFraction(fraction: Float) {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        am.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            (fraction.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max),
            0,
        )
    }

    fun setBrightnessFraction(fraction: Float) {
        val act = activity ?: return
        val attr = act.window.attributes
        attr.screenBrightness = fraction.coerceIn(0.01f, 1f)
        act.window.attributes = attr
        brightnessTouched = true
    }

    fun interact() {
        lastInteractionTick = System.currentTimeMillis()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Video surface
        if (player != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        subtitleView?.visibility = View.GONE
                        this.player = player
                    }
                },
                update = { pv ->
                    pv.player = player
                    pv.resizeMode = if (fillScreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    pv.subtitleView?.visibility = View.GONE
                },
            )
        }

        // Transparent gesture layer below all controls:
        // tap = toggle controls, double tap = ±10s, horizontal drag = scrub,
        // vertical drag = brightness (left) / volume (right), long press = temporary 2x boost.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        pendingTapJob.value?.cancel()
                        interact()
                        val viewW = size.width.toFloat().coerceAtLeast(1f)
                        val viewH = size.height.toFloat().coerceAtLeast(1f)
                        val startX = down.position.x
                        val startY = down.position.y
                        val leftSide = startX < viewW / 2f
                        val slop = viewConfiguration.touchSlop
                        var mode = 0 // 0 undecided, 1 scrub, 2 vertical, 3 long-press boost
                        var finished = false
                        var startFraction = 0.5f
                        val longPressJob = scope.launch {
                            delay(420L)
                            if (!finished && mode == 0) {
                                mode = 3
                                boostActive = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val totalDx = change.position.x - startX
                                val totalDy = change.position.y - startY
                                if (mode == 0 && (abs(totalDx) > slop || abs(totalDy) > slop)) {
                                    longPressJob.cancel()
                                    mode = if (abs(totalDx) >= abs(totalDy)) 1 else 2
                                    if (mode == 1) {
                                        scrubbing = true
                                        scrubStartPositionMs = (player?.currentPosition ?: positionMs).coerceIn(0L, maxSeekMs())
                                        scrubTargetMs = scrubStartPositionMs
                                    } else {
                                        startFraction = if (leftSide) {
                                            (activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f)
                                        } else {
                                            volumeFraction()
                                        }
                                        verticalHud = VerticalHud(leftSide, startFraction)
                                    }
                                }
                                when (mode) {
                                    1 -> {
                                        val window = scrubWindowMs().toFloat()
                                        scrubTargetMs = (scrubStartPositionMs + (totalDx / viewW) * window)
                                            .toLong()
                                            .coerceIn(0L, maxSeekMs())
                                    }
                                    2 -> {
                                        val delta = -totalDy / (viewH * 0.65f)
                                        val frac = (startFraction + delta).coerceIn(if (leftSide) 0.01f else 0f, 1f)
                                        if (leftSide) setBrightnessFraction(frac) else setVolumeFraction(frac)
                                        verticalHud = VerticalHud(leftSide, frac)
                                    }
                                }
                                if (!change.pressed) break
                                if (mode != 0) change.consume()
                            }
                        } finally {
                            finished = true
                            longPressJob.cancel()
                        }
                        when (mode) {
                            0 -> {
                                val now = System.currentTimeMillis()
                                if (now - lastTapUpTime <= 280L && abs(startX - lastTapX) < viewW * 0.3f) {
                                    lastTapUpTime = 0L
                                    seekBy(if (leftSide) -10_000L else 10_000L)
                                    transientHud = TransientHud.Skip(forward = !leftSide)
                                } else {
                                    lastTapUpTime = now
                                    lastTapX = startX
                                    pendingTapJob.value = scope.launch {
                                        delay(260L)
                                        controlsVisible = !controlsVisible
                                    }
                                }
                            }
                            1 -> {
                                scrubbing = false
                                seekToClamped(scrubTargetMs)
                                interact()
                            }
                            2 -> {
                                verticalHud = null
                                interact()
                            }
                            3 -> {
                                boostActive = false
                                interact()
                            }
                        }
                    }
                },
        )

        // Subtitle overlay (always rendered independently of controls)
        SubtitleOverlay(
            cue = activeCue,
            mode = subtitleMode,
            fontScale = fontScale,
            bgStyle = subtitleBgStyle,
            bottomPadding = 80.dp,
            fullscreen = fullscreen,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Error / unreachable source card
        val showSourceError = !sourceReachable || playerError != null
        if (showSourceError) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(ControlPillBg)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = if (!sourceReachable) "视频文件无法访问或已被移动" else "视频播放出错",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = playerError ?: "请重新选择原视频文件，已生成的字幕会保留。",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playerError != null && sourceReachable) {
                    Spacer(Modifier.height(10.dp))
                    BannerMessage(
                        text = "可尝试重新选择文件，或返回编辑页导出已有字幕。",
                        severity = BannerSeverity.Warning,
                        actionText = "重试播放",
                        onAction = {
                            playerError = null
                            player?.prepare()
                            player?.play()
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                GlassButton(
                    text = "重新选择视频文件",
                    onClick = launchRebind,
                    modifier = Modifier.fillMaxWidth(),
                    style = GlassButtonStyle.Primary,
                    height = 50.dp,
                )
            }
        }

        // Top control bar
        if (controlsVisible && !( !sourceReachable || playerError != null )) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = {
                        interact()
                        if (fullscreen) fullscreen = false else onBack()
                    },
                )
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = task?.displayName ?: "视频播放",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val t = task
                    if (t != null && t.status != TaskStatus.COMPLETED) {
                        Text(
                            text = when (t.status) {
                                TaskStatus.PAUSED -> "字幕生成已暂停${if (pauseGenerationWithPlayer) " · 播放时自动继续" else ""}"
                                TaskStatus.QUEUED -> "字幕排队中 ${(t.progress * 100).toInt()}%"
                                else -> "字幕生成中 ${(t.progress * 100).toInt()}% · 暂停播放将暂停字幕生成"
                            },
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${formatSpeed(effectiveSpeed)}x",
                    color = if (boostActive) PlayerBlue else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            interact()
                            speedDialogVisible = true
                        }
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "偏移 ${PlayerCueLookup.shortOffsetLabel(offsetMs)}",
                    color = if (offsetMs == 0L) Color.White else PlayerBlue,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            interact()
                            showOffsetDialog = true
                        }
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                )
                val taskId = task?.id
                if (taskId != null) {
                    PlayerIconButton(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "编辑字幕",
                        onClick = {
                            interact()
                            onOpenEditor(taskId)
                        },
                    )
                }
            }
        }

        // Center transport controls
        if (controlsVisible && !( !sourceReachable || playerError != null )) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(
                    icon = Icons.Rounded.Replay10,
                    contentDescription = "快退 10 秒",
                    onClick = {
                        interact()
                        seekBy(-10_000L)
                    },
                    size = 52.dp,
                    iconSize = 28.dp,
                    background = Color.Black.copy(alpha = 0.5f),
                )
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            interact()
                            val p = player ?: return@clickable
                            if (p.isPlaying) {
                                p.pause()
                            } else {
                                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
                                p.play()
                            }
                            isPlaying = p.isPlaying
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = Color.Black,
                        modifier = Modifier.size(36.dp),
                    )
                }
                PlayerIconButton(
                    icon = Icons.Rounded.Forward10,
                    contentDescription = "快进 10 秒",
                    onClick = {
                        interact()
                        seekBy(10_000L)
                    },
                    size = 52.dp,
                    iconSize = 28.dp,
                    background = Color.Black.copy(alpha = 0.5f),
                )
            }
        }

        // Bottom control bar (compact; subtitles stay at a fixed anchor above this area)
        if (controlsVisible && !( !sourceReachable || playerError != null )) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                val maxDur = (if (durationMs > 0L) durationMs else (task?.durationMs ?: 0L)).coerceAtLeast(1L)
                val shownPosition = (if (dragging) dragPosition.toLong() else positionMs).coerceIn(0L, maxDur)
                val progressFraction = (shownPosition.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .pointerInput(maxDur) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                pendingTapJob.value?.cancel()
                                interact()
                                dragging = true
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                fun targetAt(x: Float): Long = ((x / w).coerceIn(0f, 1f) * maxDur).toLong()
                                dragPosition = targetAt(down.position.x).toFloat()
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    dragPosition = targetAt(change.position.x).toFloat()
                                    change.consume()
                                    if (!change.pressed) break
                                }
                                val target = dragPosition.toLong().coerceIn(0L, maxDur)
                                dragging = false
                                seekToClamped(target)
                                interact()
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val thumbSize = 16.dp
                    val thumbX = (maxWidth - thumbSize) * progressFraction
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .background(PlayerBlue),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = thumbX)
                            .size(thumbSize)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = "${formatDuration(shownPosition)} / ${formatDuration(maxDur)}",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                    Spacer(Modifier.weight(1f))
                    SubtitleModePill("原文", subtitleMode == SubtitleDisplayMode.SOURCE) {
                        viewModel.setSubtitleMode(SubtitleDisplayMode.SOURCE)
                        interact()
                    }
                    SubtitleModePill("译文", subtitleMode == SubtitleDisplayMode.TRANSLATION) {
                        viewModel.setSubtitleMode(SubtitleDisplayMode.TRANSLATION)
                        interact()
                    }
                    SubtitleModePill("双语", subtitleMode == SubtitleDisplayMode.BILINGUAL) {
                        viewModel.setSubtitleMode(SubtitleDisplayMode.BILINGUAL)
                        interact()
                    }
                    Text(
                        text = "${formatSpeed(effectiveSpeed)}x",
                        color = if (boostActive) PlayerBlue else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                interact()
                                speedDialogVisible = true
                            }
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                    )
                    PlayerIconButton(
                        icon = Icons.Rounded.Tune,
                        contentDescription = "字幕与画面样式",
                        onClick = {
                            interact()
                            styleDialogVisible = true
                        },
                        size = 30.dp,
                        iconSize = 18.dp,
                    )
                    PlayerIconButton(
                        icon = if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (fullscreen) "退出全屏" else "全屏",
                        onClick = {
                            interact()
                            fullscreen = !fullscreen
                        },
                        size = 30.dp,
                        iconSize = 20.dp,
                    )
                }
            }
        }

        // Gesture HUD: scrub preview / long-press speed boost / double-tap skip / brightness & volume
        val hudTarget = when {
            scrubbing -> scrubTargetMs
            dragging -> dragPosition.toLong()
            else -> null
        }
        if (hudTarget != null) {
            val delta = hudTarget - (if (scrubbing) scrubStartPositionMs else positionMs.coerceIn(0L, maxSeekMs()))
            PlayerHudPill(
                icon = if (delta >= 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                title = "${formatDuration(hudTarget.coerceAtLeast(0L))} / ${formatDuration(maxSeekMs())}",
                subtitle = (if (delta >= 0) "+" else "") + "${delta / 1000} 秒",
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (boostActive) {
            PlayerHudPill(
                icon = Icons.Rounded.FastForward,
                title = "${formatSpeed(effectiveSpeed)}x 倍速中",
                subtitle = "松手恢复 ${formatSpeed(speed)}x",
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            val vh = verticalHud
            if (vh != null) {
                PlayerHudPill(
                    icon = if (vh.leftSide) Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
                    title = if (vh.leftSide) "亮度" else "音量",
                    subtitle = "${(vh.fraction * 100).roundToInt()}%",
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                val th = transientHud
                if (th is TransientHud.Skip) {
                    PlayerHudPill(
                        icon = if (th.forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10,
                        title = if (th.forward) "快进 10 秒" else "快退 10 秒",
                        subtitle = null,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }
    }

    if (showOffsetDialog) {
        GlassDialog(onDismissRequest = { showOffsetDialog = false }) {
            val colors = androidx.compose.material3.MaterialTheme.colorScheme
            Text("字幕时间轴偏移", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Spacer(Modifier.height(8.dp))
            Text(
                text = PlayerCueLookup.formatOffset(offsetMs),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = if (offsetMs == 0L) colors.onSurface else PlayerBlue,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "正数 = 字幕延后显示，负数 = 字幕提前显示（当前：${PlayerCueLookup.shortOffsetLabel(offsetMs)}）",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val steps = listOf(
                    "-1s" to -1000L,
                    "-0.5s" to -500L,
                    "-0.1s" to -100L,
                    "+0.1s" to 100L,
                    "+0.5s" to 500L,
                    "+1s" to 1000L,
                )
                steps.take(3).forEach { (label, delta) ->
                    OffsetChip(label) {
                        viewModel.adjustSubtitleOffset(delta)
                        interact()
                    }
                }
                OffsetChip("归零", active = offsetMs == 0L) {
                    viewModel.updateSubtitleOffset(0L)
                    interact()
                }
                steps.drop(3).forEach { (label, delta) ->
                    OffsetChip(label) {
                        viewModel.adjustSubtitleOffset(delta)
                        interact()
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GlassButton(
                    text = "上一句",
                    onClick = {
                        val prev = sortedCues.lastOrNull { it.startMs + offsetMs < positionMs - 600L }
                        if (prev != null) player?.seekTo((prev.startMs + offsetMs).coerceAtLeast(0L))
                        interact()
                    },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                    height = 40.dp,
                )
                GlassButton(
                    text = "下一句",
                    onClick = {
                        val next = sortedCues.firstOrNull { it.startMs + offsetMs > positionMs + 100L }
                        if (next != null) player?.seekTo((next.startMs + offsetMs).coerceAtLeast(0L))
                        interact()
                    },
                    modifier = Modifier.weight(1f),
                    style = GlassButtonStyle.Secondary,
                    height = 40.dp,
                )
            }
            val t = task
            if (t != null && t.status != TaskStatus.COMPLETED) {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("暂停播放时暂停字幕生成", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                        Text("暂停视频时同步暂停后台任务以节省额度", fontSize = 11.sp, color = colors.onSurfaceVariant)
                    }
                    GlassSwitch(
                        checked = pauseGenerationWithPlayer,
                        onCheckedChange = { viewModel.setPauseGenerationWithPlayer(it) },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            GlassButton(
                text = "完成",
                onClick = { showOffsetDialog = false },
                modifier = Modifier.fillMaxWidth(),
                style = GlassButtonStyle.Primary,
                height = 44.dp,
            )
        }
    }

    if (speedDialogVisible) {
        GlassDialog(onDismissRequest = { speedDialogVisible = false }) {
            val colors = androidx.compose.material3.MaterialTheme.colorScheme
            Text("播放倍速", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(
                "长按视频左右两侧可临时 2.0x 加速，松手自动恢复。",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f).forEach { option ->
                    OffsetChip("${formatSpeed(option)}x", active = abs(option - speed) < 0.01f) {
                        applySpeed(option)
                        speedDialogVisible = false
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            GlassButton(
                text = "完成",
                onClick = { speedDialogVisible = false },
                modifier = Modifier.fillMaxWidth(),
                style = GlassButtonStyle.Secondary,
                height = 44.dp,
            )
        }
    }

    if (styleDialogVisible) {
        GlassDialog(onDismissRequest = { styleDialogVisible = false }) {
            val colors = androidx.compose.material3.MaterialTheme.colorScheme
            Text("字幕与画面", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Spacer(Modifier.height(14.dp))
            Text("字幕字号", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(7.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0.85f to "小", 1.0f to "标准", 1.2f to "大", 1.4f to "超大").forEach { (scale, label) ->
                    OffsetChip(label, active = abs(fontScale - scale) < 0.01f) {
                        viewModel.setFontScale(scale)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("字幕底色", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(7.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0 to "黑底白字", 1 to "无底色描边", 2 to "白底黑字").forEach { (style, label) ->
                    OffsetChip(label, active = subtitleBgStyle == style) {
                        viewModel.setSubtitleBgStyle(style)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("画面比例", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(7.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OffsetChip("适应", active = !fillScreen) { fillScreen = false }
                OffsetChip("填满", active = fillScreen) { fillScreen = true }
            }
            Spacer(Modifier.height(18.dp))
            GlassButton(
                text = "完成",
                onClick = { styleDialogVisible = false },
                modifier = Modifier.fillMaxWidth(),
                style = GlassButtonStyle.Primary,
                height = 44.dp,
            )
        }
    }
}

private sealed interface TransientHud {
    data class Skip(val forward: Boolean) : TransientHud
}

private data class VerticalHud(val leftSide: Boolean, val fraction: Float)

private fun formatSpeed(value: Float): String =
    if (kotlin.math.abs(value - value.toInt()) < 0.001f) value.toInt().toString() + ".0"
    else value.toString()


@Composable
private fun PlayerHudPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ControlPillBg)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp)
        }
    }
}

@Composable
private fun SubtitleModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun OffsetChip(text: String, active: Boolean = false, onClick: () -> Unit) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) colors.primary.copy(alpha = 0.14f) else colors.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (active) colors.primary else colors.onSurface)
    }
}

@Composable
private fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    background: Color = Color.Transparent,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun SubtitleOverlay(
    cue: SubtitleCue?,
    mode: SubtitleDisplayMode,
    fontScale: Float,
    bgStyle: Int,
    bottomPadding: androidx.compose.ui.unit.Dp,
    fullscreen: Boolean,
    modifier: Modifier = Modifier,
) {
    if (cue == null) return
    val textColor: Color
    val bgColor: Color
    val shadow: Shadow?
    when (bgStyle) {
        1 -> {
            textColor = Color.White
            bgColor = Color.Transparent
            shadow = Shadow(color = Color.Black.copy(alpha = 0.95f), offset = Offset(0f, 2f), blurRadius = 8f)
        }
        2 -> {
            textColor = Color.Black
            bgColor = Color.White.copy(alpha = 0.86f)
            shadow = null
        }
        else -> {
            textColor = Color.White
            bgColor = Color.Black.copy(alpha = 0.72f)
            shadow = null
        }
    }

    val primary: String
    val secondary: String?
    when (mode) {
        SubtitleDisplayMode.SOURCE -> {
            primary = cue.text
            secondary = null
        }
        SubtitleDisplayMode.TRANSLATION -> {
            primary = cue.translation.ifBlank { cue.text }
            secondary = null
        }
        SubtitleDisplayMode.BILINGUAL -> {
            primary = cue.translation.ifBlank { cue.text }
            secondary = if (cue.translation.isNotBlank() && cue.text.isNotBlank() && cue.translation != cue.text) cue.text else null
        }
    }
    if (primary.isBlank() && secondary.isNullOrBlank()) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = bottomPadding)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .padding(horizontal = if (bgColor == Color.Transparent) 4.dp else 14.dp, vertical = if (bgColor == Color.Transparent) 2.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (primary.isNotBlank()) {
                Text(
                    text = primary,
                    color = textColor,
                    fontSize = (if (fullscreen) 22.sp else 20.sp) * fontScale,
                    lineHeight = ((if (fullscreen) 30.sp else 27.sp) * fontScale),
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(shadow = shadow),
                )
            }
            if (!secondary.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = secondary,
                    color = textColor.copy(alpha = if (bgStyle == 2) 0.78f else 0.88f),
                    fontSize = 14.sp * fontScale,
                    lineHeight = 19.sp * fontScale,
                    textAlign = TextAlign.Center,
                    style = androidx.compose.ui.text.TextStyle(shadow = shadow),
                )
            }
        }
    }
}
