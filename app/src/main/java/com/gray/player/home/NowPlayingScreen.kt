package com.gray.player.home

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.gray.player.SectionLabel
import com.gray.player.browse.AppIcons
import com.gray.player.browse.ScreenHeader
import com.gray.player.browse.Thumbnail
import com.gray.player.browse.formatDuration
import com.gray.player.data.Store
import com.gray.player.data.Video
import com.gray.player.data.VideoRepository

/** Player tab: the video you were last on, ready to resume, and what comes after it in its folder. */
@Composable
fun NowPlayingScreen(repository: VideoRepository, store: Store, onOpen: (Video) -> Unit) {
    val context = LocalContext.current
    val videos by repository.videos.collectAsStateWithLifecycle()
    val recent by store.recent.collectAsStateWithLifecycle()
    val progress by store.progress.collectAsStateWithLifecycle()
    val all = videos.orEmpty()
    val current = remember(all, recent) {
        val byKey = all.associateBy { it.key }
        recent.firstNotNullOfOrNull { byKey[it] } ?: all.maxByOrNull { it.dateAdded }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Player", AppIcons.Play)
        if (current == null) {
            Text("Nothing played yet.", color = Aether.Sub, modifier = Modifier.padding(18.dp))
            return@Column
        }
        val upNext = remember(all, current) {
            all.filter { it.folderId == current.folderId }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .let { list -> val i = list.indexOf(current); list.drop(i + 1) + list.take(i) }
                .take(20)
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Box(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).clickable { onOpen(current) }) {
                    Thumbnail(current, progress[current.key], Modifier.fillMaxWidth(), radius = 18.dp)
                    Box(
                        Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Aether.Cyan),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AppIcons.Play, "Play", tint = Aether.Oled, modifier = Modifier.size(32.dp)) }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(current.name, color = Aether.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
            }
            if (upNext.isNotEmpty()) {
                item {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                        SectionLabel("Up next", Modifier.weight(1f))
                        Text("Double-tap sides ±10s", color = Aether.Dim, fontSize = 11.sp)
                    }
                }
                items(upNext, key = { it.id }) { video ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(video) }.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumbnail(video, progress[video.key], Modifier.width(72.dp), radius = 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(video.name, color = Aether.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${formatDuration(video.durationMs)} • ${Formatter.formatShortFileSize(context, video.size)}",
                                color = Aether.Dim, fontSize = 12.sp,
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 102.dp, end = 18.dp), color = Aether.Border)
                }
            }
        }
    }
}
