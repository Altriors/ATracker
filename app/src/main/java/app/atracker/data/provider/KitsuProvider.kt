package app.atracker.data.provider

import app.atracker.domain.MediaMetadata
import app.atracker.domain.MediaType
import app.atracker.domain.Providers
import app.atracker.domain.PublicationStatus
import app.atracker.domain.SourceRef
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Kitsu public API (no key). Used for novels (it lists Chinese/Korean/Japanese web and light
 * novels with chapter counts), and as a second source for manga, manhwa and manhua.
 * Anime is left to AniList. Kitsu has one "novel" subtype and no country field, so the
 * light-novel / web-novel split uses the original-language title keys Kitsu returns:
 * ja_jp means light novel; ko_kr or zh_cn means web novel; otherwise the category requested.
 */
class KitsuProvider(
    private val http: ApiHttp,
    private val baseUrl: String = "https://kitsu.io/api/edge"
) : MetadataProvider {
    override val id = Providers.KITSU
    override fun lastResponse(): String = http.lastResponse
    override val displayName = "Kitsu"

    /** Anime is included as a second source in case AniList is unreachable or blocked on the user's network. */
    override fun supports(type: MediaType) = type != MediaType.MOVIE

    private fun subtypeFor(type: MediaType?): String? = when (type) {
        MediaType.MANGA -> "manga"
        MediaType.MANHWA -> "manhwa"
        MediaType.MANHUA -> "manhua"
        MediaType.LIGHT_NOVEL, MediaType.WEB_NOVEL -> "novel"
        else -> null
    }

    override suspend fun search(query: String, type: MediaType?, page: Int): List<MediaMetadata> {
        if (query.isBlank()) return emptyList()
        if (type == MediaType.ANIME) return searchAnime(query, page)
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegment("manga")
            .addQueryParameter("filter[text]", query.trim())
            .addQueryParameter("page[limit]", "20")
            .addQueryParameter("page[offset]", ((page - 1) * 20).toString())
            .also { b -> subtypeFor(type)?.let { b.addQueryParameter("filter[subtype]", it) } }
            .build().toString()
        val manga = parseList(http.get(url), type)
        return if (type == null) manga + searchAnime(query, page) else manga
    }

    /**
     * Resolves MyAnimeList ids to Kitsu titles (with covers) in batches of 20, using Kitsu's own id mappings.
     * Ids Kitsu does not map are simply absent from the result.
     */
    suspend fun lookupByMalIds(malIds: List<Int>, anime: Boolean): List<MediaMetadata> {
        val kind = if (anime) "anime" else "manga"
        val out = ArrayList<MediaMetadata>()
        for (chunk in malIds.distinct().chunked(20)) {
            val url = baseUrl.toHttpUrl().newBuilder().addPathSegment("mappings")
                .addQueryParameter("filter[externalSite]", "myanimelist/$kind")
                .addQueryParameter("filter[externalId]", chunk.joinToString(","))
                .addQueryParameter("include", "item").addQueryParameter("page[limit]", "20").build().toString()
            val root = lenientJson.parseToJsonElement(http.get(url))
            val items = root["included"].arr().orEmpty().mapNotNull { it.obj() }.associateBy { it["id"].str() }
            for (m in root["data"].arr().orEmpty()) {
                val malId = m["attributes"]["externalId"].str() ?: continue
                val itemId = m["relationships"]["item"]["data"]["id"].str() ?: continue
                val item = items[itemId] ?: continue
                val meta = (if (anime) parseAnime(item) else parse(item, null)) ?: continue
                out += meta.copy(crossRefs = meta.crossRefs + SourceRef(Providers.MAL, "$kind:$malId"))
            }
        }
        return out
    }

    private suspend fun searchAnime(query: String, page: Int): List<MediaMetadata> {
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegment("anime")
            .addQueryParameter("filter[text]", query.trim())
            .addQueryParameter("page[limit]", "20")
            .addQueryParameter("page[offset]", ((page - 1) * 20).toString())
            .build().toString()
        val data = lenientJson.parseToJsonElement(http.get(url))["data"].arr() ?: throw ProviderException("Kitsu returned no result list")
        return data.mapNotNull { it.obj()?.let(::parseAnime) }
    }

    internal fun parseAnime(m: JsonObject): MediaMetadata? {
        val kitsuId = m["id"].str() ?: return null
        val a = m["attributes"].obj() ?: return null
        val titles = a["titles"].obj()
        val title = titles?.get("en").str() ?: a["canonicalTitle"].str() ?: titles?.get("en_jp").str() ?: return null
        val status = when (a["status"].str()) {
            "current" -> PublicationStatus.ONGOING
            "finished" -> PublicationStatus.COMPLETED
            "upcoming", "unreleased", "tba" -> PublicationStatus.UPCOMING
            else -> PublicationStatus.UNKNOWN
        }
        val start = a["startDate"].str()
        val alt = listOfNotNull(titles?.get("en_jp").str(), a["canonicalTitle"].str(), titles?.get("ja_jp").str()).filter { it != title }.distinct()
        return MediaMetadata(
            provider = Providers.KITSU, externalId = "anime:$kitsuId", mediaType = MediaType.ANIME, title = title,
            format = a["subtype"].str()?.uppercase(), titleNative = titles?.get("ja_jp").str(), alternativeTitles = alt,
            synopsis = cleanText(a["synopsis"].str()), coverUrl = a["posterImage"]["large"].str() ?: a["posterImage"]["original"].str(),
            pubStatus = status, totalEpisodes = a["episodeCount"].int()?.takeIf { it > 0 },
            startDate = start, endDate = a["endDate"].str(), startYear = start?.take(4)?.toIntOrNull(),
            averageScore = a["averageRating"].str()?.toDoubleOrNull()?.toInt(), sourceUrl = "https://kitsu.io/anime/$kitsuId"
        )
    }

    override suspend fun detail(externalId: String): MediaMetadata? {
        val isAnime = externalId.startsWith("anime:")
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegment(if (isAnime) "anime" else "manga").addPathSegment(externalId.removePrefix("anime:")).build().toString()
        val data = lenientJson.parseToJsonElement(http.get(url))["data"].obj() ?: return null
        return if (isAnime) parseAnime(data) else parse(data, null)
    }

    override suspend fun browse(kind: BrowseKind, type: MediaType, page: Int): List<MediaMetadata> {
        if (type == MediaType.ANIME) return emptyList() // AniList handles anime browse; Kitsu is only a search fallback
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegment("manga")
            .addQueryParameter("page[limit]", "20")
            .addQueryParameter("page[offset]", ((page - 1) * 20).toString())
            .addQueryParameter("sort", if (kind == BrowseKind.POPULAR) "popularityRank" else "-startDate")
            .also { b -> subtypeFor(type)?.let { b.addQueryParameter("filter[subtype]", it) } }
            .build().toString()
        return parseList(http.get(url), type)
    }

    private fun parseList(body: String, requested: MediaType?): List<MediaMetadata> {
        val data = lenientJson.parseToJsonElement(body)["data"].arr()
            ?: throw ProviderException("Kitsu returned no result list")
        return data.mapNotNull { it.obj()?.let { o -> parse(o, requested) } }
            .filter { requested == null || it.mediaType == requested }
    }

    internal fun parse(m: JsonObject, requested: MediaType?): MediaMetadata? {
        val kitsuId = m["id"].str() ?: return null
        val a = m["attributes"].obj() ?: return null
        val titles = a["titles"].obj()
        val title = titles?.get("en").str() ?: a["canonicalTitle"].str() ?: titles?.get("en_jp").str() ?: return null
        val subtype = a["subtype"].str()
        val type = when (subtype) {
            "manhwa" -> MediaType.MANHWA
            "manhua" -> MediaType.MANHUA
            "novel" -> when {
                titles?.get("ja_jp").str() != null -> MediaType.LIGHT_NOVEL
                titles?.get("ko_kr").str() != null || titles?.get("zh_cn").str() != null -> MediaType.WEB_NOVEL
                requested == MediaType.LIGHT_NOVEL -> MediaType.LIGHT_NOVEL
                else -> MediaType.WEB_NOVEL
            }
            "manga", "oneshot" -> MediaType.MANGA
            // doujin, oel and anything unknown are not tracked categories
            else -> return null
        }
        val status = when (a["status"].str()) {
            "current" -> PublicationStatus.ONGOING
            "finished" -> PublicationStatus.COMPLETED
            "upcoming", "unreleased", "tba" -> PublicationStatus.UPCOMING
            else -> PublicationStatus.UNKNOWN
        }
        val start = a["startDate"].str()
        val native = titles?.get("ja_jp").str() ?: titles?.get("ko_kr").str() ?: titles?.get("zh_cn").str()
        val alt = (listOfNotNull(titles?.get("en_jp").str(), a["canonicalTitle"].str(), native) +
            a["abbreviatedTitles"].arr().orEmpty().mapNotNull { it.str() }).filter { it != title }.distinct()
        val rating = a["averageRating"].str()?.toDoubleOrNull()?.toInt()
        // A zero count means "unknown" on Kitsu, never "no chapters".
        return MediaMetadata(
            provider = Providers.KITSU,
            externalId = kitsuId,
            mediaType = type,
            title = title,
            format = subtype?.uppercase(),
            titleNative = native,
            alternativeTitles = alt,
            synopsis = cleanText(a["synopsis"].str()),
            coverUrl = a["posterImage"]["large"].str() ?: a["posterImage"]["original"].str(),
            pubStatus = status,
            totalChapters = a["chapterCount"].int()?.takeIf { it > 0 },
            totalVolumes = a["volumeCount"].int()?.takeIf { it > 0 },
            startDate = start,
            endDate = a["endDate"].str(),
            startYear = start?.take(4)?.toIntOrNull(),
            averageScore = rating,
            sourceUrl = "https://kitsu.io/manga/$kitsuId"
        )
    }
}
