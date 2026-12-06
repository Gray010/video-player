package com.gray.player.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PlayerActivity : ComponentActivity() {
    private val store by lazy { (application as App).store }
    private var engine by mutableStateOf<Engine?>(null)
    private var choice by mutableStateOf(EngineKind.AUTO)
    private var notice by mutableStateOf<String?>(null)
    private var title by mutableStateOf("")
    private var uri: Uri? = null
    private var watchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (!load(intent)) return
        setContent {
            AppTheme {
                engine?.let { current ->
                    PlayerScreen(
                        engine = current,
                        title = title,
                        choice = choice,
                        notice = notice,
                        onNoticeShown = { notice = null },
                        onEngine = { kind -> choice = kind; open(kind, null, current.positionMs) },
                        onDecoder = { decoder -> choice = current.kind; open(current.kind, decoder, current.positionMs) },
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
        choice = EngineKind.AUTO
        open(EngineKind.AUTO, null, store.resumePosition(data.toString()))
        return true
    }

    /** Auto starts on Media3 (hardware, lightest on battery) and moves to mpv if Media3 can't play the file. */
    private fun open(kind: EngineKind, decoder: Decoder?, startMs: Long) {
        val target = uri ?: return
        watchJob?.cancel()
        engine?.release()
        val next = when (kind) {
            EngineKind.MPV -> MpvEngine(this, target, decoder ?: Decoder.HARDWARE_COMPATIBLE, startMs)
            else -> Media3Engine(this, target, decoder ?: Decoder.HARDWARE_COMPATIBLE, startMs)
        }
        engine = next
        watchJob = lifecycleScope.launch {
            val error = next.state.first { it.error != null }.error
            if (choice == EngineKind.AUTO && next.kind == EngineKind.MEDIA3) {
                notice = "Switched to mpv: $error"
                open(EngineKind.MPV, null, next.positionMs)
            } else {
                notice = "Can't play this file: $error"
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
        engine?.release()
        engine = null
    }

    companion object {
        const val EXTRA_TITLE = "title"
    }
}
