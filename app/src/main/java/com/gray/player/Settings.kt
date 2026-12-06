package com.gray.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Every user-tunable option. Each value is Compose state, so the UI updates the moment it changes,
 * and each write goes straight to SharedPreferences.
 */
object Settings {
    private lateinit var prefs: SharedPreferences
    private val all = mutableListOf<Setting<*>>()

    class Setting<T : Any>(val key: String, val default: T) {
        private var state by mutableStateOf(default)
        var value: T
            get() = state
            set(v) {
                state = v
                if (::prefs.isInitialized) prefs.edit { write(key, v) }
            }

        init { all += this }

        @Suppress("UNCHECKED_CAST")
        fun load() {
            state = when (default) {
                is Boolean -> prefs.getBoolean(key, default)
                is Int -> prefs.getInt(key, default)
                is Float -> prefs.getFloat(key, default)
                is String -> prefs.getString(key, default) ?: default
                else -> default
            } as T
        }

        fun reset() { value = default }
    }

    private fun SharedPreferences.Editor.write(key: String, v: Any) {
        when (v) {
            is Boolean -> putBoolean(key, v)
            is Int -> putInt(key, v)
            is Float -> putFloat(key, v)
            is String -> putString(key, v)
        }
    }

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        all.forEach { it.load() }
    }

    fun resetAll() = all.forEach { it.reset() }

    // Playback
    val defaultEngine = Setting("default_engine", "AUTO")
    val defaultDecoder = Setting("default_decoder", "HARDWARE_COMPATIBLE")
    val switchOnError = Setting("switch_on_error", true)
    val switchOnStutter = Setting("switch_on_stutter", true)
    val rememberEngine = Setting("remember_engine", true)
    val thermalBackoff = Setting("thermal_backoff", true)
    /** On tapping a part-watched video: "Ask", "Resume" or "Start" over. */
    val resumeMode = Setting("resume_mode", "Ask")
    val autoRotate = Setting("auto_rotate", true)
    val skipSeconds = Setting("skip_seconds", 10)
    val holdSpeed = Setting("hold_speed", 2f)
    val swipeSeekSeconds = Setting("swipe_seek_seconds", 90)
    val controlsHideSeconds = Setting("controls_hide_seconds", 3.5f)
    val gestureBrightness = Setting("gesture_brightness", true)
    val gestureVolume = Setting("gesture_volume", true)
    val gestureSeek = Setting("gesture_seek", true)
    val gestureDoubleTap = Setting("gesture_double_tap", true)
    val gesturePinch = Setting("gesture_pinch", true)
    val gestureHold = Setting("gesture_hold", true)
    val mpvHighQuality = Setting("mpv_high_quality", false)
    val mpvDeband = Setting("mpv_deband", false)

    // Browser
    val startTab = Setting("start_tab", "HOME")
    val showHidden = Setting("show_hidden", false)
    val tileMinWidth = Setting("tile_min_width", 160)
    val thumbAspect = Setting("thumb_aspect", "16:10")
    val thumbFit = Setting("thumb_fit", "Fit")
    val thumbBackdrop = Setting("thumb_backdrop", "Black")
    val thumbFrame = Setting("thumb_frame", 0)
    val showResumeBar = Setting("show_resume_bar", true)
    val showLabels = Setting("show_labels", true)
    val dimWatched = Setting("dim_watched", true)
    val newDays = Setting("new_days", 7)
    val previewAutoplay = Setting("preview_autoplay", true)

    // Appearance
    val accent = Setting("accent", "Indigo")
    val highlight = Setting("highlight", "Cyan")
    val background = Setting("background", "OLED")
    val cornerRadius = Setting("corner_radius", 14)
    val seekThickness = Setting("seek_thickness", 3)
    val controlScale = Setting("control_scale", 1f)
    val textScale = Setting("text_scale", 1f)
    val iconScale = Setting("icon_scale", 1.25f)
    val glassStrength = Setting("glass_strength", 0.18f)

    /** Tile shape for [video]-sized frames; "Original" follows each video's own shape. */
    fun thumbRatio(width: Int, height: Int): Float =
        if (thumbAspect.value == "Original" && width > 0 && height > 0) (width.toFloat() / height).coerceIn(0.5f, 2.4f) else thumbRatio

    val thumbRatio: Float
        get() = when (thumbAspect.value) {
            "16:9" -> 16f / 9f
            "4:3" -> 4f / 3f
            "1:1" -> 1f
            else -> 16f / 10f
        }
}
