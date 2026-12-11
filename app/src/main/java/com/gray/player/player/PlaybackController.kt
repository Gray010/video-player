package com.gray.player.player

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gray.player.Settings
import com.gray.player.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns playback of one video at a time: picks the engine (Smart Auto), switches on errors,
 * stutter and heat, and saves progress. Used by the Player tab and by the full-screen player.
 */
class PlaybackController(
    private val context: Context,
    private val store: Store,
    private val scope: CoroutineScope,
) {
    var engine by mutableStateOf<Engine?>(null)
        private set
    /** Sound off; the Player tab starts muted (setting), full screen starts with sound. */
    private var mutedState by mutableStateOf(false)
    var muted: Boolean
        get() = mutedState
        set(value) { mutedState = value; engine?.setMuted(value) }
    /** Playback speed for the whole video; back to 1x whenever a new video loads. */
    var speed by mutableFloatStateOf(1f)
    /** True until the first screen showing a freshly loaded video has applied the default mute. */
    var mutePending = false
    var choice by mutableStateOf(EngineKind.AUTO)
        private set
    var notice by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
        private set
    var uri by mutableStateOf<Uri?>(null)
        private set
    /** Subtitle files loaded by hand, and the sync shift; both survive engine switches. */
    private val externalSubs = mutableListOf<Uri>()
    var subtitleDelayMs by mutableStateOf(0L)
        private set
    private var watchJob: Job? = null
    private var loadJob: Job? = null
    private var probe: Probe? = null
    private val tried = mutableSetOf<Pair<EngineKind, Decoder>>()
    private var thermalStatus = PowerManager.THERMAL_STATUS_NONE
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { onThermal(it) }
    private val power = context.getSystemService(PowerManager::class.java)

    init {
        power.addThermalStatusListener(context.mainExecutor, thermalListener)
    }

    fun load(data: Uri, name: String, fromStart: Boolean = false) {
        if (uri != null) savePosition()
        uri = data
        title = name
        val key = data.toString()
        val start = if (fromStart || Settings.resumeMode.value == "Start") 0L else store.resumePosition(key)
        loadJob?.cancel()
        watchJob?.cancel()
        engine?.release()
        engine = null
        tried.clear()
        externalSubs.clear()
        subtitleDelayMs = 0
        speed = 1f
        mutePending = true
        loadJob = scope.launch {
            // Probing a stream would download part of it twice; streams start on Media3 and fall back to mpv.
            val network = data.scheme == "http" || data.scheme == "https"
            val p = if (network) Probe(null, null, 0, 0, title.substringAfterLast('.', "").lowercase())
            else withContext(Dispatchers.IO) { AutoPicker.probe(context, data, title) }
            probe = p
            val manual = parsePick(store.enginePick("file:$key")) ?: defaultPick()
            choice = manual?.kind ?: EngineKind.AUTO
            val pick = manual ?: if (network) Pick(EngineKind.MEDIA3, Decoder.HARDWARE_COMPATIBLE) else autoPick(key, p)
            pick.warning?.let { notice = it }
            open(pick.kind, pick.decoder, start)
        }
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

    fun onEngineChosen(kind: EngineKind, positionMs: Long) {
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

    fun onDecoderChosen(kind: EngineKind, decoder: Decoder, positionMs: Long) {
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
            EngineKind.MPV -> MpvEngine(context, target, decoder, startMs)
            else -> Media3Engine(context, target, decoder, startMs, store.badDecoders)
        }
        engine = next
        next.setMuted(muted)
        if (speed != 1f) next.setSpeed(speed)
        externalSubs.forEach(next::addSubtitle)
        if (subtitleDelayMs != 0L) next.setSubtitleDelay(subtitleDelayMs)
        watchJob = scope.launch {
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

    fun savePosition() {
        val e = engine ?: return
        val key = uri?.toString() ?: return
        val duration = e.state.value.durationMs
        store.savePosition(key, if (e.state.value.ended) duration else e.positionMs, duration)
    }

    fun addSubtitle(file: Uri) {
        externalSubs += file
        engine?.addSubtitle(file)
    }

    fun shiftSubtitles(byMs: Long) {
        subtitleDelayMs += byMs
        engine?.setSubtitleDelay(subtitleDelayMs)
    }

    fun pause() {
        savePosition()
        engine?.pause()
    }

    fun release() {
        savePosition()
        loadJob?.cancel()
        watchJob?.cancel()
        power.removeThermalStatusListener(thermalListener)
        engine?.release()
        engine = null
    }
}
