package com.gray.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.gray.player.browse.BrowseScreen
import com.gray.player.player.PlayerActivity

private val videoPermissions =
    if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as App
        setContent {
            AppTheme {
                var granted by remember { mutableStateOf(hasAccess()) }
                val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = hasAccess()
                }
                if (granted) {
                    LaunchedEffect(Unit) { app.repository.start() }
                    BrowseScreen(app.repository, app.store) { video ->
                        startActivity(
                            Intent(this, PlayerActivity::class.java)
                                .setData(video.uri)
                                .putExtra(PlayerActivity.EXTRA_TITLE, video.name),
                        )
                    }
                } else {
                    LaunchedEffect(Unit) { request.launch(videoPermissions) }
                    PermissionScreen { request.launch(videoPermissions) }
                }
            }
        }
    }

    // Android 14 "selected photos and videos" also counts as access: we show what was shared.
    private fun hasAccess() = videoPermissions.any {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB69DFF),
            onPrimary = Color(0xFF21005D),
            primaryContainer = Color(0xFF4A2D9C),
            background = Color(0xFF0E0E10),
            surface = Color(0xFF0E0E10),
            surfaceContainerLow = Color(0xFF151518),
            surfaceContainer = Color(0xFF1A1A1E),
            surfaceContainerHigh = Color(0xFF222226),
            surfaceContainerHighest = Color(0xFF2A2A2F),
        ),
    ) {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Allow access to your videos", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "The player needs to read the videos on this phone to show them here.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onGrant) { Text("Allow") }
    }
}
