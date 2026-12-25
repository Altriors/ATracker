package app.atracker.data.provider

import app.atracker.domain.MediaType
import app.atracker.domain.PublicationStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TmdbProviderTest {
    private val body = """{"page":1,"results":[{"id":1018,"title":"Baahubali: The Beginning","original_title":"బాహుబలి: ద బిగినింగ్","original_language":"te","overview":"An epic.","poster_path":"/p.jpg","release_date":"2015-07-10","genre_ids":[28,12,18],"vote_average":7.5,"vote_count":900,"adult":false}]}"""

    @Test fun parsesAFilmInAnyLanguage() = runBlocking {
        val r = TmdbProvider(Fixtures.http { 200 to body }, key = { "0123456789abcdef0123456789abcdef" }).search("baahubali", null)
        assertEquals(1, r.size)
        val m = r[0]
        assertEquals(MediaType.MOVIE, m.mediaType); assertEquals("1018", m.externalId)
        assertEquals("https://image.tmdb.org/t/p/w500/p.jpg", m.coverUrl)
        assertEquals(2015, m.startYear); assertEquals(1, m.totalEpisodes)
        assertEquals(listOf("Action", "Adventure", "Drama"), m.genres)
        assertTrue(m.tags.contains("Telugu")); assertEquals("బాహుబలి: ద బిగినింగ్", m.titleNative)
        assertEquals(PublicationStatus.COMPLETED, m.pubStatus); assertEquals(75, m.averageScore)
    }

    @Test fun missingKeyFailsLoudlyInsteadOfReturningNothing() = runBlocking {
        try { TmdbProvider(Fixtures.http { 200 to body }, key = { null }).search("x", null); fail("expected an error") }
        catch (e: ProviderException) { assertTrue(e.message!!.contains("TMDB key")) }
    }

    @Test fun v3KeyGoesInTheUrlAndTokenInTheHeader() = runBlocking {
        var url = ""; var auth: String? = null
        TmdbProvider(Fixtures.http { url = it.url.toString(); auth = it.header("Authorization"); 200 to body }, key = { "0123456789abcdef0123456789abcdef" }).search("x", null)
        assertTrue(url.contains("api_key=0123456789abcdef0123456789abcdef")); assertNull(auth)
        val jwt = "eyJ" + "a".repeat(80)
        TmdbProvider(Fixtures.http { url = it.url.toString(); auth = it.header("Authorization"); 200 to body }, key = { jwt }).search("x", null)
        assertEquals("Bearer $jwt", auth); assertTrue(!url.contains("api_key"))
    }

    @Test fun otherTypesAreNotSearchedAndAdultFlagFollowsTheSwitch() = runBlocking {
        val p = TmdbProvider(Fixtures.http { 200 to body }, key = { "k".repeat(32) })
        assertTrue(p.search("x", MediaType.MANGA).isEmpty())
        var url = ""
        ContentFilter.allowAdult = false
        try { TmdbProvider(Fixtures.http { url = it.url.toString(); 200 to body }, key = { "k".repeat(32) }).search("x", MediaType.MOVIE) } finally { ContentFilter.allowAdult = true }
        assertTrue(url.contains("include_adult=false"))
    }

    @Test fun browseRotatesIndustriesOnHigherPages() = runBlocking {
        var url = ""
        TmdbProvider(Fixtures.http { url = it.url.toString(); 200 to body }, key = { "k".repeat(32) }).browse(BrowseKind.POPULAR, MediaType.MOVIE, 2)
        assertTrue(url.contains("discover/movie") && url.contains("with_original_language=hi"))
    }
}
