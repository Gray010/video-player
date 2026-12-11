package com.gray.player.player

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import java.util.Locale
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asFrameworkPaint
import androidx.compose.ui.graphics.drawIntoCanvas
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gray.player.Aether
import com.gray.player.Settings
import com.gray.player.browse.AppIcons
import com.gray.player.browse.SeekBar
import com.gray.player.browse.formatDuration
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val skipMs get() = Settings.skipSeconds.value * 1000L
private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private enum class Drag { NONE, SEEK, BRIGHTNESS, VOLUME, ZOOM }

/**
 * The video with all its controls and gestures. [inline] is the Player tab's embedded view;
 * otherwise it fills the screen.
 */
@Composable
fun PlayerScreen(
    controller: PlaybackController,
    engine: Engine,
    onVideoSize: (Int, Int) -> Unit,
    onRotate: () -> Unit,
    onBack: (() -> Unit)?,
    inline: Boolean = false,
    onFullscreen: (() -> Unit)? = null,
) {
    val notice = controller.notice
    val context = LocalContext.current
    val activity = context as Activity
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val state by engine.state.collectAsStateWithLifecycle()

    var controls by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(engine.positionMs) }
    var scrubbing by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var boosted by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }

    LaunchedEffect(state.videoWidth, state.videoHeight) {
        if (Settings.autoRotate.value && state.videoWidth > 0 && state.videoHeight > 0) onVideoSize(state.videoWidth, state.videoHeight)
    }
    // Poll the clock only while something on screen shows it, to keep the CPU idle during playback.
    LaunchedEffect(engine, controls, scrubbing) {
        while (controls && !scrubbing) {
            position = engine.positionMs
            delay(250)
        }
    }
    LaunchedEffect(controls, state.playing, scrubbing) {
        if (controls && state.playing && !scrubbing) {
            delay((Settings.controlsHideSeconds.value * 1000).toLong())
            controls = false
        }
    }
    // The Player tab starts muted (setting); full screen starts with sound.
    LaunchedEffect(inline) { controller.muted = inline && Settings.mutePlayerTab.value }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4000)
            controller.notice = null
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black).clipToBounds().then(if (state.playing) Modifier.keepScreenOn() else Modifier),
        contentAlignment = Alignment.Center) {
        val ratio = if (state.videoWidth > 0 && state.videoHeight > 0) {
            state.videoWidth.toFloat() / state.videoHeight
        } else {
            maxWidth / maxHeight
        }
        val fitWidth = if (maxWidth / maxHeight > ratio) maxHeight * ratio else maxWidth
        val fitHeight = fitWidth / ratio
        val fillZoom = (maxWidth / fitWidth).coerceAtLeast(maxHeight / fitHeight).coerceIn(1f, 4f)
        // SurfaceView ignores graphicsLayer scaling, so zoom by laying the surface out bigger than the screen.
        key(engine) {
            AndroidView(
                factory = { SurfaceView(it).also(engine::attach) },
                modifier = Modifier.requiredSize(fitWidth * zoom, fitHeight * zoom),
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(engine) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = { at ->
                            if (locked) return@detectTapGestures
                            val skipOn = Settings.gestureDoubleTap.value
                            when {
                                skipOn && at.x < size.width / 3f -> {
                                    engine.seekTo((engine.positionMs - skipMs).coerceAtLeast(0))
                                    overlay = "−${Settings.skipSeconds.value} s"
                                }
                                skipOn && at.x > size.width * 2 / 3f -> {
                                    engine.seekTo(engine.positionMs + skipMs)
                                    overlay = "+${Settings.skipSeconds.value} s"
                                }
                                else -> if (engine.state.value.playing) engine.pause() else engine.play()
                            }
                        },
                        onLongPress = {
                            if (locked || !Settings.gestureHold.value) return@detectTapGestures
                            boosted = true
                            engine.setSpeed(Settings.holdSpeed.value)
                            overlay = "${Settings.holdSpeed.value.toString().removeSuffix(".0")}× speed"
                        },
                        onPress = {
                            tryAwaitRelease()
                            if (boosted) {
                                boosted = false
                                engine.setSpeed(speed)
                                overlay = null
                            }
                        },
                    )
                }
                .pointerInput(engine) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (locked) return@awaitEachGesture
                        var mode = Drag.NONE
                        var total = Offset.Zero
                        val startPos = engine.positionMs
                        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val startVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val startBrightness = activity.window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
                        var target = startPos
                        do {
                            val event = awaitPointerEvent()
                            if (Settings.gesturePinch.value && event.changes.count { it.pressed } >= 2 && !boosted) {
                                mode = Drag.ZOOM
                                zoom = (zoom * event.calculateZoom()).coerceIn(1f, 4f)
                                overlay = "${(zoom * 100).roundToInt()}%"
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (mode == Drag.ZOOM || boosted) continue
                            total += change.positionChange()
                            if (mode == Drag.NONE && total.getDistance() > viewConfiguration.touchSlop) {
                                mode = when {
                                    abs(total.x) > abs(total.y) -> if (Settings.gestureSeek.value) Drag.SEEK else Drag.NONE
                                    down.position.x < size.width / 2f -> if (Settings.gestureBrightness.value) Drag.BRIGHTNESS else Drag.NONE
                                    else -> if (Settings.gestureVolume.value) Drag.VOLUME else Drag.NONE
                                }
                            }
                            when (mode) {
                                Drag.SEEK -> {
                                    val d = engine.state.value.durationMs
                                    target = (startPos + (total.x / size.width * Settings.swipeSeekSeconds.value * 1000f).toLong())
                                        .coerceIn(0, if (d > 0) d else Long.MAX_VALUE)
                                    engine.seekTo(target, exact = false)
                                    val delta = (target - startPos) / 1000
                                    overlay = "${if (delta >= 0) "+" else "−"}${abs(delta)} s  ·  ${formatDuration(target)}"
                                }
                                Drag.BRIGHTNESS -> {
                                    val b = (startBrightness - total.y / (size.height * 0.7f)).coerceIn(0.01f, 1f)
                                    activity.window.attributes = activity.window.attributes.apply { screenBrightness = b }
                                    overlay = "Brightness ${(b * 100).roundToInt()}%"
                                }
                                Drag.VOLUME -> {
                                    val v = (startVolume - total.y / (size.height * 0.7f) * maxVolume).roundToInt()
                                        .coerceIn(0, maxVolume)
                                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                                    overlay = "Volume ${v * 100 / maxVolume.coerceAtLeast(1)}%"
                                }
                                else -> Unit
                            }
                            if (mode != Drag.NONE) change.consume()
                        } while (event.changes.any { it.pressed })
                        if (mode == Drag.SEEK) engine.seekTo(target)
                        if (mode != Drag.NONE) overlay = null
                    }
                },
        )

        state.cue?.let { text ->
            Text(
                text, color = Color.White, textAlign = TextAlign.Center,
                style = TextStyle(
                    fontSize = (18 * Settings.subtitleScale.value).sp, fontWeight = FontWeight.Medium,
                    shadow = Shadow(Color.Black, Offset(0f, 2f), 6f),
                ),
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = if (!controls) 28.dp else if (inline) 140.dp else 190.dp),
            )
        }
        overlay?.let { Pill(it, Modifier.align(Alignment.Center), big = true) }
        if (state.buffering && overlay == null && !controls) Pill("Loading…", Modifier.align(Alignment.Center))
        notice?.let { Pill(it, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 56.dp)) }

        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalCompact provides inline) {
            Box(Modifier.fillMaxSize()) {
                // Soft scrims top and bottom keep the picture visible instead of dimming all of it.
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.3f)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))),
                )
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.6f)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)))),
                )
                Box(Modifier.fillMaxSize().then(if (inline) Modifier else Modifier.safeDrawingPadding())) {
                    if (locked) {
                        GlassButton(size = 56, onClick = { locked = false }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) {
                            Icon(AppIcons.Lock, "Unlock", tint = Color.White, modifier = Modifier.size(iconDp(24)))
                        }
                    } else {
                        Row(
                            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (onBack != null) {
                                GlassButton(size = 40, onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(iconDp(20)))
                                }
                                Spacer(Modifier.width(10.dp))
                            }
                            // The Player tab prints the title under the video, so the small view keeps only the engine chip.
                            if (inline) Spacer(Modifier.weight(1f)) else Text(
                                controller.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                            )
                            EngineMenu(engine, controller)
                        }

                        Column(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(formatDuration(position), color = Aether.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                SeekBar(
                                    fraction = if (state.durationMs > 0) position.toFloat() / state.durationMs else 0f,
                                    onSeek = {
                                        scrubbing = true
                                        position = (it * state.durationMs).toLong()
                                        engine.seekTo(position, exact = false)
                                    },
                                    onSeekEnd = {
                                        engine.seekTo(position)
                                        scrubbing = false
                                    },
                                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                                    color = Color.White,
                                )
                                Text(formatDuration(state.durationMs), color = Aether.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                if (onFullscreen != null) {
                                    Spacer(Modifier.width(10.dp))
                                    GlassButton(size = 36, onClick = onFullscreen) {
                                        Icon(
                                            if (inline) AppIcons.Fullscreen else AppIcons.FullscreenExit,
                                            if (inline) "Full screen" else "Exit full screen",
                                            tint = Color.White, modifier = Modifier.size(iconDp(21)),
                                        )
                                    }
                                }
                            }
                            // Basic controls sit under the seekbar; nothing but the picture lives in the centre.
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (inline) 20.dp else 36.dp, Alignment.CenterHorizontally),
                            ) {
                                GlassButton(size = 46, onClick = { engine.seekTo((engine.positionMs - skipMs).coerceAtLeast(0)) }) {
                                    Icon(AppIcons.Replay10, "Back ${Settings.skipSeconds.value} seconds", tint = Color.White, modifier = Modifier.size(iconDp(23)))
                                }
                                GlassButton(size = 64, primary = true, onClick = { if (state.playing) engine.pause() else engine.play() }) {
                                    Icon(
                                        if (state.playing) AppIcons.Pause else Icons.Filled.PlayArrow,
                                        if (state.playing) "Pause" else "Play",
                                        tint = Color.White, modifier = Modifier.size(iconDp(32)),
                                    )
                                }
                                GlassButton(size = 46, onClick = { engine.seekTo(engine.positionMs + skipMs) }) {
                                    Icon(
                                        AppIcons.Replay10, "Forward ${Settings.skipSeconds.value} seconds", tint = Color.White,
                                        modifier = Modifier.size(iconDp(23)).graphicsLayer(scaleX = -1f),
                                    )
                                }
                            }
                            // Centred; scrolls sideways only if the screen is too narrow for every control.
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (inline) 6.dp else 8.dp),
                            ) {
                                GlassButton(size = 42, onClick = { controller.muted = !controller.muted }) {
                                    Icon(
                                        if (controller.muted) AppIcons.VolumeOff else AppIcons.VolumeUp,
                                        if (controller.muted) "Unmute" else "Mute",
                                        tint = Color.White, modifier = Modifier.size(iconDp(20)),
                                    )
                                }
                                GlassPill("${speed.toString().removeSuffix(".0")}x") {
                                    speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                                    engine.setSpeed(speed)
                                }
                                SubtitleMenu(engine, controller)
                                GlassPill(if (zoom > 1f) "Fill" else "Fit") { zoom = if (zoom > 1f) 1f else fillZoom }
                                if (!inline) GlassPill("Rotate", onRotate)
                                GlassButton(size = 42, onClick = { locked = true; controls = true }) {
                                    Icon(AppIcons.LockOpen, "Lock controls", tint = Color.White, modifier = Modifier.size(iconDp(19)))
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
            }
    }
}

