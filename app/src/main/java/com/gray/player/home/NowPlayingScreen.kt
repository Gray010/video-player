package com.gray.player.home

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gray.player.Aether
import com.gray.player.iconSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.gray.player.Settings
import com.gray.player.player.PlaybackController
import com.gray.player.player.PlayerScreen
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import com.gray.player.SectionLabel
import com.gray.player.browse.AppIcons
import com.gray.player.browse.ScreenHeader
import com.gray.player.browse.Thumbnail
import com.gray.player.browse.formatDuration
import com.gray.player.data.Store
import com.gray.player.data.Video
import com.gray.player.data.VideoRepository

/** Player tab: the current video playing inline, with what comes after it in its folder. */
@Composable
fun NowPlayingScreen(
    repository: VideoRepository,
    store: Store,
    controller: PlaybackController,
    onOpen: (Video) -> Unit,
    onFullscreen: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val videos by repository.videos.collectAsStateWithLifecycle()
    val recent by store.recent.collectAsStateWithLifecycle()
    val progress by store.progress.collectAsStateWithLifecycle()
    val all = videos.orEmpty()
    val loaded = controller.uri?.toString()
    val byKey = remember(all) { all.associateBy { it.key } }
    val current = remember(byKey, recent, loaded) {
        if (loaded != null) byKey[loaded] else recent.firstNotNullOfOrNull { byKey[it] } ?: all.maxByOrNull { it.dateAdded }
    }
    // Something is loaded that isn't in the library: a stream or a file shared from another app.
    val external = loaded != null && current == null
    var askLink by remember { mutableStateOf(false) }
    if (askLink) {
        OpenLinkDialog(recent.filter { it.startsWith("http") }, onDismiss = { askLink = false }) { askLink = false; onOpenLink(it) }
    }
    // Nothing loaded yet: queue up the last played video (or the newest) so the tab is never empty.
    LaunchedEffect(current) {
        if (controller.uri == null && current != null) controller.load(current.uri, current.name)
    }

    Column(Modifier.fillMaxSize()) {
        // Always say where the video comes from.
        ScreenHeader(current?.folderName ?: if (external) "Stream" else "Player", AppIcons.Play) {
            TextButton(onClick = { askLink = true }) {
                Icon(AppIcons.Link, null, tint = Aether.Sub, modifier = Modifier.size(iconSize(20)))
                Spacer(Modifier.width(6.dp))
                Text("Open link", color = Aether.Sub)
            }
        }
        if (current == null && !external) {
            Text("Nothing played yet", color = Aether.Sub, modifier = Modifier.padding(18.dp))
            return@Column
        }
        // One scrolling column (not lazy) so the playing surface survives scrolling off screen; up next is capped at 20.
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            val ratio = if (current != null && current.width > 0 && current.height > 0) current.width.toFloat() / current.height else 16f / 9f
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 12.dp).fillMaxWidth().heightIn(max = if (ratio < 1f) 600.dp else 360.dp)
                    .aspectRatio(ratio.coerceAtLeast(0.5f), matchHeightConstraintsFirst = ratio < 1f)
                    .clip(RoundedCornerShape(18.dp)).background(Color.Black),
            ) {
                val engine = controller.engine
                if (engine != null) {
                    PlayerScreen(
                        controller = controller, engine = engine, onVideoSize = { _, _ -> }, onRotate = {}, onBack = null,
                        inline = true, onFullscreen = onFullscreen,
                    )
                } else if (current != null) {
                    Thumbnail(current, progress[current.key], Modifier.fillMaxSize(), radius = 18.dp)
                }
            }
            if (current == null) {
                Text(
                    controller.title, color = Aether.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                )
                if (loaded?.startsWith("http://127.0.0.1") == false) Text(loaded, color = Aether.Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 18.dp))
                return@Column
            }
            val upNext = remember(all, current) {
                all.filter { it.folderId == current.folderId }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                    .let { list -> val i = list.indexOf(current); list.drop(i + 1) + list.take(i) }
                    .take(20)
            }
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text(current.name, color = Aether.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOfNotNull(
                        if (current.width > 0) "${current.width} × ${current.height}" else null,
                        formatDuration(current.durationMs),
                        Formatter.formatShortFileSize(context, current.size),
                    ).joinToString(" • "),
                    color = Aether.Sub, fontSize = 13.sp,
                )
            }
            if (upNext.isNotEmpty()) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    SectionLabel("Up next", Modifier.weight(1f))
                    Text("Double-tap sides ±${Settings.skipSeconds.value}s", color = Aether.Dim, fontSize = 11.sp)
                }
                upNext.forEach { video ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(video) }.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumbnail(video, progress[video.key], Modifier.width(140.dp), radius = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(video.name, color = Aether.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${formatDuration(video.durationMs)} • ${Formatter.formatShortFileSize(context, video.size)}",
                                color = Aether.Dim, fontSize = 12.sp,
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 170.dp, end = 18.dp), color = Aether.Border)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Paste a stream link (http, HLS .m3u8, DASH .mpd); recent links are one tap away. */
@Composable
private fun OpenLinkDialog(recentLinks: List<String>, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var url by remember { mutableStateOf("") }
    val valid = url.trim().let { it.startsWith("http://") || it.startsWith("https://") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Open link") },
        text = {
            Column {
                OutlinedTextField(
                    url, { url = it }, singleLine = true, placeholder = { Text("https://…") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                recentLinks.take(5).forEach { link ->
                    Text(
                        link, color = Aether.Sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(link) }.padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onOpen(url.trim()) }) { Text("Play") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
