package com.gray.player.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.gray.player.App
import com.gray.player.AppTheme

/** Full-screen player for videos opened from other apps (file managers, browsers). */
class PlayerActivity : ComponentActivity() {
    private val controller by lazy { PlaybackController(this, (application as App).store, lifecycleScope) }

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
                controller.engine?.let { current ->
                    PlayerScreen(
                        controller = controller,
                        engine = current,
                        onVideoSize = { w, h -> requestedOrientation = orientationFor(w, h) },
                        onRotate = { requestedOrientation = flipped(requestedOrientation) },
                        onBack = ::finish,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        load(intent)
    }

    private fun load(intent: Intent): Boolean {
        val data = intent.data ?: run { finish(); return false }
        controller.load(data, intent.getStringExtra(EXTRA_TITLE) ?: data.lastPathSegment ?: "Video")
        return true
    }

    override fun onStop() {
        super.onStop()
        controller.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        controller.release()
    }

    companion object {
        const val EXTRA_TITLE = "title"
    }
}

fun orientationFor(w: Int, h: Int) =
    if (w >= h) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT

fun flipped(current: Int) =
    if (current == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