@Composable
private fun iconDp(base: Int) = com.gray.player.iconSize(base) * (if (LocalCompact.current) 0.8f else 1f)

/** The Player tab's embedded player uses smaller controls than full screen. */
private val LocalCompact = staticCompositionLocalOf { false }

/**
 * Neutral frosted glass: a dark base keeps white icons readable on bright frames, a white wash
 * and a light rim make it read as glass. No accent colour on controls.
 */
private fun Modifier.glass(strength: Float, shape: Shape, pressed: Boolean = false, primary: Boolean = false): Modifier {
    val k = strength / 0.18f // 0.18 is the default strength, which gives the reference look
    val dark = 0.45f; val light = 0.10f
    return this
        // Soft neumorphic shadows go before the clip so the button's own clip can't cut them; a pressed button looks pushed in.
        .then(if (pressed) Modifier else Modifier.drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawIntoCanvas { canvas ->
                val paint = Paint()
                paint.asFrameworkPaint().apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer(10.dp.toPx(), 3.dp.toPx(), 4.dp.toPx(), Color.Black.copy(alpha = dark).toArgb())
                }
                canvas.drawOutline(outline, paint)
                paint.asFrameworkPaint().setShadowLayer(8.dp.toPx(), -2.dp.toPx(), -2.dp.toPx(), Color.White.copy(alpha = light).toArgb())
                canvas.drawOutline(outline, paint)
            }
        })
        .clip(shape)
        .background(Color.Black.copy(alpha = 0.28f))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = ((if (primary) 0.28f else 0.20f) * k).coerceIn(0f, 1f)), Color.White.copy(alpha = (0.05f * k).coerceIn(0f, 1f)))))
        .border(
            1.dp,
            Brush.linearGradient(listOf(Color.White.copy(alpha = if (primary) 0.65f else 0.50f), Color.White.copy(alpha = if (primary) 0.10f else 0.06f))),
            shape,
        )
}

