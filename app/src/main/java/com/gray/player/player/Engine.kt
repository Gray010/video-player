package com.gray.player.player

import android.view.SurfaceView
import kotlinx.coroutines.flow.StateFlow

enum class EngineKind(val label: String) { AUTO("Auto"), MEDIA3("Media3"), MPV("mpv") }

enum class Decoder(val label: String) {
    HARDWARE("Hardware"),

    /** mpv: decode on the hardware decoder, then copy frames back so filters and subtitles work. */
    HARDWARE_COMPATIBLE("Hardware compatible"),
    SOFTWARE("Software"),
}

data class EngineState(
    val playing: Boolean = false,
    val buffering: Boolean = true,
    val ended: Boolean = false,
    val durationMs: Long = 0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Set when this engine cannot play the file; Auto then hands over to the other engine. */
    val error: String? = null,
    /** Name of the decoder that failed, so it can be skipped next time. */
    val failedDecoder: String? = null,
    /** Set when frames keep dropping; Auto then moves to a lighter path. */
    val stutter: Boolean = false,
)

/** One playback backend. Created per file; [release] it before making another. */
interface Engine {
    val kind: EngineKind
    val decoder: Decoder
    val state: StateFlow<EngineState>
    val positionMs: Long

    fun attach(view: SurfaceView)
    fun play()
    fun pause()
    fun seekTo(ms: Long, exact: Boolean = true)
    fun setSpeed(speed: Float)
    fun release()
}
