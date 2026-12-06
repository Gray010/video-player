package com.gray.player.browse

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.gray.player.data.Folder
import com.gray.player.data.Layout
import com.gray.player.data.Progress
import com.gray.player.data.Video

private val Shape = RoundedCornerShape(14.dp)
private const val NEW_FOR_MS = 7 * DateUtils.DAY_IN_MILLIS

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(
    video: Video,
    progress: Progress?,
    favorite: Boolean,
    layout: Layout,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val click = Modifier.clip(Shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
    if (layout == Layout.LIST) {
        Row(click.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(video, progress, favorite, Modifier.width(150.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { VideoText(video, maxLines = 2) }
        }
    } else {
        Column(click.padding(bottom = 6.dp)) {
            Thumbnail(video, progress, favorite, Modifier.fillMaxWidth(), big = layout == Layout.BIG)
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(horizontal = 4.dp)) { VideoText(video, maxLines = if (layout == Layout.BIG) 1 else 2) }
        }
    }
}

@Composable
private fun VideoText(video: Video, maxLines: Int) {
    val context = LocalContext.current
    Text(
        video.name.substringBeforeLast('.'),
        style = MaterialTheme.typography.titleSmall,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        listOf(
            Formatter.formatShortFileSize(context, video.size),
            DateUtils.getRelativeTimeSpanString(video.dateAdded).toString(),
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
fun Thumbnail(
    video: Video,
    progress: Progress?,
    favorite: Boolean,
    modifier: Modifier = Modifier,
    big: Boolean = false,
) {
    val watched = progress?.watched == true
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(Shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        AsyncImage(
            model = Thumb(video.uri),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(if (watched) 0.55f else 1f),
        )
        // Scrim so badges stay readable on bright frames.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)),
            ),
        )
        Row(
            Modifier.align(Alignment.TopStart).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val isNew = progress == null && System.currentTimeMillis() - video.dateAdded < NEW_FOR_MS
            if (isNew) Badge("NEW", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
            video.quality?.let { Badge(it) }
        }
        if (favorite) {
            Icon(
                Icons.Filled.Favorite, contentDescription = "Favorite",
                tint = Color(0xFFFF5C8A),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(if (big) 22.dp else 18.dp),
            )
        }
        if (watched) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("Watched", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (video.durationMs > 0) {
            Badge(formatDuration(video.durationMs), modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp))
        }
        if (progress != null && !watched && progress.fraction > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.fraction).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
fun Badge(
    text: String,
    background: Color = Color.Black.copy(alpha = 0.65f),
    color: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(background).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderCard(
    folder: Folder,
    hidden: Boolean,
    unwatched: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        Modifier.clip(Shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .alpha(if (hidden) 0.45f else 1f).padding(bottom = 6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            AsyncImage(
                model = Thumb(folder.latest.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
            Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AppIcons.Folder, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("${folder.videos.size}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            if (unwatched > 0) {
                Badge(
                    "$unwatched new",
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.onPrimary,
                    Modifier.align(Alignment.TopEnd).padding(6.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${folder.videos.size} videos · ${Formatter.formatShortFileSize(context, folder.totalSize)}" +
                    if (hidden) " · hidden" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