/** A round glass control. */
@Composable
private fun GlassButton(
    size: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    primary: Boolean = false,
    content: @Composable () -> Unit,
) {
    val g = Settings.glassStrength.value
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .size((size * Settings.controlScale.value * (if (LocalCompact.current) 0.78f else 1f)).dp)
            .graphicsLayer(scaleX = if (pressed) 0.94f else 1f, scaleY = if (pressed) 0.94f else 1f)
            .glass(g, CircleShape, pressed, primary)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** CC: pick a subtitle track, load one from a file, and (mpv) shift its timing. */
@Composable
private fun SubtitleMenu(engine: Engine, controller: PlaybackController) {
    val state by engine.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(controller::addSubtitle)
    }
    Box {
        GlassPill(if (state.subtitle != null) "CC" else "CC off") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Off") },
                leadingIcon = { if (state.subtitle == null) Icon(Icons.Filled.Check, null) },
                onClick = { open = false; engine.selectSubtitle(null) },
            )
            state.subtitles.forEach { track ->
                DropdownMenuItem(
                    text = { Text(track.label) },
                    leadingIcon = { if (track.id == state.subtitle) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; engine.selectSubtitle(track.id) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Load from file") }, onClick = { open = false; pick.launch(arrayOf("*/*")) })
            if (engine.canDelaySubtitles) {
                val delay = controller.subtitleDelayMs
                DropdownMenuItem(
                    text = { Text("Sync: ${if (delay > 0) "+" else ""}${String.format(Locale.US, "%.1f", delay / 1000f)} s") },
                    onClick = {},
                    trailingIcon = {
                        Row {
                            TextButton(onClick = { controller.shiftSubtitles(-100) }) { Text("−0.1") }
                            TextButton(onClick = { controller.shiftSubtitles(100) }) { Text("+0.1") }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun GlassPill(label: String, onClick: () -> Unit) {
    val g = Settings.glassStrength.value
    val shape = RoundedCornerShape(50)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Text(
        label,
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .graphicsLayer(scaleX = if (pressed) 0.94f else 1f, scaleY = if (pressed) 0.94f else 1f)
            .glass(g, shape, pressed)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = if (LocalCompact.current) 10.dp else 14.dp, vertical = (9 * Settings.controlScale.value * (if (LocalCompact.current) 0.7f else 1f)).dp),
    )
}

@Composable
private fun EngineMenu(engine: Engine, controller: PlaybackController) {
    val choice = controller.choice
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            (if (choice == EngineKind.AUTO) "Auto · " else "") + "${engine.kind.label} · ${engine.decoder.label}",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.18f))
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text("Engine", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            EngineKind.entries.forEach { kind ->
                DropdownMenuItem(
                    text = { Text(kind.label) },
                    leadingIcon = { if (kind == choice) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; controller.onEngineChosen(kind, engine.positionMs) },
                )
            }
            HorizontalDivider()
            Text("Decoder", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Decoder.entries.forEach { d ->
                DropdownMenuItem(
                    text = { Text(d.label) },
                    leadingIcon = { if (d == engine.decoder) Icon(Icons.Filled.Check, null) },
                    onClick = { open = false; controller.onDecoderChosen(engine.kind, d, engine.positionMs) },
                )
            }
        }
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(
        text,
        color = Color.White,
        fontSize = if (big) 20.sp else 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}
