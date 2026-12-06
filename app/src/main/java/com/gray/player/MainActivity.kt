package com.gray.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.gray.player.browse.AppIcons
import com.gray.player.browse.BrowseScreen
import com.gray.player.data.Video
import com.gray.player.home.HomeScreen
import com.gray.player.home.NowPlayingScreen
import com.gray.player.home.WebScreen
import com.gray.player.settings.SettingsScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings as SettingsIcon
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
                    AetherApp(app) { video ->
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

private enum class Tab(val label: String) { HOME("Home"), FILES("Files"), PLAYER("Player"), WEB("Web"), SETTINGS("Settings") }

@Composable
private fun AetherApp(app: App, onOpen: (Video) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(runCatching { Tab.valueOf(Settings.startTab.value) }.getOrDefault(Tab.HOME)) }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    val openFolder = { id: String -> folderId = id; tab = Tab.FILES }
    BackHandler(enabled = tab != Tab.HOME && folderId == null) { tab = Tab.HOME }

    Scaffold(
        containerColor = Aether.Oled,
        bottomBar = {
            NavigationBar(containerColor = Aether.Oled, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { if (tab == t && t == Tab.FILES) folderId = null else tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.HOME -> AppIcons.Home
                                    Tab.FILES -> AppIcons.Folder
                                    Tab.PLAYER -> AppIcons.Play
                                    Tab.WEB -> AppIcons.Web
                                    Tab.SETTINGS -> Icons.Filled.SettingsIcon
                                },
                                null,
                            )
                        },
                        label = { Text(t.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Aether.Text,
                            selectedTextColor = Aether.Text,
                            indicatorColor = Aether.Pill,
                            unselectedIconColor = Aether.Sub,
                            unselectedTextColor = Aether.Sub,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                Tab.HOME -> HomeScreen(app.repository, app.store, onOpen, onFolder = openFolder, onAllFolders = { folderId = null; tab = Tab.FILES })
                Tab.FILES -> BrowseScreen(app.repository, app.store, folderId, onFolder = { folderId = it }, onOpen = onOpen)
                Tab.PLAYER -> NowPlayingScreen(app.repository, app.store, onOpen)
                Tab.WEB -> WebScreen(app.repository, app.store, onFolder = openFolder, onOpen = onOpen)
                Tab.SETTINGS -> SettingsScreen(app.store)
            }
        }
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
