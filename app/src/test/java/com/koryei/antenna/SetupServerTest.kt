package com.koryei.antenna

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.setup.SetupServer
import com.koryei.antenna.setup.qrMatrix
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupServerTest {
    private val outcomes = LinkedBlockingQueue<SetupServer.Outcome>()
    private val http = OkHttpClient()
    private val existing = PortalSettings(serialNumber = "OLDSERIAL", deviceId = "OLDDEVICE")
    private val server = SetupServer(InetAddress.getByName("127.0.0.1"), "123456", existing, outcomes::put, 0)

    @After
    fun tearDown() = server.close()

    private fun get(headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val request = Request.Builder().url(server.url)
        headers.forEach(request::header)
        return http.newCall(request.build()).execute().use { it.code to it.body.string() }
    }

    private fun send(pin: String = "123456", vararg fields: Pair<String, String>): Pair<Int, String> {
        val body = FormBody.Builder().add("pin", pin)
        fields.forEach { body.add(it.first, it.second) }
        return http.newCall(Request.Builder().url(server.url).post(body.build()).build()).execute()
            .use { it.code to it.body.string() }
    }

    private val good = arrayOf("portalUrl" to "http://tv.example/c/", "mac" to "001a79abcdef")

    private fun received(): PortalSettings? =
        (outcomes.poll(2, TimeUnit.SECONDS) as? SetupServer.Outcome.Received)?.apply?.invoke(existing)

    @Test
    fun theRightPinAppliesWhatWasTypedAndKeepsTheRest() {
        assertEquals(200, send(fields = good).first)
        val settings = received()!!
        assertEquals("http://tv.example/c/", settings.portalUrl)
        assertEquals("00:1A:79:AB:CD:EF", settings.mac)
        assertEquals("OLDSERIAL", settings.serialNumber)
    }

    @Test
    fun thePageNeverHoldsWhatTheTvAlreadyHas() {
        val (code, page) = get()
        assertEquals(200, code)
        assertFalse("OLDSERIAL" in page)
        assertFalse("OLDDEVICE" in page)
        assertFalse("123456" in page)
    }

    @Test
    fun fiveWrongPinsClosesIt() {
        repeat(SetupServer.PIN_TRIES - 1) { assertEquals(403, send("000000", *good).first) }
        assertNull(outcomes.poll())
        assertEquals(403, send("000000", *good).first)
        assertTrue(outcomes.poll(2, TimeUnit.SECONDS) is SetupServer.Outcome.LockedOut)
        assertTrue(runCatching { get() }.isFailure)
    }

    @Test
    fun itClosesAfterOneUse() {
        send(fields = good)
        received()
        assertTrue(runCatching { send(fields = good) }.isFailure)
    }

    @Test
    fun mistakesAreExplainedAndNothingIsSaved() {
        val (code, page) = send(fields = arrayOf("portalUrl" to "http://tv.example", "mac" to "nonsense<b>"))
        assertEquals(422, code)
        assertTrue("12 characters" in page)
        assertFalse("<b>" in page)
        assertNull(outcomes.poll())
    }

    @Test
    fun aMisspeltTimezoneIsRefused() {
        val (code, page) = send(fields = arrayOf(*good, "timezone" to "America/NewYork"))
        assertEquals(422, code)
        assertTrue("timezone" in page)
        assertNull(outcomes.poll())
        assertEquals(200, send(fields = arrayOf(*good, "timezone" to "America/New_York")).first)
    }

    @Test
    fun aRequestTrickledInIsDroppedAndClosingEndsTheRest() {
        val address = InetAddress.getByName("127.0.0.1")
        val impatient = SetupServer(address, "123456", existing, outcomes::put, 0, requestMs = 500)
        val port = impatient.url.substringAfterLast(':').trimEnd('/').toInt()
        Socket(address, port).use { slow ->
            slow.soTimeout = 4_000
            // Each byte comes well inside the wait for one read, but the request never ends.
            val trickle = thread {
                runCatching { repeat(20) { slow.getOutputStream().write('G'.code); Thread.sleep(100) } }
            }
            assertTrue("still being read", runCatching { slow.getInputStream().read() }.getOrDefault(-1) == -1)
            trickle.join()
        }
        Socket(address, port).use { idle ->
            idle.soTimeout = 2_000
            idle.getOutputStream().write('G'.code)
            Thread.sleep(100)
            impatient.close()
            assertEquals(-1, runCatching { idle.getInputStream().read() }.getOrElse { if (it is SocketTimeoutException) 0 else -1 })
        }
    }

    @Test
    fun anotherNameForTheTvIsRefused() {
        assertEquals(403, get(mapOf("Host" to "evil.example")).first)
    }

    @Test
    fun theQrCodeReadsBackAsTheAddress() {
        val address = "http://192.168.1.23:8765/"
        val matrix = qrMatrix(address)
        val scale = 8
        val size = matrix.width * scale
        val pixels = IntArray(size * size) {
            if (matrix[it % size / scale, it / size / scale]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels)))
        assertEquals(address, QRCodeReader().decode(image).text)
    }
}
