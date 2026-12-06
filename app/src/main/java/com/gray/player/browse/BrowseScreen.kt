package com.gray.player.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gray.player.data.Folder
import com.gray.player.data.Layout
import com.gray.player.data.SortBy
import com.gray.player.data.Store
import com.gray.player.data.Video
import com.gray.player.data.VideoRepository

private enum class BrowseTab(val label: String) { FOLDERS("Folders"), ALL("All videos"), FAVORITES("Favorites") }

@Composable
fun BrowseScreen(repository: VideoRepository, store: Store, onOpen: (Video) -> Unit) {
    val videos by repository.videos.collectAsStateWithLifecycle()
    val favorites by store.favorites.collectAsStateWithLifecycle()
    val hidden by store.hiddenFolders.collectAsStateWithLifecycle()
    val progress by store.progress.collectAsStateWithLifecycle()
    val sort by store.sort.collectAsStateWithLifecycle()
    val descending by store.descending.collectAsStateWithLifecycle()
    val layout by store.layout.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(BrowseTab.FOLDERS.ordinal) }
    var folderId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Video?>(null) }

    BackHandler(enabled = query.isNotEmpty() || folderId != null) {
        if (query.isNotEmpty()) query = "" else folderId = null
    }

    val all = videos.orEmpty()
    val videoOrder = remember(sort, descending) { videoComparator(sort, descending) }
    val folders = remember(all, hidden, showHidden, sort, descending) {
        all.groupBy { it.folderId }
            .map { (id, list) -> Folder(id, list.first().folderName, list.first().folderPath, list) }
            .filter { showHidden || it.id !in hidden }
            .sortedWith(folderComparator(sort, descending))
    }
    val visible = remember(all, hidden, showHidden) {
        if (showHidden) all else all.filter { it.folderId !in hidden }
    }
    val currentFolder = folders.firstOrNull { it.id == folderId } ?: all.firstOrNull { it.folderId == folderId }
        ?.let { v -> Folder(v.folderId, v.folderName, v.folderPath, all.filter { it.folderId == folderId }) }
    val shown = remember(visible, currentFolder, tab, query, favorites, videoOrder) {
        when {
            query.isNotBlank() -> visible.filter { it.name.contains(query.trim(), ignoreCase = true) }
            currentFolder != null -> currentFolder.videos
            tab == BrowseTab.ALL.ordinal -> visible
            tab == BrowseTab.FAVORITES.ordinal -> visible.filter { it.key in favorites }
            else -> emptyList()
        }.sortedWith(videoOrder)
    }
    val showFolders = query.isBlank() && currentFolder == null && tab == BrowseTab.FOLDERS.ordinal

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 12.dp)) {
                Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (currentFolder != null) {
                        IconButton(onClick = { folderId = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    } else {
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        currentFolder?.name ?: "Library",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { store.setLayout(Layout.entries[(layout.ordinal + 1) % Layout.entries.size]) }) {
                        Icon(
                            when (layout) {
                                Layout.LIST -> Icons.AutoMirrored.Filled.List
                                Layout.GRID -> AppIcons.GridView
                                Layout.BIG -> AppIcons.BigView
                            },
                            "Layout: ${layout.name.lowercase()}",
                        )
                    }
                    SortMenu(sort, descending, store::setSort)
                    OverflowMenu(showHidden, onToggleHidden = { showHidden = !showHidden }, onRefresh = { repository.refresh() })
                }
                SearchPill(query, onChange = { query = it })
                if (query.isBlank() && currentFolder == null) {
                    Row(
                        Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BrowseTab.entries.forEach { t ->
                            Chip(t.label, selected = tab == t.ordinal, onClick = { tab = t.ordinal })
                        }
                    }
                } else {
                    Spacer(Modifier.height(12.dp))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                videos == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                showFolders -> FolderGrid(
                    folders, hidden, layout,
                    unwatched = { f -> f.videos.count { it.key !in progress } },
                    onOpen = { folderId = it.id },
                    onToggleHidden = { store.toggleHidden(it.id) },
                )
                shown.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(
                        when {
                            query.isNotBlank() -> "No videos match \"$query\""
                            tab == BrowseTab.FAVORITES.ordinal -> "Long-press a video to add it to favorites"
                            else -> "No videos found"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LazyVerticalGrid(
                    columns = columnsFor(layout),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(shown, key = { it.id }) { video ->
                        VideoCard(
                            video, progress[video.key], layout,
                            onClick = { onOpen(video) },
                            onLongClick = { preview = video },
                        )
                    }
                }
            }
        }
    }

    preview?.let { video ->
        PreviewSheet(
            video = video,
            favorite = video.key in favorites,
            resumeMs = store.resumePosition(video.key),
            onToggleFavorite = { store.toggleFavorite(video.key) },
            onPlay = { preview = null; onOpen(video) },
            onDismiss = { preview = null },
        )
    }
}

@Composable
private fun FolderGrid(
    folders: List<Folder>,
    hidden: Set<String>,
    layout: Layout,
    unwatched: (Folder) -> Int,
    onOpen: (Folder) -> Unit,
    onToggleHidden: (Folder) -> Unit,
) {
    var menuFor by remember { mutableStateOf<String?>(null) }
    LazyVerticalGrid(
        columns = if (layout == Layout.BIG) GridCells.Adaptive(300.dp) else GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(folders, key = { it.id }) { folder ->
            Box {
                FolderCard(
                    folder, folder.id in hidden, unwatched(folder),
                    onClick = { onOpen(folder) },
                    onLongClick = { menuFor = folder.id },
                )
                DropdownMenu(expanded = menuFor == folder.id, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(
                        text = { Text(if (folder.id in hidden) "Show folder" else "Hide folder") },
                        onClick = { menuFor = null; onToggleHidden(folder) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchPill(query: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { field ->
                if (query.isEmpty()) {
                    Text("Search videos", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                }
                field()
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Clear search") }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SortMenu(sort: SortBy, descending: Boolean, onSort: (SortBy) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(AppIcons.Sort, "Sort") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortBy.entries.forEach { s ->
                DropdownMenuItem(
                    text = {
                        val label = when (s) {
                            SortBy.NAME -> "Name"
                            SortBy.DATE -> "Date added"
                            SortBy.SIZE -> "Size"
                            SortBy.LENGTH -> "Length"
                        }
                        Text(if (s == sort) "$label  ${if (descending) "↓" else "↑"}" else label)
                    },
                    leadingIcon = { if (s == sort) Icon(Icons.Filled.Check, null) },
                    onClick = { onSort(s) },
                )
            }
        }
    }
}

@Composable
private fun OverflowMenu(showHidden: Boolean, onToggleHidden: () -> Unit, onRefresh: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (showHidden) "Hide hidden folders" else "Show hidden folders") },
                onClick = { open = false; onToggleHidden() },
            )
            DropdownMenuItem(text = { Text("Refresh") }, onClick = { open = false; onRefresh() })
        }
    }
}

private fun columnsFor(layout: Layout) = when (layout) {
    Layout.LIST -> GridCells.Adaptive(400.dp)
    Layout.GRID -> GridCells.Adaptive(160.dp)
    Layout.BIG -> GridCells.Adaptive(340.dp)
}

private fun videoComparator(sort: SortBy, descending: Boolean): Comparator<Video> {
    val base: Comparator<Video> = when (sort) {
        SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        SortBy.DATE -> compareBy { it.dateAdded }
        SortBy.SIZE -> compareBy { it.size }
        SortBy.LENGTH -> compareBy { it.durationMs }
    }
    return if (descending) base.reversed() else base
}

private fun folderComparator(sort: SortBy, descending: Boolean): Comparator<Folder> {
    val base: Comparator<Folder> = when (sort) {
        SortBy.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        SortBy.DATE -> compareBy { it.latest.dateAdded }
        SortBy.SIZE -> compareBy { it.totalSize }
        SortBy.LENGTH -> compareBy { it.videos.size }
    }
    return if (descending) base.reversed() else base
}
