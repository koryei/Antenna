package com.koryei.antenna

import android.os.Looper
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.Title
import com.koryei.antenna.screens.PretendKeystore
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.ui.AppViewModel
import com.koryei.antenna.ui.Connection
import com.koryei.antenna.ui.Playable
import com.koryei.antenna.ui.Route
import com.koryei.antenna.ui.UpdateState
import com.koryei.antenna.ui.videoKey
import java.util.concurrent.CopyOnWriteArrayList
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The app's own logic against an invented portal. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppViewModelTest {
    private val server = MockWebServer()
    private val actions = CopyOnWriteArrayList<String>()
    private val previousSink = AppLog.sink
    @Volatile private var listsFail = false
    @Volatile private var channelsFail = false
    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        AppLog.sink = { _, _ -> }
        PretendKeystore.install()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.url.queryParameter("action").orEmpty()
                actions.add(action)
                val js = when (action) {
                    "handshake" -> """{"token":"T"}"""
                    "get_profile" -> """{"status":0}"""
                    "get_genres", "get_categories" -> "[]"
                    "get_all_channels" -> if (channelsFail) return MockResponse(code = 502) else """{"data":[]}"""
                    "get_ordered_list" -> when {
                        listsFail -> return MockResponse(code = 500)
                        request.url.queryParameter("type") != "series" -> """{"data":[],"total_items":0}"""
                        request.url.queryParameter("season_id") == "0" -> """{"data":[{"id":"8:1","name":"Season 1"}]}"""
                        else -> """{"data":[{"id":"b","name":"Episode 2"},{"id":"a","name":"Episode 1"}]}"""
                    }
                    "create_link" -> return MockResponse(code = 502)
                    else -> return MockResponse(code = 404)
                }
                return MockResponse(body = """{"js":$js}""")
            }
        }
        server.start()
        viewModel = AppViewModel(RuntimeEnvironment.getApplication() as AntennaApp)
        waitUntil { viewModel.state.value.ready }
        viewModel.saveSettings {
            PortalSettings(portalUrl = server.url("/c/").toString(), mac = "00:1A:79:00:00:00")
        }
        viewModel.connect()
        waitUntil { viewModel.state.value.connection == Connection.Online }
    }

    @After
    fun tearDown() {
        viewModel.stopPlayback()
        viewModel.stream.release()
        server.close()
        AppLog.sink = previousSink
        Redactor.clear()
    }

    private fun waitUntil(done: () -> Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(10)
        }
        throw AssertionError("timed out; requests: $actions, state: ${viewModel.state.value.status}")
    }

    @Test
    fun aRowThatFailedWhileSigningInIsAskedForAgainOnceOnline() {
        val key = viewModel.shelfKey(Kind.MOVIE, "1")
        // The channel list fails once, so signing in is tried again two seconds later.
        channelsFail = true
        listsFail = true
        viewModel.reloadChannels()
        viewModel.loadShelf(Kind.MOVIE, "1")
        waitUntil { viewModel.shelves.value[key]?.error != null }
        channelsFail = false
        waitUntil { viewModel.state.value.connection == Connection.Online }

        assertEquals(null, viewModel.shelves.value[key])
    }

    @Test
    fun episodesAreListedInTheOrderTheyPlay() {
        viewModel.open(Route.Details(Title(id = "8", kind = Kind.SERIES, name = "Show")))
        waitUntil { viewModel.series.value.episodes != null }
        assertEquals(listOf("a", "b"), viewModel.series.value.episodes!!.map { it.id })
    }

    @Test
    fun resumingKeepsAnEpisodeIdWithAColonInIt() {
        val show = Title(id = "8", kind = Kind.SERIES, name = "Show")
        val payload = kotlinx.serialization.json.Json.encodeToString(Title.serializer(), show)
        val key = videoKey(show, "8:1", "8:1:4")
        viewModel.resume(ProgressRow(key, "series", "8", "Show", "", "", payload, "x", "", "8:1", 60_000, 600_000, 0))

        val playing = viewModel.state.value.playing as Playable.Video
        assertEquals("8:1:4", playing.episodeId)
        assertEquals(key, playing.key)
    }

    @Test
    fun aNewInstallIsNotAskedAboutUpdatesStraightAway() {
        viewModel.offerUpdateCheck()
        assertEquals(UpdateState.Hidden, viewModel.update.value)

        // Switching checks on in Settings still asks at the next chance.
        viewModel.setUpdateChecks(true)
        viewModel.offerUpdateCheck()
        assertEquals(UpdateState.AskCheck, viewModel.update.value)
    }

    @Test
    fun theFirstFilmIsTriedAgainAfterAPassingServerError() {
        viewModel.playMovie(Title(id = "1", kind = Kind.MOVIE, name = "Film", cmd = "x"))
        waitUntil { viewModel.state.value.status != PlayerStatus.Loading }
        val status = viewModel.state.value.status
        assertTrue("$status", status is PlayerStatus.Reconnecting)
    }

    @Test
    fun aShowListedUnderMoviesGetsItsEpisodesAndAPlaceForEach() {
        val show = Title(id = "9", kind = Kind.MOVIE, name = "Show", cmd = "x", episodeNumbers = listOf(2, 1))
        viewModel.open(Route.Details(show))
        waitUntil { viewModel.series.value.episodes != null }

        assertEquals(listOf("1", "2"), viewModel.series.value.episodes!!.map { it.series })
        assertNotEquals(videoKey(show, "9", "1"), videoKey(show, "9", "2"))
        // Its ID belongs to the movie library; asking the series library for it could name another show.
        assertTrue("get_ordered_list" !in actions)
    }
}
