package com.koryei.antenna.screens

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer

/**
 * A portal that exists only while a screenshot is taken. Every channel, film and programme in it is
 * made up, and it listens on this machine alone, so no picture can contain anyone's real portal.
 */
class InventedPortal : AutoCloseable {
    private class Film(val slug: String, val name: String, val year: Int, val genre: String, val minutes: Int, val rating: String, val about: String)

    private val server = MockWebServer()
    private val genres = listOf("1" to "News", "2" to "Film & Drama", "3" to "Sport", "4" to "Kids & Family", "5" to "Documentary", "6" to "Music & Food")

    /** Name, picture, category. */
    private val channels = listOf(
        Triple("Harbour One", "harbour-one", "2"), Triple("Meridian News", "meridian-news", "1"),
        Triple("Lumen Cinema", "lumen-cinema", "2"), Triple("Fjord Sport", "fjord-sport", "3"),
        Triple("Atlas Nature", "atlas-nature", "5"), Triple("Kite", "kite-kids", "4"),
        Triple("Parallel Drama", "parallel-drama", "2"), Triple("Civic 24", "civic-24", "1"),
        Triple("Velo Racing", "velo-racing", "3"), Triple("Orchard Food", "orchard-food", "6"),
        Triple("Polar Documentary", "polar-docs", "5"), Triple("Static Music", "static-music", "6"),
        Triple("Ember Classics", "ember-classics", "2"), Triple("Northline Weather", "northline-weather", "1"),
        // No picture, as many real lists have, so the stand-in is seen too.
        Triple("Tidewater Regional", "", "1"), Triple("Paperboat Junior", "", "4"),
    )

    private val movies = listOf(
        Film("night-ferry", "Night Ferry to Orsa", 2024, "Mystery, Drama", 112, "7.8", "The last boat of the season leaves with eleven passengers and arrives with twelve. A retired harbour pilot has until dawn to work out who should not be aboard."),
        Film("low-orbit", "Low Orbit", 2025, "Science fiction", 127, "8.1", "Two engineers share a failing station and ninety minutes of air between every sunrise."),
        Film("salt-road", "The Salt Road", 2023, "Adventure", 118, "7.4", "A cartographer walks four hundred miles across a dry sea to correct a single line on a map."),
        Film("glasshouse", "Glasshouse", 2022, "Thriller", 104, "7.1", "A botanist inherits a greenhouse that has been kept warm for thirty years by someone nobody has met."),
        Film("ninety-north", "Ninety North", 2024, "Documentary", 96, "8.4", "One winter with the crew who keep the most northern weather station running."),
        Film("copper-sky", "Copper Sky", 2021, "Western", 131, "7.0", "A smelting town votes on whether to put out the fire that built it."),
        Film("tin-comet", "Tin Comet", 2025, "Family, Animation", 89, "7.7", "A girl and her brother build a comet out of scrap, and then it leaves without them."),
        Film("quiet-voltage", "A Quiet Voltage", 2023, "Drama", 109, "7.3", "The night shift at a substation hears the same voice on the line every evening at 3:14."),
        Film("last-orchard", "The Last Orchard", 2020, "Drama", 101, "7.6", "Three sisters, one harvest, and an offer that expires on Sunday."),
    )

    private val shows = listOf(
        Film("meridian-line", "Meridian Line", 2025, "Crime, Drama", 52, "8.6", "A tram driver on the overnight line keeps finding the same umbrella. The city would prefer she stopped asking whose it is."),
        Film("the-kiln", "The Kiln", 2024, "Period drama", 58, "8.2", "A pottery town between two wars, and the family that never lets the fire go out."),
        Film("relay", "Relay", 2023, "Thriller", 47, "7.9", "Six radio amateurs pick up a broadcast that has not been made yet."),
        Film("fieldnotes", "Fieldnotes", 2024, "Documentary", 44, "8.5", "One field, one year, and everything that lives in it."),
        Film("blackwater-pier", "Blackwater Pier", 2022, "Mystery", 50, "7.5", "The tide goes out further than it should. Something has been waiting for it."),
    )

    private val programmes = listOf(
        "Morning Tide", "The Long Table", "Coastwatch", "Half Past Nowhere", "Second Helping", "The Understudy",
        "City Limits", "Weather for the Weekend", "Tall Ships", "The Quiet Hour", "Extra Time", "Night Desk",
    )

    @Volatile var refuse = false

    /** While set, lists of films and shows wait for it to open. */
    @Volatile var holdLists: CountDownLatch? = null

    /** When something was last asked for, on the [System.nanoTime] clock. */
    @Volatile var lastAsked = 0L
        private set

