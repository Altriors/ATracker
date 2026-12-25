package app.atracker.data.provider

import app.atracker.domain.Credit
import app.atracker.domain.CreditRole
import app.atracker.domain.MediaMetadata
import app.atracker.domain.MediaType
import app.atracker.domain.Providers
import app.atracker.domain.PublicationStatus
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale

/**
 * The Movie Database (themoviedb.org): live-action films in every language (English, Hindi, Telugu, Tamil,
 * Japanese, Korean ...). Needs the owner's free key; without one every call fails with a clear message instead
 * of returning nothing. Animated Japanese films are not excluded here, but anime titles come from AniList.
 * Attribution: this product uses the TMDB API but is not endorsed or certified by TMDB.
 */
class TmdbProvider(
    private val http: ApiHttp,
    private val key: () -> String? = { TmdbKey.value },
    private val baseUrl: String = "https://api.themoviedb.org/3"
) : MetadataProvider {
    override val id = Providers.TMDB
    override val displayName = "TMDB"
    override fun lastResponse() = http.lastResponse
    override fun supports(type: MediaType) = type == MediaType.MOVIE

    private fun auth(): Pair<String?, Map<String, String>> {
        val k = key()?.trim().orEmpty()
        if (k.isEmpty()) throw ProviderException("No TMDB key yet. Add your free key in Settings → Online catalogues to search movies.")
        // A "read access token" is a long JWT; the v3 key is a 32-character hex string.
        return if (k.length > 60) null to mapOf("Authorization" to "Bearer $k") else k to emptyMap()
    }

    private suspend fun call(path: String, params: Map<String, String>): JsonObject {
        val (apiKey, headers) = auth()
        val b = baseUrl.toHttpUrl().newBuilder()
        path.split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        apiKey?.let { b.addQueryParameter("api_key", it) }
        b.addQueryParameter("language", "en-US")
        return lenientJson.parseToJsonElement(http.get(b.build().toString(), headers)) as? JsonObject ?: throw ProviderException("Unexpected TMDB answer")
    }

    private val adult get() = if (ContentFilter.allowAdult) "true" else "false"

    override suspend fun search(query: String, type: MediaType?, page: Int): List<MediaMetadata> {
        if (type != null && type != MediaType.MOVIE) return emptyList()
        val root = call("search/movie", mapOf("query" to query, "page" to page.toString(), "include_adult" to adult))
        return root["results"].arr().orEmpty().mapNotNull { parse(it.obj()) }
    }

    override suspend fun detail(externalId: String): MediaMetadata? {
        val o = try { call("movie/$externalId", mapOf("append_to_response" to "credits")) } catch (e: ProviderException) {
            if (e.message?.contains("404") == true) return null else throw e
        }
        return parse(o)
    }

    /**
     * Page 1 is TMDB's own popular / now-playing list. Higher pages rotate through other film industries so the
     * Discover tunnel mixes Hindi, Telugu, Tamil, Japanese, Korean ... titles instead of only Hollywood.
     */
    override suspend fun browse(kind: BrowseKind, type: MediaType, page: Int): List<MediaMetadata> {
        if (type != MediaType.MOVIE) return emptyList()
        val root = if (page <= 1) {
            call(if (kind == BrowseKind.POPULAR) "movie/popular" else "movie/now_playing", mapOf("page" to "1", "region" to "US"))
        } else {
            val lang = LANGUAGES[(page - 2) % LANGUAGES.size]
            val params = mutableMapOf(
                "with_original_language" to lang, "page" to (1 + (page - 2) / LANGUAGES.size).toString(),
                "include_adult" to adult, "vote_count.gte" to "30"
            )
            if (kind == BrowseKind.RECENT) {
                params["sort_by"] = "primary_release_date.desc"
                params["primary_release_date.lte"] = java.time.LocalDate.now().toString()
            } else params["sort_by"] = "popularity.desc"
            call("discover/movie", params)
        }
        return root["results"].arr().orEmpty().mapNotNull { parse(it.obj()) }
    }

    internal fun parse(o: JsonObject?): MediaMetadata? {
        o ?: return null
        val id = o["id"].str() ?: return null
        val title = o["title"].str() ?: o["original_title"].str() ?: return null
        val original = o["original_title"].str()
        val date = o["release_date"].str()?.takeIf { it.length >= 4 }
        val lang = o["original_language"].str()
        val langName = lang?.let { Locale(it).getDisplayLanguage(Locale.ENGLISH).takeIf { n -> n.isNotBlank() && n != it } }
        val genres = o["genres"].arr()?.mapNotNull { it.obj()["name"].str() }
            ?: o["genre_ids"].arr().orEmpty().mapNotNull { GENRES[it.str()?.toIntOrNull()] }
        val runtime = o["runtime"].str()?.toIntOrNull()?.takeIf { it > 0 }
        val directors = o["credits"].obj()?.get("crew").arr().orEmpty().mapNotNull { it.obj() }
            .filter { it["job"].str() == "Director" }.mapNotNull { it["name"].str() }.distinct()
        val released = o["status"].str()?.let { it == "Released" } ?: (date != null && date <= java.time.LocalDate.now().toString())
        return MediaMetadata(
            provider = Providers.TMDB, externalId = id, mediaType = MediaType.MOVIE, title = title, format = "Movie",
            titleNative = original?.takeIf { it != title },
            alternativeTitles = listOfNotNull(original?.takeIf { it != title }),
            synopsis = o["overview"].str()?.takeIf { it.isNotBlank() },
            coverUrl = o["poster_path"].str()?.let { "https://image.tmdb.org/t/p/w500$it" },
            pubStatus = if (released) PublicationStatus.COMPLETED else PublicationStatus.UPCOMING,
            totalEpisodes = 1, episodeDurationMin = runtime,
            startDate = date, startYear = date?.take(4)?.toIntOrNull(),
            averageScore = o["vote_average"].str()?.toDoubleOrNull()?.takeIf { it > 0 && (o["vote_count"].str()?.toIntOrNull() ?: 1) > 0 }?.let { (it * 10).toInt() },
            genres = genres, tags = listOfNotNull(langName),
            credits = directors.map { Credit(CreditRole.DIRECTOR, it) },
            sourceUrl = "https://www.themoviedb.org/movie/$id"
        )
    }

    companion object {
        /** Industries mixed into the Discover tunnel (TMDB original-language codes). */
        val LANGUAGES = listOf("hi", "te", "ja", "ko", "ta", "ml", "en", "fr", "es", "kn", "zh", "de")
        private val GENRES = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary",
            18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
            9648 to "Mystery", 10749 to "Romance", 878 to "Science Fiction", 10770 to "TV Movie", 53 to "Thriller",
            10752 to "War", 37 to "Western"
        )
    }
}
