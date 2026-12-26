package com.koryei.antenna

import android.app.Application
import com.koryei.antenna.data.AntennaDb
import com.koryei.antenna.data.Library
import com.koryei.antenna.data.Vault
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.settings.PortalSettings
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class ChannelCacheTest {
    private val server = MockWebServer()
    private val downloads = AtomicInteger()
    private val previousSink = AppLog.sink

    @Before
    fun setUp() {
        AppLog.sink = { _, _ -> }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val js = when (request.url.queryParameter("action")) {
                    "handshake" -> """{"token":"T"}"""
                    "get_profile" -> """{"status":0}"""
                    "get_genres" -> "[]"
                    else -> {
                        downloads.incrementAndGet()
                        """{"data":[{"id":"1","number":"1","name":"One","cmd":"c"}]}"""
                    }
                }
                return MockResponse(body = """{"js":$js}""")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        AppLog.sink = previousSink
    }

    @Test
    fun theChannelListIsDownloadedAtMostOnceADayUnlessAskedFor() = runBlocking {
        var now = 1_000_000_000L
        val vault = Vault { ByteArray(32) }
        val db = AntennaDb.create(RuntimeEnvironment.getApplication(), vault, "cache-test.db")
        val library = Library(db, vault) { now }
        val settings = PortalSettings(portalUrl = server.url("/stalker_portal/c/").toString(), mac = "00:1A:79:00:00:00")
        val portal = PortalClient(settings, OkHttpClient()) { now }
        library.adopt("one")

        library.refreshLive(portal)
        now += 23 * 3600_000L
        library.refreshLive(portal)
        assertEquals(1, downloads.get())

        library.refreshLive(portal, reload = true)
        assertEquals(2, downloads.get())

        now += 25 * 3600_000L
        library.refreshLive(portal)
        assertEquals(3, downloads.get())

        // Another portal's list is not this one's, however recent.
        library.adopt("two")
        library.refreshLive(portal)
        assertEquals(4, downloads.get())
        db.close()
    }
}
