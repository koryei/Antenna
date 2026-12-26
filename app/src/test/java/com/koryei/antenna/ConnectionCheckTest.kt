package com.koryei.antenna

import com.koryei.antenna.data.CheckLine
import com.koryei.antenna.data.ConnectionCheck
import com.koryei.antenna.data.Scrub
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.settings.PortalSettings
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConnectionCheckTest {
    private val server = MockWebServer()
    private val actions = CopyOnWriteArrayList<String>()
    private val previousSink = AppLog.sink
    private var profile = """{"status":0,"msg":"","block_msg":""}"""

    @Before
    fun setUp() {
        AppLog.sink = { _, _ -> }
        Redactor.clear()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val action = request.url.queryParameter("action").orEmpty()
                actions.add(action)
                val js = when (action) {
                    "handshake" -> """{"token":"SECRETTOKEN123","random":"r4nd0m"}"""
                    "get_profile" -> profile
                    "get_genres", "get_categories" -> """[{"id":"1","title":"Private Category Name"}]"""
                    "get_short_epg" ->
                        """[{"name":"Secret Programme","start_timestamp":"1000","stop_timestamp":"2000"}]"""
                    "get_simple_data_table" -> """{"total_items":"30","max_page_items":10,"data":[]}"""
                    else -> return MockResponse(code = 404)
                }
                return MockResponse(headers = okhttp3.Headers.headersOf(), body = """{"js":$js}""")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        AppLog.sink = previousSink
    }

    private fun settings() = PortalSettings(
        portalUrl = "http://${server.hostName}:${server.port}/reseller-jsmith/c/",
        mac = "00:1A:79:AB:CD:EF",
        serialNumber = "SERIAL9876",
        deviceId = "DEVICEID5555",
    )

    private fun run(settings: PortalSettings = settings()): List<CheckLine> = runBlocking {
        val lines = mutableListOf<CheckLine>()
        ConnectionCheck(settings, OkHttpClient(), clock = { 1_000_000L })
            .run(online = true, channelIds = listOf("7"), emit = lines::add)
        lines
    }

    @Test
    fun reportsEachStepWithoutNamingThePortalOrTheDevice() {
        val report = run().joinToString("\n")

        for (secret in listOf(
            server.hostName, "${server.port}", "jsmith", "00:1A:79", "001A79ABCDEF", "SECRETTOKEN",
            "SERIAL9876", "DEVICEID5555", "Secret Programme", "Private Category",
        )) {
            assertFalse("$secret is in the report:\n$report", report.contains(secret, ignoreCase = true))
        }
        assertTrue(report, "http://<portal>:<port>/<other>/c/" in report)
        assertTrue(report, "serial number set, device ID set, device ID 2 not set" in report)
        assertTrue(report, "fields=name,start_timestamp,stop_timestamp" in report)
        assertTrue(report, "total=30 per_page=10" in report)
    }

    @Test
    fun takesNoStreamAndNoChannelList() {
        run()
        assertEquals(
            listOf("handshake", "get_profile", "get_genres", "get_categories", "get_short_epg", "get_simple_data_table"),
            actions.toList(),
        )
    }

    @Test
    fun aRefusalIsReportedAndItsTextScrubbed() {
        profile = """{"status":2,"block_msg":"MAC 00:1A:79:AB:CD:EF blocked, visit http://billing.example.com/u/42 ref AbCd1234EfGh5678IjKl"}"""
        val lines = run()
        val signIn = lines.single { it.label == "Sign in" }

        assertEquals(false, signIn.ok)
        assertTrue(signIn.detail, "blocked, visit <address> ref ***" in signIn.detail)
        assertFalse(signIn.detail, "00:1A" in signIn.detail)
        assertEquals("Sign in", lines.last().label)
    }

    @Test
    fun networkErrorsLoseTheirHostNames() {
        val scrub = Scrub(PortalSettings(portalUrl = "tv.provider.example.net:8080", mac = "00:1A:79:AB:CD:EF"))
        val text = scrub.text("""Unable to resolve host "tv.provider.example.net": also cdn.other.io:80 and 10.1.2.3""")

        assertFalse(text, "provider" in text)
        assertFalse(text, "other.io" in text)
        assertFalse(text, "10.1.2.3" in text)
        assertEquals("https://<portal>/stalker_portal/c/", scrub.address("https://tv.provider.example.net/stalker_portal/c/"))
    }
}
