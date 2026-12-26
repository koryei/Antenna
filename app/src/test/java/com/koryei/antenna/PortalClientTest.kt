package com.koryei.antenna

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.Season
import com.koryei.antenna.settings.PortalSettings
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PortalClientTest {
    private class Seen(val action: String, val request: RecordedRequest)

    private val server = MockWebServer()
    private val seen = CopyOnWriteArrayList<Seen>()
    private val logs = CopyOnWriteArrayList<String>()
    private var tokens = 0
    private val previousSink = AppLog.sink

    /** Returns a response for a data call, or null to use the normal one. */
    private var override: (action: String, bearer: String?) -> MockResponse? = { _, _ -> null }

    @Before
    fun setUp() {
        AppLog.sink = { _, message -> logs.add(message) }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.url.queryParameter("action").orEmpty()
                seen.add(Seen(action, request))
                override(action, request.headers["Authorization"])?.let { return it }
                return when (action) {
                    "handshake" -> json("""{"token":"TOKEN${++tokens}","random":"r4nd0m"}""")
                    "get_profile" -> json("""{"id":1,"status":0}""")
                    "get_genres" -> json("""[{"id":"*","title":"All"},{"id":"7","title":"News"}]""")
                    "get_all_channels" -> json(
                        """{"total_items":2,"data":[
                        {"id":"11","number":"2","name":"Two","tv_genre_id":"7","cmd":"ffmpeg http://localhost/ch/11_"},
                        {"id":12,"number":1,"name":"One","tv_genre_id":7,"cmd":"ffmpeg http://localhost/ch/12_"}]}""",
                    )
                    "create_link" -> json("""{"cmd":"ffmpeg http://cdn.example/live/SECRETPATH?play_token=abc","error":""}""")
                    else -> MockResponse(code = 404)
                }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        AppLog.sink = previousSink
        Redactor.clear()
    }

    private fun json(js: String) = MockResponse(body = """{"js":$js}""")

    private fun client(settings: PortalSettings = settings()) = PortalClient(settings, OkHttpClient()) { 1_000_000L }

    private fun settings() = PortalSettings(
        portalUrl = server.url("/stalker_portal/c/").toString(),
        mac = "00:1A:79:AB:CD:EF",
        timezone = "Europe/London",
        serialNumber = "SERIAL42",
    )

    private fun actions() = seen.map { it.action }

    @Test
    fun channelListTakesNumbersOrTextAndIgnoresEverythingElse() = runBlocking {
        override = { action, _ ->
            if (action != "get_all_channels") {
                null
            } else {
                // A byte order mark, unused nested fields, nulls, and an unexpected shape for one field.
                MockResponse(
                    body = "\uFEFF" + """{"js":{"total_items":"2","data":[null,
                    {"id":5,"number":"9","name":"Nine","tv_genre_id":null,"cmd":"c","logo":[],
                     "cmds":[{"url":"x","priority":0}],"epg":{},"extra":true}]},"text":""}""",
                )
            }
        }
        val channel = client().channels().single()
        assertEquals("5", channel.id)
        assertEquals(9, channel.number)
        assertEquals("Nine", channel.name)
        assertEquals("", channel.genreId)
        assertEquals("", channel.logo)
    }

    @Test
    fun expiredTokenOnTheChannelListSignsInAgainOnce() = runBlocking {
        var refused = false
        override = { action, _ ->
            if (action == "get_all_channels" && !refused) {
                refused = true
                MockResponse(body = "Authorization failed.")
            } else {
                null
            }
        }
        assertEquals(2, client().channels().size)
        assertEquals(2, seen.count { it.action == "handshake" })
    }

    @Test
    fun `blank lines before a long channel list do not spoil it`() = runBlocking {
        // Long enough that it cannot be mistaken for an error reply and read whole.
        val channels = (1..200).joinToString(",") { """{"id":"$it","number":"$it","name":"Channel $it","cmd":"c"}""" }
        override = { action, _ ->
            if (action == "get_all_channels") {
                MockResponse(body = "\r\n\r\n \uFEFF\n{\"js\":{\"data\":[$channels]}}")
            } else {
                null
            }
        }
        assertEquals(200, client().channels().size)
    }

    @Test
    fun `an expired token reported inside the reply signs in again`() = runBlocking {
        for (reply in listOf("false", "\"Authorization failed.\"")) {
            for (action in listOf("create_link", "get_all_channels", "get_genres")) {
                var refused = false
                override = { asked, _ ->
                    if (asked == action && !refused) {
                        refused = true
                        json(reply)
                    } else {
                        null
                    }
                }
                seen.clear()
                val client = client()
                when (action) {
                    "create_link" -> client.createLink("x")
                    "get_all_channels" -> client.channels()
                    else -> client.categories(Kind.LIVE)
                }
                assertEquals("$action $reply", 2, actions().count { it == "handshake" })
            }
        }
    }

    @Test
    fun `a channel without a guide does not sign in again`() = runBlocking {
        override = { action, _ -> if (action == "get_short_epg") json("false") else null }
        assertTrue(client().shortEpg("3").isEmpty())
        assertEquals(1, actions().count { it == "handshake" })
    }

    @Test
    fun `signs in once and reads genres and channels`() = runBlocking {
        val client = client()
        client.connect()
        assertEquals("News", client.categories(Kind.LIVE)[1].title)
        assertEquals(listOf("One", "Two"), client.channels().map { it.name })
        assertEquals(listOf("handshake", "get_profile", "get_genres", "get_all_channels"), actions())
    }

    @Test
    fun `sends the configured identity`() = runBlocking {
        client().connect()
        val (handshake, profile) = seen.map { it.request }
        assertEquals("/stalker_portal/server/load.php", handshake.url.encodedPath)
        assertEquals("stb", handshake.url.queryParameter("type"))
        assertEquals("1-xml", handshake.url.queryParameter("JsHttpRequest"))
        assertEquals(null, handshake.headers["Authorization"])
        assertEquals("Bearer TOKEN1", profile.headers["Authorization"])
        assertEquals("Model: MAG250; Link: WiFi", profile.headers["X-User-Agent"])
        assertEquals("mac=00%3A1A%3A79%3AAB%3ACD%3AEF; stb_lang=en; timezone=Europe%2FLondon", profile.headers["Cookie"])
        assertEquals("MAG250", profile.url.queryParameter("stb_type"))
        assertEquals("SERIAL42", profile.url.queryParameter("sn"))
        assertEquals("", profile.url.queryParameter("device_id"))
        assertEquals("1000", profile.url.queryParameter("timestamp"))
        assertTrue(profile.url.queryParameter("ver")!!.contains("PORTAL version: 5.3.0; API"))
    }

    @Test
    fun `an expired token is renewed and the call retried once`() = runBlocking {
        override = { action, bearer ->
            if (action == "get_genres" && bearer == "Bearer TOKEN1") MockResponse(body = "Authorization failed.") else null
        }
        val client = client()
        client.connect()
        assertEquals(2, client.categories(Kind.LIVE).size)
        assertEquals(
            listOf("handshake", "get_profile", "get_genres", "handshake", "get_profile", "get_genres"),
            actions(),
        )
        assertEquals("Bearer TOKEN2", seen.last().request.headers["Authorization"])
    }

    @Test
    fun `HTTP 401 is treated as an expired token`() = runBlocking {
        override = { action, bearer ->
            if (action == "create_link" && bearer == "Bearer TOKEN1") MockResponse(code = 401) else null
        }
        val client = client()
        client.connect()
        client.createLink("ffmpeg http://localhost/ch/11_")
        assertEquals(2, actions().count { it == "create_link" })
        assertEquals(2, actions().count { it == "handshake" })
    }

    @Test
    fun `a second rejection is reported and not retried again`() {
        override = { action, _ ->
            if (action == "get_genres") MockResponse(body = "Authorization failed.") else null
        }
        val error = assertThrows(PortalException::class.java) { runBlocking { client().categories(Kind.LIVE) } }
        assertEquals("get_genres", error.action)
        assertEquals(2, actions().count { it == "get_genres" })
        assertEquals(2, actions().count { it == "handshake" })
    }

    @Test
    fun `calls that expire together share one new token`() = runBlocking {
        override = { action, bearer ->
            if (action.startsWith("get_") && action != "get_profile" && bearer == "Bearer TOKEN1") {
                MockResponse(code = 403)
            } else {
                null
            }
        }
        val client = client()
        client.connect()
        listOf(async { client.categories(Kind.LIVE) }, async { client.channels() }).awaitAll()
        assertEquals(2, actions().count { it == "handshake" })
    }

    @Test
    fun `create_link is called once, strips the prefix and logs no secrets`() = runBlocking {
        val client = client()
        client.connect()
        val url = client.createLink("ffmpeg http://localhost/ch/11_")
        assertEquals("http://cdn.example/live/SECRETPATH?play_token=abc", url)
        assertEquals(1, actions().count { it == "create_link" })
        val request = seen.last().request.url
        assertEquals("itv", request.queryParameter("type"))
        assertEquals("ffmpeg http://localhost/ch/11_", request.queryParameter("cmd"))

        val everything = logs.joinToString("\n")
        assertTrue(everything, everything.contains("action=create_link http=200"))
        for (secret in listOf("TOKEN1", "AB:CD:EF", "SERIAL42", "SECRETPATH", "r4nd0m")) {
            assertFalse("$secret logged:\n$everything", everything.contains(secret))
        }
    }

    @Test
    fun `neither the portal nor the stream server is named in logs or errors`() {
        val portal = "secret-portal.invalid"
        val failed = assertThrows(PortalException::class.java) {
            runBlocking { client(settings().copy(portalUrl = "http://$portal/c/")).connect() }
        }
        val line = runBlocking {
            override = { action, _ ->
                if (action == "create_link") json("""{"cmd":"http://secret-cdn.example/1.ts"}""") else null
            }
            client().createLink("x")
            // What a player or socket error would say, with no URL around the names.
            AppLog.e("playback error", java.io.IOException("secret-cdn.example closed, box 001A79ABCDEF"))
            logs.last()
        }

        val everything = logs.joinToString("\n") + failed.message
        for (secret in listOf("secret-portal", "secret-cdn", "001A79ABCDEF")) {
            assertFalse("$secret in:\n$everything", everything.contains(secret, ignoreCase = true))
        }
        assertTrue(line, line.startsWith("playback error <- IOException"))
    }

    @Test
    fun `an error page is logged without the names on it`() {
        override = { action, _ ->
            if (action == "handshake") MockResponse(body = "<html>Blocked by billing.reseller.example</html>") else null
        }
        assertThrows(PortalException::class.java) { runBlocking { client().connect() } }
        val everything = logs.joinToString("\n")
        assertTrue(everything, everything.contains("Blocked by"))
        assertFalse(everything, everything.contains("reseller"))
    }

    @Test
    fun `an unknown player word is an error, not an address`() {
        override = { action, _ ->
            if (action == "create_link") json("""{"cmd":"newplayer http://h.example/1.ts"}""") else null
        }
        val error = assertThrows(PortalException::class.java) { runBlocking { client().createLink("x") } }
        assertEquals("create_link failed: unsupported command \"newplayer\"", error.message)
    }

    @Test
    fun `portal errors are reported with the action name`() {
        override = { action, _ -> if (action == "create_link") json("""{"cmd":"","error":"limit"}""") else null }
        val error = assertThrows(PortalException::class.java) { runBlocking { client().createLink("x") } }
        assertEquals("create_link failed: limit", error.message)

        override = { action, _ -> if (action == "handshake") MockResponse(code = 404) else null }
        val missing = assertThrows(PortalException::class.java) { runBlocking { client().connect() } }
        assertEquals("handshake failed: HTTP 404", missing.message)

        override = { action, _ ->
            if (action == "handshake") MockResponse(body = "<html>not here</html>") else null
        }
        val html = assertThrows(PortalException::class.java) { runBlocking { client().connect() } }
        assertEquals("handshake failed: The portal did not return JSON", html.message)
    }

    @Test
    fun `repeated and missing IDs are dropped, since a screen cannot show two alike`() = runBlocking {
        val items = """[{"id":"1","name":"A","title":"A"},{"id":"1","name":"B","title":"B"},{"id":"","name":"--- SPORTS ---","title":"-"}]"""
        override = { action, _ ->
            when (action) {
                "get_all_channels" -> json("""{"data":$items}""")
                "get_genres" -> json(items)
                "get_ordered_list" -> json("""{"total_items":3,"data":$items}""")
                else -> null
            }
        }
        val client = client()
        assertEquals(listOf("A"), client.channels().map { it.name })
        assertEquals(listOf("A"), client.categories(Kind.LIVE).map { it.title })
        assertEquals(listOf("A"), client.titles(Kind.MOVIE, "*", 1).items.map { it.name })
        val seasons = client.seasons("8")
        assertEquals(listOf("A"), seasons.map { it.name })
        assertEquals(listOf("A"), client.episodes("8", seasons.single()).map { it.name })
        val numbered = Season("s", "S", "c", listOf(2, 1, 2))
        assertEquals(listOf("1", "2"), client.episodes("8", numbered).map { it.series })
    }

    @Test
    fun `movie lists are paged`() = runBlocking {
        override = { action, _ ->
            if (action != "get_ordered_list") null
            else json(
                """{"total_items":"30","max_page_items":14,"data":[{"id":5,"name":"Film","year":"2021-03-01",
                "screenshot_uri":"/stalker_portal/screenshots/1/5.jpg","time":"95","rating_imdb":"0","cmd":"/media/file_5.mpg"}]}""",
            )
        }
        val page = client().titles(Kind.MOVIE, "9", page = 2)
        val request = seen.last().request.url
        assertEquals("vod", request.queryParameter("type"))
        assertEquals("2", request.queryParameter("p"))
        assertEquals("9", request.queryParameter("category"))
        assertEquals(30, page.total)
        assertTrue(page.hasMore)
        val film = page.items.single()
        assertEquals("2021", film.year)
        assertEquals("", film.rating)
        assertEquals(95, film.minutes)
        assertEquals(server.url("/stalker_portal/screenshots/1/5.jpg").toString(), film.poster)
    }

    @Test
    fun `episodes come from the season and are linked through vod`() = runBlocking {
        override = { action, _ ->
            if (action != "get_ordered_list") null
            else json("""{"data":[{"id":"8:2","name":"Season 2","series":[2,1],"cmd":"c2VyaWVz"},{"id":"8:1","name":"Season 1","series":[1],"cmd":"b25l"}]}""")
        }
        val client = client()
        val seasons = client.seasons("8")
        assertEquals(listOf("Season 1", "Season 2"), seasons.map { it.name })
        val episode = client.episodes("8", seasons[1])[1]
        assertEquals("2", episode.series)

        client.createLink(episode.cmd, Kind.SERIES, episode.series)
        val request = seen.last().request.url
        assertEquals("vod", request.queryParameter("type"))
        assertEquals(listOf("2"), request.queryParameterValues("series"))
        assertEquals("c2VyaWVz", request.queryParameter("cmd"))
    }

    @Test
    fun `zero timestamps give way to the times in words`() = runBlocking {
        override = { action, _ ->
            if (action != "get_short_epg") null
            else json("""[{"name":"Show","start_timestamp":0,"stop_timestamp":"0","time":"2026-01-01 11:00:00","time_to":"2026-01-01 12:00:00"}]""")
        }
        assertEquals(1_767_265_200L, client().shortEpg("3").single().start)
    }

    @Test
    fun `long shows are read past the first page, with or without a total`() = runBlocking {
        for (total in listOf(""","total_items":5""", "")) {
            seen.clear()
            override = { action, _ ->
                if (action != "get_ordered_list") {
                    null
                } else {
                    val page = seen.last().request.url.queryParameter("p")!!.toInt()
                    val ids = (1..5).chunked(2).getOrElse(page - 1) { emptyList() }
                    json("""{"max_page_items":2$total,"data":[${ids.joinToString { """{"id":"$it","name":"Season $it (2020)"}""" }}]}""")
                }
            }
            val client = client()
            val seasons = client.seasons("8")
            assertEquals(total, listOf("1", "2", "3", "4", "5"), seasons.map { it.id })
            assertEquals(total, 5, client.episodes("8", seasons.first()).size)
            // Three pages each: the short third one ends it without asking for a fourth.
            assertEquals(total, 6, actions().count { it == "get_ordered_list" })
        }
    }

    @Test
    fun `a portal that repeats its first page is not asked for it again and again`() = runBlocking {
        override = { action, _ -> if (action == "get_ordered_list") json("""{"data":[{"id":"1","name":"S1"}]}""") else null }
        assertEquals(1, client().seasons("8").size)
        assertEquals(2, actions().count { it == "get_ordered_list" })
    }

    @Test
    fun `seasons are ordered by their own number, not every digit in the name`() = runBlocking {
        override = { action, _ ->
            if (action != "get_ordered_list") null
            else json("""{"data":[{"id":"b","name":"Season 10 (1999)"},{"id":"a","name":"Season 2 (2021)"}],"total_items":2}""")
        }
        assertEquals(listOf("a", "b"), client().seasons("8").map { it.id })
    }

    @Test
    fun `a reply too large to hold is refused`() {
        override = { action, _ -> if (action == "handshake") MockResponse(body = "x".repeat(9 * 1024 * 1024)) else null }
        val error = assertThrows(PortalException::class.java) { runBlocking { client().connect() } }
        assertEquals("handshake failed: The reply is too large", error.message)
    }

    @Test
    fun `a blocked account is reported even when only msg says why`() {
        override = { action, _ -> if (action == "get_profile") json("""{"status":1,"msg":"Subscription ended","block_msg":""}""") else null }
        val error = assertThrows(PortalException::class.java) { runBlocking { client().connect() } }
        assertEquals("get_profile failed: Subscription ended", error.message)

        // A status with nothing said is left alone: not every portal uses the field this way.
        override = { action, _ -> if (action == "get_profile") json("""{"status":1}""") else null }
        runBlocking { client().connect() }
    }

    @Test
    fun `a bare poster path is found under the portal, not beside its script`() = runBlocking {
        override = { action, _ ->
            if (action != "get_ordered_list") null
            else json("""{"data":[{"id":"1","name":"Film","screenshot_uri":"screenshots/1.jpg"}]}""")
        }
        val poster = client().titles(Kind.MOVIE, "*", 1).items.single().poster
        assertEquals(server.url("/stalker_portal/screenshots/1.jpg").toString(), poster)
    }

    @Test
    fun `reads the short guide with either kind of time`() = runBlocking {
        override = { action, _ ->
            if (action != "get_short_epg") null
            else json(
                """[{"name":"Later","time":"2026-01-01 11:00:00","time_to":"2026-01-01 12:00:00"},
                {"name":"First","start_timestamp":"100","stop_timestamp":200}]""",
            )
        }
        val guide = client().shortEpg("3")
        assertEquals(listOf("First", "Later"), guide.map { it.title })
        assertEquals(1_767_265_200L, guide[1].start)
    }
}