    val root: String get() = server.url("/").toString()
    val url: String get() = server.url("/c/").toString()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answer(request)
        }
        server.start()
    }

    private fun quoted(text: String) = "\"" + text.replace("\"", "\\\"") + "\""

    private fun json(js: String) = MockResponse(body = """{"js":$js}""")

    private fun picture(path: String): MockResponse {
        val file = File("src/test/resources/art/$path")
        return if (file.isFile) MockResponse.Builder().body(Buffer().write(file.readBytes())).build() else MockResponse(code = 404)
    }

    private fun answer(request: RecordedRequest): MockResponse {
        lastAsked = System.nanoTime()
        val path = request.url.encodedPath
        if ("/art/" in path) return picture(path.substringAfter("/art/"))
        if (refuse) return json("""{"error":"Authorization failed."}""")
        val series = request.url.queryParameter("type") == "series"
        return when (request.url.queryParameter("action")) {
            "handshake" -> json("""{"token":"INVENTED","random":"0"}""")
            "get_profile" -> json("""{"id":1,"status":0}""")
            "get_genres" -> json(categories(genres))
            "get_categories" -> json(
                categories(if (series) listOf("1" to "Drama", "2" to "Factual") else listOf("1" to "Drama", "2" to "Adventure")),
            )
            "get_all_channels" -> json("""{"data":[${channels.withIndex().joinToString { (index, it) -> channel(index, it) }}]}""")
            "get_short_epg" -> json(guide(request.url.queryParameter("ch_id").orEmpty().toInt()))
            "get_ordered_list" -> {
                holdLists?.await(20, TimeUnit.SECONDS)
                json(list(request, if (series) shows else movies))
            }
            else -> json("""{"error":"nothing plays in a screenshot"}""")
        }
    }

    private fun categories(all: List<Pair<String, String>>) =
        (listOf("*" to "All") + all).joinToString(prefix = "[", postfix = "]") { (id, title) -> """{"id":"$id","title":${quoted(title)}}""" }

    private fun channel(index: Int, it: Triple<String, String, String>): String {
        val logo = if (it.second.isEmpty()) "" else "/art/logos/${it.second}.png"
        return """{"id":"${index + 1}","number":"${index + 1}","name":${quoted(it.first)},"tv_genre_id":"${it.third}","cmd":"c${index + 1}","logo":"$logo"}"""
    }

    /** Programmes of uneven length around the present, different on each channel. */
    private fun guide(id: Int): String {
        val lengths = listOf(30, 60, 45, 30, 90, 60, 30)
        var at = System.currentTimeMillis() / 1000 / 1800 * 1800 - 1800
        return (0 until 14).joinToString(prefix = "[", postfix = "]") { n ->
            val from = at
            at += lengths[(n + id) % lengths.size] * 60L
            val name = programmes[(id * 5 + n) % programmes.size]
            """{"start_timestamp":$from,"stop_timestamp":$at,"name":${quoted(name)},"descr":"Tonight, a long walk home, an unexpected guest and the best view on the coast."}"""
        }
    }

    private fun list(request: RecordedRequest, all: List<Film>): String {
        fun asked(name: String) = request.url.queryParameter(name).orEmpty().ifEmpty { "0" }
        if (asked("movie_id") != "0") {
            val rows = if (asked("season_id") == "0") {
                (1..3).map { """{"id":"s$it","name":"Season $it","cmd":""}""" }
            } else {
                listOf("The Umbrella", "Last Tram", "Points Failure", "Terminus", "A Change at Orsa Street", "Lost Property")
                    .mapIndexed { index, name -> """{"id":"e${index + 1}","name":"${index + 1}. $name","cmd":"x"}""" }
            }
            return """{"total_items":${rows.size},"max_page_items":14,"data":[${rows.joinToString()}]}"""
        }
        val search = request.url.queryParameter("search")
        val turn = asked("category").toIntOrNull() ?: 0
        val shown = (all.drop(turn * 2) + all.take(turn * 2)).filter { search == null || it.name.contains(search, ignoreCase = true) }
        val rows = shown.joinToString {
            """{"id":"${it.slug}","name":${quoted(it.name)},"description":${quoted(it.about)},"year":"${it.year}","genres_str":${quoted(it.genre)},""" +
                """"time":${it.minutes},"rating_imdb":"${it.rating}","screenshot_uri":"/art/posters/${it.slug}.jpg","cmd":"x"}"""
        }
        return """{"total_items":${shown.size},"max_page_items":14,"data":[$rows]}"""
    }

    override fun close() = server.close()
}
