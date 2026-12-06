package com.gray.player.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.gray.player.App
import com.gray.player.AppTheme
import com.gray.player.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerActivity : ComponentActivity() {
    private val store by lazy { (application as App).store }
    private var engine by mutableStateOf<Engine?>(null)
    private var choice by mutableStateOf(EngineKind.AUTO)
    private var notice by mutableStateOf<String?>(null)
    private var title by mutableStateOf("")
    private var uri: Uri? = null
    private var watchJob: Job? = null
    private var loadJob: Job? = null
    private var probe: Probe? = null
    private val tried = mutableSetOf<Pair<EngineKind, Decoder>>()
    private var thermalStatus = PowerManager.THERMAL_STATUS_NONE
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { onThermal(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (!load(intent)) return
        getSystemService(PowerManager::class.java).addThermalStatusListener(mainExecutor, thermalListener)
        setContent {
            AppTheme {
                engine?.let { current ->
                    PlayerScreen(
                        engine = current,
                        title = title,
                        choice = choice,
                        notice = notice,
                        onNoticeShown = { notice = null },
                        onEngine = { kind -> onEngineChosen(kind, current.positionMs) },
                        onDecoder = { decoder -> onDecoderChosen(current.kind, decoder, current.positionMs) },
                        onVideoSize = { w, h ->
                            requestedOrientation = if (w >= h) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            }
                        },
                        onRotate = {
                            requestedOrientation =
                                if (requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                }
                        },
                        onBack = ::finish,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        savePosition()
        load(intent)
    }

    private fun load(intent: Intent): Boolean {
        val data = intent.data ?: run { finish(); return false }
        uri = data
        title = intent.getStringExtra(EXTRA_TITLE) ?: data.lastPathSegment ?: "Video"
        val key = data.toString()
        val start = if (Settings.resume.value) store.resumePosition(key) else 0L
        loadJob?.cancel()
        watchJob?.cancel()
        engine?.release()
        engine = null
        tried.clear()
        loadJob = lifecycleScope.launch {
            val p = withContext(Dispatchers.IO) { AutoPicker.probe(this@PlayerActivity, data, title) }
            probe = p
            val manual = parsePick(store.enginePick("file:$key")) ?: defaultPick()
            choice = manual?.kind ?: EngineKind.AUTO
            val pick = manual ?: autoPick(key, p)
            pick.warning?.let { notice = it }
            open(pick.kind, pick.decoder, start)
        }
        return true
    }

    /** Auto: what worked for this file before, else for this file type, else the codec probe. */
    private fun autoPick(key: String, p: Probe): Pick {
        if (Settings.rememberEngine.value) {
            (parsePick(store.enginePick("auto:$key")) ?: parsePick(store.enginePick("type:${p.typeKey}")))?.let { return it }
        }
        return AutoPicker.pick(p, store.badDecoders)
    }

    /** The engine chosen in Settings, when it isn't Auto. */
    private fun defaultPick(): Pick? = parsePick("${Settings.defaultEngine.value}:${Settings.defaultDecoder.value}")
        ?.takeIf { it.kind != EngineKind.AUTO }

    private fun parsePick(value: String?): Pick? = value?.split(':')?.takeIf { it.size == 2 }?.let {
        runCatching { Pick(EngineKind.valueOf(it[0]), Decoder.valueOf(it[1])) }.getOrNull()
    }

    private fun onEngineChosen(kind: EngineKind, positionMs: Long) {
        val key = uri?.toString() ?: return
        choice = kind
        if (kind == EngineKind.AUTO) {
            store.saveEnginePick("file:$key", "")
            tried.clear()
            val pick = probe?.let { autoPick(key, it) } ?: Pick(EngineKind.MEDIA3, Decoder.HARDWARE_COMPATIBLE)
            open(pick.kind, pick.decoder, positionMs)
        } else {
            store.saveEnginePick("file:$key", "${kind.name}:${Decoder.HARDWARE_COMPATIBLE.name}")
            open(kind, Decoder.HARDWARE_COMPATIBLE, positionMs)
        }
    }

    private fun onDecoderChosen(kind: EngineKind, decoder: Decoder, positionMs: Long) {
        val key = uri?.toString() ?: return
        choice = kind
        store.saveEnginePick("file:$key", "${kind.name}:${decoder.name}")
        open(kind, decoder, positionMs)
    }

    private fun open(kind: EngineKind, decoder: Decoder, startMs: Long) {
        val target = uri ?: return
        watchJob?.cancel()
        engine?.release()
        tried += kind to decoder
        val next = when (kind) {
            EngineKind.MPV -> MpvEngine(this, target, decoder, startMs)
            else -> Media3Engine(this, target, decoder, startMs, store.badDecoders)
        }
        engine = next
        watchJob = lifecycleScope.launch {
            val s = next.state.first { it.error != null || (it.stutter && Settings.switchOnStutter.value) }
            s.failedDecoder?.let(store::addBadDecoder)
            when {
                choice != EngineKind.AUTO || (s.error != null && !Settings.switchOnError.value) ->
                    if (s.error != null) notice = "Can't play this file: ${s.error}"
                s.error != null -> {
                    val fallback = listOf(
                        EngineKind.MPV to Decoder.HARDWARE_COMPATIBLE,
                        EngineKind.MPV to Decoder.SOFTWARE,
                    ).firstOrNull { it !in tried }
                    if (fallback == null) {
                        notice = "Can't play this file: ${s.error}"
                    } else {
                        notice = "Switched to mpv (${fallback.second.label}): ${s.error}"
                        rememberPick(fallback, forType = kind == EngineKind.MEDIA3)
                        open(fallback.first, fallback.second, next.positionMs)
                    }
                }
                else -> {
                    // Stutter: step to the lightest path that hasn't been tried for this file.
                    val lighter = when {
                        kind == EngineKind.MEDIA3 -> EngineKind.MPV to Decoder.HARDWARE
                        decoder == Decoder.SOFTWARE -> EngineKind.MPV to Decoder.HARDWARE_COMPATIBLE
                        decoder == Decoder.HARDWARE_COMPATIBLE -> EngineKind.MPV to Decoder.HARDWARE
                        else -> null
                    }?.takeIf { it !in tried }
                    if (lighter == null) {
                        notice = "Playback is stuttering on this file"
                    } else {
                        notice = "Stutter detected: switched to mpv (${lighter.second.label})"
                        rememberPick(lighter, forType = false)
                        open(lighter.first, lighter.second, next.positionMs)
                    }
                }
            }
        }
    }

    private fun rememberPick(pick: Pair<EngineKind, Decoder>, forType: Boolean) {
        if (!Settings.rememberEngine.value) return
        val value = "${pick.first.name}:${pick.second.name}"
        uri?.let { store.saveEnginePick("auto:$it", value) }
        if (forType) probe?.let { store.saveEnginePick("type:${it.typeKey}", value) }
    }

    /** Warm phone: Auto drops to direct hardware decoding, the coolest path; hot: tell the user. */
    private fun onThermal(status: Int) {
        if (status <= thermalStatus) {
            thermalStatus = status
            return
        }
        thermalStatus = status
        if (!Settings.thermalBackoff.value) return
        val current = engine ?: return
        when {
            status >= PowerManager.THERMAL_STATUS_SEVERE ->
                notice = "Phone is getting hot. Consider pausing for a while."
            status >= PowerManager.THERMAL_STATUS_MODERATE ->
                if (choice == EngineKind.AUTO && current.kind == EngineKind.MPV && current.decoder != Decoder.HARDWARE) {
                    notice = "Phone is warm: switched to the lightest decoder"
                    open(EngineKind.MPV, Decoder.HARDWARE, current.positionMs)
                } else {
                    notice = "Phone is warm"
                }
        }
    }

    private fun savePosition() {
        val e = engine ?: return
        val key = uri?.toString() ?: return
        val duration = e.state.value.durationMs
        store.savePosition(key, if (e.state.value.ended) duration else e.positionMs, duration)
    }

    override fun onStop() {
        super.onStop()
        savePosition()
        engine?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        watchJob?.cancel()
        getSystemService(PowerManager::class.java).removeThermalStatusListener(thermalListener)
        engine?.release()
        engine = null
    }

    companion object {
        const val EXTRA_TITLE = "title"
    }
}
