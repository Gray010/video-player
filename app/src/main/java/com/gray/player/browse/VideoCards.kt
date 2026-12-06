package com.gray.player.browse

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.gray.player.data.Folder
import com.gray.player.data.Layout
import com.gray.player.data.Progress
import com.gray.player.data.Video

private val Shape = RoundedCornerShape(18.dp)
private const val NEW_FOR_MS = 7 * DateUtils.DAY_IN_MILLIS

/** A folder silhouette: a tab on the top-left joined to the body (two overlapping rounded rects fill as one). */
private val FolderShape = GenericShape { size, _ ->
    val r = size.minDimension * 0.07f
    val tabH = size.height * 0.14f
    addRoundRect(RoundRect(0f, 0f, size.width * 0.42f, tabH + r * 2, CornerRadius(r)))
    addRoundRect(RoundRect(0f, tabH, size.width, size.height, CornerRadius(r)))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(
    video: Video,
    progress: Progress?,
    layout: Layout,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val click = Modifier.clip(Shape).combinedClickable(onClick = onClick, onLongClick = onLongClick)
    if (layout == Layout.LIST) {
        Row(click.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(video, progress, Modifier.width(148.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) { VideoText(video, progress, maxLines = 2) }
        }
    } else {
        Column(click.padding(bottom = 6.dp)) {
            Thumbnail(video, progress, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Column(Modifier.padding(horizontal = 4.dp)) {
                VideoText(video, progress, maxLines = if (layout == Layout.BIG) 1 else 2)
            }
        }
    }
}

@Composable
private fun VideoText(video: Video, progress: Progress?, maxLines: Int) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    Text(
        video.name.substringBeforeLast('.'),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(2.dp))
    Text(
        buildAnnotatedString {
            val isNew = progress == null && System.currentTimeMillis() - video.dateAdded < NEW_FOR_MS
            when {
                progress?.watched == true -> withStyle(SpanStyle(color = primary)) { append("Watched · ") }
                isNew -> withStyle(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)) { append("New · ") }
            }
            append(
                listOfNotNull(
                    formatDuration(video.durationMs).takeIf { video.durationMs > 0 },
                    video.quality,
                    Formatter.formatShortFileSize(context, video.size),
                ).joinToString(" · "),
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A clean frame: no text on the picture, only a thin resume line along the bottom. */
@Composable
fun Thumbnail(video: Video, progress: Progress?, modifier: Modifier = Modifier) {
    val watched = progress?.watched == true
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(Shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        AsyncImage(
            model = Thumb(video.uri),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(if (watched) 0.5f else 1f),
        )
        if (progress != null && !watched && progress.fraction > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.fraction).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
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
        // A folder in the accent colour holding the newest video's frame, like a photo tucked inside.
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.45f).clip(FolderShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            AsyncImage(
                model = Thumb(folder.latest.uri),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, end = 6.dp, top = 22.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(
                folder.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val primary = MaterialTheme.colorScheme.primary
            Text(
                buildAnnotatedString {
                    append("${folder.videos.size} videos · ${Formatter.formatShortFileSize(context, folder.totalSize)}")
                    if (unwatched > 0) withStyle(SpanStyle(color = primary)) { append(" · $unwatched new") }
                    if (hidden) append(" · hidden")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
