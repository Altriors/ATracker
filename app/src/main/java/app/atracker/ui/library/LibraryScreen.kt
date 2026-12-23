package app.atracker.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.remember
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.atracker.ATrackerApp
import app.atracker.data.db.CustomListItemEntity
import app.atracker.data.LibrarySort
import app.atracker.data.db.LibraryItem
import app.atracker.data.trackedTotal
import app.atracker.domain.LibraryStatus
import app.atracker.domain.MediaType
import app.atracker.domain.PublicationStatus
import app.atracker.ui.common.Cover
import app.atracker.ui.common.EmptyState
import app.atracker.ui.common.MediaRow
import app.atracker.ui.common.Picker
import app.atracker.ui.common.chipLabel
import app.atracker.ui.common.progressText
import app.atracker.ui.common.ratingText
import app.atracker.ui.common.subtitle
import app.atracker.ui.common.vm

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(app: ATrackerApp, onOpen: (Long) -> Unit, onDiscover: () -> Unit, onFranchises: () -> Unit, onCalendar: () -> Unit) {
    val model = vm { LibraryViewModel(app) }
    val items by model.items.collectAsState()
    val filters by model.filters.collectAsState()
    val total by model.totalCount.collectAsState()
    val genres by model.allGenres.collectAsState()
    val years by model.allYears.collectAsState()
    // 0 = grid, 1 = list, 2 = cover flow (3D carousel)
    var mode by rememberSaveable { mutableStateOf(0) }
    val grid = mode == 0
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    val selecting = selected.isNotEmpty()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tap: (Long) -> Unit = { id -> if (selecting) selected = if (id in selected) selected - id else selected + id else onOpen(id) }
    val hold: (Long) -> Unit = { id -> selected = selected + id }
    // Titles removed by a filter change must not stay selected invisibly.
    androidx.compose.runtime.LaunchedEffect(items) { selected = selected.intersect(items.map { it.media.id }.toSet()) }

    Column(Modifier.fillMaxSize()) {
        if (selecting) BulkBar(app, selected, onClear = { selected = emptySet() }, onSelectAll = { selected = items.map { it.media.id }.toSet() }, scope = scope)
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 8.dp, 0.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = filters.query, onValueChange = { model.update { f -> f.copy(query = it) } },
                modifier = Modifier.weight(1f), singleLine = true, placeholder = { Text("Search your library") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }
            )
            androidx.compose.material3.TextButton(onClick = onFranchises) { Text("Franchises") }
            val calendarOn by app.database.settingDao().observe("calendar.enabled").collectAsState(initial = null)
            if (calendarOn != "off") androidx.compose.material3.TextButton(onClick = onCalendar) { Text("Calendar") }
            IconButton(onClick = { mode = (mode + 1) % 3 }) {
                Icon(when (mode) { 0 -> Icons.AutoMirrored.Filled.ViewList; 1 -> Icons.Filled.ViewCarousel; else -> Icons.Filled.GridView }, when (mode) { 0 -> "List view"; 1 -> "Cover flow view"; else -> "Grid view" })
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(filters.type == null, { model.update { f -> f.copy(type = null) } }, { Text("All") }) }
            items(MediaType.entries.toList()) { t ->
                FilterChip(filters.type == t, { model.update { f -> f.copy(type = t) } }, { Text(t.label) })
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(filters.status == null, { model.update { f -> f.copy(status = null) } }, { Text("Any status") }) }
            items(LibraryStatus.entries.toList()) { s ->
                FilterChip(filters.status == s, { model.update { f -> f.copy(status = s) } }, { Text(s.chipLabel(filters.type)) })
            }
        }
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Picker("Sort", filters.sort, LibrarySort.entries.toList(), { it.label }, { it?.let { s -> model.update { f -> f.copy(sort = s) } } }, anyLabel = null)
            Picker("More filters${if (filters.genre != null || filters.year != null || filters.pubStatus != null || filters.minRating != null) " •" else ""}", null as String?, emptyList(), { it }, { }, anyLabel = null,
                modifier = Modifier.clickable { showFilters = !showFilters })
            Text("${items.size} of $total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = { model.update { f -> f.copy(favoritesOnly = !f.favoritesOnly) } }) {
                Icon(Icons.Filled.Favorite, "Favourites only", tint = if (filters.favoritesOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (showFilters) {
            Row(Modifier.padding(horizontal = 4.dp)) {
                Picker("Genre", filters.genre, genres, { it }, { g -> model.update { f -> f.copy(genre = g) } })
                Picker("Year", filters.year, years, { it.toString() }, { y -> model.update { f -> f.copy(year = y) } })
            }
            Row(Modifier.padding(horizontal = 4.dp)) {
                Picker("Publication", filters.pubStatus, PublicationStatus.entries.toList(), { it.label }, { p -> model.update { f -> f.copy(pubStatus = p) } })
                Picker("Min rating", filters.minRating, listOf(50, 60, 70, 80, 90), { ratingText(it) + "+" }, { r -> model.update { f -> f.copy(minRating = r) } })
            }
        }

        when {
            total == 0 -> EmptyState(
                "Your library is empty",
                "Find something in Discover and add it. Nothing from the online catalogue is added unless you choose it.",
                action = { androidx.compose.material3.Button(onClick = onDiscover) { Text("Discover titles") } }
            )
            items.isEmpty() -> EmptyState("Nothing matches", "Try removing a filter or changing the search.")
            mode == 2 -> CoverFlow(items, tap)
            grid -> LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp), contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                gridItems(items, key = { it.media.id }) { GridCard(it, it.media.id in selected, tap, hold) }
            }
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                items(items, key = { it.media.id }) { item ->
                    val type = MediaType.from(item.media.mediaType)
                    val isSel = item.media.id in selected
                    Box(Modifier.fillMaxWidth().background(if (isSel) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)) {
                        MediaRow(
                            title = item.media.title, subtitle = item.media.subtitle(), coverUrl = item.media.coverUrl,
                            extra = LibraryStatus.from(item.entry.status).label(type) + " · " +
                                progressText(item.entry.progress, item.media.trackedTotal(), type.progressUnit),
                            badge = item.entry.rating?.let { "Your rating ${ratingText(it)}/10" }
                        ) { }
                        Box(Modifier.matchParentSize().combinedClickable(onClick = { tap(item.media.id) }, onLongClick = { hold(item.media.id) }, onClickLabel = if (selecting) "Select" else "Open", onLongClickLabel = "Select for bulk edit"))
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun GridCard(item: LibraryItem, selected: Boolean, onTap: (Long) -> Unit, onHold: (Long) -> Unit) {
    val type = MediaType.from(item.media.mediaType)
    val total = item.media.trackedTotal()
    Column(Modifier.combinedClickable(onClick = { onTap(item.media.id) }, onLongClick = { onHold(item.media.id) }, onLongClickLabel = "Select for bulk edit")
        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f)) {
            if (selected) Icon(Icons.Filled.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).zIndex(1f))
            Cover(item.media.coverUrl, Modifier.fillMaxSize(), corner = 10.dp)
            if (item.entry.favorite) {
                Icon(Icons.Filled.Favorite, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
        }
        Text(item.media.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Text(
            progressText(item.entry.progress, total, type.progressUnit), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BulkBar(app: ATrackerApp, selected: Set<Long>, onClear: () -> Unit, onSelectAll: () -> Unit, scope: kotlinx.coroutines.CoroutineScope) {
    var statusMenu by remember { mutableStateOf(false) }
    var listDialog by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val lists by app.database.listDao().observeSummaries().collectAsState(initial = emptyList())
    val repo = app.libraryRepository
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Cancel selection") }
        Text("${selected.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        androidx.compose.material3.TextButton(onClick = onSelectAll) { Text("All") }
        Box {
            androidx.compose.material3.TextButton(onClick = { statusMenu = true }) { Text("Status") }
            androidx.compose.material3.DropdownMenu(statusMenu, { statusMenu = false }) {
                LibraryStatus.entries.forEach { st ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(st.chipLabel(null)) }, onClick = {
                        statusMenu = false
                        scope.launch { selected.forEach { repo.setStatus(it, st) } }
                        onClear()
                    })
                }
            }
        }
        IconButton(onClick = { scope.launch { selected.forEach { repo.setFavorite(it, true) } }; onClear() }) { Icon(Icons.Filled.Favorite, "Favourite selected") }
        IconButton(onClick = { listDialog = true }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add selected to a list") }
        IconButton(onClick = { confirmRemove = true }) { Icon(Icons.Filled.Delete, "Remove selected from library") }
    }
    if (listDialog) androidx.compose.material3.AlertDialog(
        onDismissRequest = { listDialog = false }, title = { Text("Add ${selected.size} titles to…") },
        text = {
            if (lists.isEmpty()) Text("You have no lists yet. Create one from the profile menu → Custom lists.")
            else Column { lists.forEach { l ->
                androidx.compose.material3.TextButton(onClick = {
                    scope.launch { selected.forEach { app.database.listDao().addItem(CustomListItemEntity(l.id, it, 0, System.currentTimeMillis())) } }
                    listDialog = false; onClear()
                }) { Text(l.name) }
            } }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { listDialog = false }) { Text("Cancel") } }
    )
    if (confirmRemove) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmRemove = false }, title = { Text("Remove ${selected.size} titles?") },
        text = { Text("They leave your library. Their tracking history is kept.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { scope.launch { selected.forEach { repo.removeFromLibrary(it) } }; confirmRemove = false; onClear() }) { Text("Remove") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } }
    )
}

/** 3D cover flow: swipe through your library; the centred cover faces you, the others tilt away. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CoverFlow(items: List<LibraryItem>, onTap: (Long) -> Unit) {
    val pager = androidx.compose.foundation.pager.rememberPagerState { items.size }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 96.dp), pageSpacing = (-40).dp, verticalAlignment = Alignment.CenterVertically
        ) { page ->
            val item = items[page]
            Box(
                Modifier.fillMaxWidth().aspectRatio(0.68f)
                    .graphicsLayer {
                        val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
                        rotationY = off * 38f
                        val sc = 1f - 0.22f * kotlin.math.abs(off).coerceAtMost(1f)
                        scaleX = sc; scaleY = sc
                        alpha = 1f - 0.35f * kotlin.math.abs(off).coerceAtMost(1f)
                        cameraDistance = 16f * density
                    }
                    .clickable { onTap(item.media.id) }
            ) { app.atracker.ui.common.Cover(item.media.coverUrl, Modifier.fillMaxSize(), corner = 14.dp) }
        }
        val cur = items.getOrNull(pager.currentPage)
        if (cur != null) {
            val type = MediaType.from(cur.media.mediaType)
            Text(cur.media.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, modifier = Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp))
            Text(LibraryStatus.from(cur.entry.status).label(type) + " · " + progressText(cur.entry.progress, cur.media.trackedTotal(), type.progressUnit),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 16.dp))
        }
    }
}
