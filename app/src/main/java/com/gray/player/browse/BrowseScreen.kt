package com.gray.player.browse

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gray.player.data.Folder
import com.gray.player.data.Layout
import com.gray.player.data.SortBy
import com.gray.player.data.Store
import com.gray.player.data.Video
import com.gray.player.data.VideoRepository

private enum class BrowseTab(val label: String) { FOLDERS("Folders"), ALL("All videos"), FAVORITES("Favorites") }

@OptIn(ExperimentalMaterial3Api::class)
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
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Video?>(null) }

    BackHandler(enabled = searching || folderId != null) {
        if (searching) { searching = false; query = "" } else folderId = null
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

    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scroll,
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    if (currentFolder != null && !searching) {
                        IconButton(onClick = { folderId = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    }
                },
                title = {
                    if (searching) {
                        SearchField(query, onChange = { query = it })
                    } else {
                        Text(currentFolder?.name ?: "Videos", maxLines = 1)
                    }
                },
                actions = {
                    if (searching) {
                        IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.Filled.Close, "Close search") }
                    } else {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, "Search") }
                    }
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
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (query.isBlank() && currentFolder == null) {
                PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                    BrowseTab.entries.forEach { t ->
                        Tab(selected = tab == t.ordinal, onClick = { tab = t.ordinal }, text = { Text(t.label) })
                    }
                }
            }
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
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(shown, key = { it.id }) { video ->
                        VideoCard(
                            video, progress[video.key], video.key in favorites, layout,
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
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Search all videos") },
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.focusRequester(focus),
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
