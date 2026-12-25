package app.atracker.data

import app.atracker.ATrackerApp
import app.atracker.data.provider.BrowseKind
import app.atracker.domain.MediaMetadata
import app.atracker.domain.MediaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random

/** Titles from the online catalogues that are NOT in the library: Discover's tunnel and Home's "Surprise me". */
object Suggestions {
    /** Categories that can be browsed online (web novels have no browsable catalogue). */
    val BROWSABLE = listOf(MediaType.ANIME, MediaType.MANGA, MediaType.MANHWA, MediaType.MANHUA, MediaType.LIGHT_NOVEL, MediaType.MOVIE)

    class Result(val items: List<MediaMetadata>, val errors: String)

    suspend fun load(app: ATrackerApp, types: List<MediaType>, limit: Int = 36): Result = coroutineScope {
        val lib = app.database.libraryDao()
        val knownIds = lib.librarySources().map { it.provider to it.externalId }.toSet()
        val knownTitles = lib.libraryTitles().map { it.lowercase() }.toSet()
        val outcomes = types.filter { it in BROWSABLE }.map { t ->
            async {
                val kind = if (Random.nextInt(3) == 0) BrowseKind.RECENT else BrowseKind.POPULAR
                try { app.catalogueRepository.browse(kind, t, Random.nextInt(1, 6)) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            }
        }.awaitAll().filterNotNull()
        val items = outcomes.flatMap { it.remote }
            .filter { it.coverUrl != null && (it.provider to it.externalId) !in knownIds && it.title.lowercase() !in knownTitles }
            .distinctBy { it.title.lowercase() }.shuffled().take(limit)
        Result(items, outcomes.flatMap { it.errors.entries }.distinctBy { it.value }.joinToString { "${it.key}: ${it.value}" })
    }
}
