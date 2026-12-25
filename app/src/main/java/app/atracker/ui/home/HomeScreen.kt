package app.atracker.ui.home

import app.atracker.data.Suggestions
import app.atracker.domain.MediaMetadata
import app.atracker.ui.common.ratingText
import app.atracker.data.backup.AutoBackup
import app.atracker.domain.Streak
import app.atracker.data.UpdateChecker
import app.atracker.data.UpdateInfo
import app.atracker.data.db.AppSettingEntity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.atracker.ATrackerApp
import app.atracker.data.db.LibraryItem
import app.atracker.data.trackedTotal
import app.atracker.domain.LibraryStatus
import app.atracker.domain.MediaType
import app.atracker.ui.common.Cover
import app.atracker.ui.common.EmptyState
import app.atracker.ui.common.MediaRow
import app.atracker.ui.common.progressText
import app.atracker.ui.common.subtitle
import app.atracker.ui.common.vm
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

class HomeViewModel(private val app: ATrackerApp) : ViewModel() {
    val items: StateFlow<List<LibraryItem>> = app.database.libraryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun plusOne(mediaId: Long) { viewModelScope.launch { app.libraryRepository.incrementProgress(mediaId) } }
}

@Composable
fun HomeScreen(app: ATrackerApp, onOpen: (Long) -> Unit, onDiscover: () -> Unit) {
    val model = vm { HomeViewModel(app) }
    val items by model.items.collectAsState()

    if (items.isEmpty()) {
        EmptyState(
            "Welcome to ATracker",
            "Your private anime, manga, manhwa, manhua and novel library. Everything you track stays on this device.",
            action = { androidx.compose.material3.Button(onClick = onDiscover) { Text("Find something to track") } }
        )
        return
    }

    val current = items.filter { it.entry.status == LibraryStatus.CURRENT.name }.sortedByDescending { it.entry.lastActivityAt ?: it.entry.updatedAt }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var update by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<UpdateInfo?>(null) }
    // Quiet once-a-day check; a failure (offline) is ignored.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val dao = app.database.settingDao()
        val last = dao.get("update.lastCheck")?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last < 24 * 3_600_000L) return@LaunchedEffect
        try {
            val build = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0)).toInt()
            update = UpdateChecker().check(build)
            dao.put(AppSettingEntity("update.lastCheck", System.currentTimeMillis().toString()))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            val now = System.currentTimeMillis()
            val events by androidx.compose.runtime.remember { app.database.activityDao().observeBetween(now - 120L * 86_400_000L, now + 86_400_000L) }.collectAsState(initial = emptyList())
            val streak = Streak.compute(events.filter { it.voidedAt == null }.map { it.timestamp })
            if (streak > 0) androidx.compose.material3.AssistChip(
                onClick = {}, label = { Text(if (streak == 1) "1-day streak — keep it going!" else "$streak-day streak!") },
                modifier = Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)
            )
        }
        item {
            val lastBackup by androidx.compose.runtime.remember { app.database.settingDao().observe(AutoBackup.KEY_LAST) }.collectAsState(initial = "x")
            val ageDays = lastBackup?.toLongOrNull()?.let { (System.currentTimeMillis() - it) / 86_400_000L }
            if (lastBackup != "x" && (ageDays == null || ageDays >= 14) && items.size >= 5) {
                androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Back up your library", style = MaterialTheme.typography.titleSmall)
                        Text(if (ageDays == null) "You have never made a backup. Settings → Backup saves everything to a file you keep." else "Your last backup was $ageDays days ago. Settings → Backup takes a few seconds.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        update?.let { u ->
            item {
                androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Update available (build ${u.build})", style = MaterialTheme.typography.titleMedium)
                        Text(u.notes.substringAfter("What's new:", "").trim().ifEmpty { "A newer version of ATracker is ready." }, style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.TextButton(onClick = { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.downloadUrl))) }) { Text("Download") }
                    }
                }
            }
        }
        item {
            val year = java.time.Year.now().value
            val zone = java.time.ZoneId.systemDefault()
            val doneThisYear = items.filter { e -> e.entry.completedAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).year == year } == true }
            if (doneThisYear.isNotEmpty()) androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Your $year so far", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    val top = doneThisYear.groupingBy { MediaType.from(it.media.mediaType).label }.eachCount().maxByOrNull { it.value }
                    Text("${doneThisYear.size} titles finished" + (top?.let { " · mostly ${it.key} (${it.value})" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                    val best = doneThisYear.filter { it.entry.rating != null }.maxByOrNull { it.entry.rating ?: 0 }
                    if (best != null) Text("Highest rated: ${best.media.title} (${ratingText(best.entry.rating)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            // "Surprise me": by default a title you have NOT added yet (from the online catalogues); the chip switches to your plan list.
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val planned = items.filter { it.entry.status == LibraryStatus.PLANNED.name }
            var fromPlan by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            var fresh by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<MediaMetadata>>(emptyList()) }
            var loading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            var failed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
            var index by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
            var planPick by androidx.compose.runtime.remember(planned.size) { androidx.compose.runtime.mutableStateOf(planned.randomOrNull()) }
            var note by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
            fun loadFresh() {
                loading = true; failed = null
                scope.launch {
                    try {
                        val r = Suggestions.load(app, Suggestions.BROWSABLE, 20)
                        fresh = r.items; index = 0
                        if (r.items.isEmpty()) failed = "Could not find new titles right now. Check your connection."
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { failed = e.message ?: "Could not load" }
                    loading = false
                }
            }
            androidx.compose.runtime.LaunchedEffect(Unit) { loadFresh() }
            androidx.compose.material3.Card(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 0.dp)) {
                Column(Modifier.padding(12.dp)) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("Surprise me", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        androidx.compose.material3.FilterChip(selected = !fromPlan, onClick = { fromPlan = false }, label = { Text("New for me") })
                        androidx.compose.material3.FilterChip(selected = fromPlan, onClick = { fromPlan = true }, label = { Text("From my plan") }, modifier = Modifier.padding(start = 6.dp))
                    }
                    val pick = fresh.getOrNull(index)
                    when {
                        fromPlan && planPick == null -> Text("Nothing in your plan list yet.", style = MaterialTheme.typography.bodySmall)
                        fromPlan -> planPick?.let { p ->
                            androidx.compose.foundation.layout.Row(Modifier.padding(top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Cover(p.media.coverUrl, Modifier.size(width = 64.dp, height = 92.dp).clickable { onOpen(p.media.id) }, corner = 8.dp)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(p.media.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("From your ${planned.size} planned titles", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                androidx.compose.material3.FilledTonalButton(onClick = { planPick = planned.random() }) { Text("Shuffle") }
                            }
                        }
                        loading -> Text("Finding something new…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                        failed != null -> {
                            Text(failed ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                            androidx.compose.material3.TextButton(onClick = { loadFresh() }) { Text("Try again") }
                        }
                        pick != null -> androidx.compose.foundation.layout.Row(Modifier.padding(top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Cover(pick.coverUrl, Modifier.size(width = 64.dp, height = 92.dp).clickable {
                                scope.launch { try { onOpen(app.catalogueRepository.open(pick)) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { note = "Could not open: ${e.message}" } }
                            }, corner = 8.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(pick.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(pick.mediaType.label, pick.startYear?.toString(), pick.genres.firstOrNull()).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                androidx.compose.foundation.layout.Row {
                                    androidx.compose.material3.TextButton(onClick = {
                                        scope.launch {
                                            try {
                                                val added = app.catalogueRepository.open(pick).let { id -> app.libraryRepository.addToLibrary(id) }
                                                note = if (added) "Added “${pick.title}”." else "Already in your library."
                                                index = (index + 1) % maxOf(fresh.size, 1)
                                            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { note = "Could not add: ${e.message}" }
                                        }
                                    }) { Text("Add") }
                                    androidx.compose.material3.FilledTonalButton(onClick = { index = (index + 1) % maxOf(fresh.size, 1) }) { Text("Another") }
                                }
                            }
                        }
                    }
                    note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        val almost = current.filter { val t = it.media.trackedTotal(); t != null && t > 0 && it.entry.progress.toFloat() / t >= 0.75f && it.entry.progress < t }
        if (almost.isNotEmpty()) {
            item { Header("Almost finished") }
            item { Shelf(almost.take(12), onOpen) }
        }
        val topRated = items.filter { (it.entry.rating ?: 0) >= 90 }.sortedByDescending { it.entry.rating }
        if (topRated.isNotEmpty()) {
            item { Header("Your top rated") }
            item { Shelf(topRated.take(12), onOpen) }
        }
        if (current.isNotEmpty()) {
            item { Header("Continue") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(current.take(12), key = { "c${it.media.id}" }) { ContinueCard(it, onOpen) { id -> haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove); model.plusOne(id) } }
                }
            }
        }
        item { Header("Recently updated") }
        item { Shelf(items.sortedByDescending { it.entry.updatedAt }.take(12), onOpen) }
        item { Header("Recently added") }
        item { Shelf(items.sortedByDescending { it.entry.addedAt }.take(12), onOpen) }
        val favourites = items.filter { it.entry.favorite }
        if (favourites.isNotEmpty()) {
            item { Header("Favourites") }
            item { Shelf(favourites.take(12), onOpen) }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 20.dp, 16.dp, 6.dp))
}

@Composable
private fun ContinueCard(item: LibraryItem, onOpen: (Long) -> Unit, plusOne: (Long) -> Unit) {
    val type = MediaType.from(item.media.mediaType)
    val total = item.media.trackedTotal()
    Column(Modifier.width(158.dp)) {
        Cover(item.media.coverUrl, Modifier.fillMaxWidth().height(224.dp).clickable { onOpen(item.media.id) }, corner = 14.dp)
        Text(item.media.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(progressText(item.entry.progress, total, type.progressUnit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            androidx.compose.material3.FilledIconButton(onClick = { plusOne(item.media.id) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Filled.Add, "Add one ${type.progressUnit.singular} to ${item.media.title}") }
        }
        if (total != null && total > 0) androidx.compose.material3.LinearProgressIndicator(progress = { (item.entry.progress.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

@Composable
private fun QuickRow(item: LibraryItem, onOpen: (Long) -> Unit, plusOne: (Long) -> Unit) {
    val type = MediaType.from(item.media.mediaType)
    MediaRow(
        title = item.media.title, subtitle = item.media.subtitle(), coverUrl = item.media.coverUrl,
        extra = progressText(item.entry.progress, item.media.trackedTotal(), type.progressUnit),
        trailing = {
            FilledTonalIconButton(onClick = { plusOne(item.media.id) }) { Icon(Icons.Filled.Add, "Add one ${type.progressUnit.singular}") }
        }
    ) { onOpen(item.media.id) }
}

@Composable
private fun Shelf(items: List<LibraryItem>, onOpen: (Long) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.media.id }) { item ->
            Column(Modifier.width(104.dp).clickable { onOpen(item.media.id) }) {
                Cover(item.media.coverUrl, Modifier.size(width = 104.dp, height = 148.dp), corner = 10.dp)
                Text(item.media.title, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
