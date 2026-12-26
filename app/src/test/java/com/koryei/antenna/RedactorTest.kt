package com.koryei.antenna

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {
    @After
    fun tearDown() = Redactor.clear()

    private fun assertHides(input: String, vararg hidden: String) {
        val out = Redactor.redact(input)
        for (value in hidden) assertFalse("$value left in: $out", out.contains(value, ignoreCase = true))
    }

    @Test
    fun `masks a MAC in plain and URL encoded form`() {
        assertHides("cookie mac=00:1A:79:AB:CD:EF; stb_lang=en", "AB:CD:EF")
        assertHides("mac=00%3A1A%3A79%3AAB%3ACD%3AEF", "AB%3ACD")
        assertHides("device 00-1a-79-ab-cd-ef refused", "ab-cd-ef")
    }

    @Test
    fun `masks tokens, serial and device ids`() {
        assertHides("Authorization: Bearer 9F8E7D6C5B4A", "9F8E7D6C5B4A")
        assertHides("""{"js":{"token":"9F8E7D6C","random":"a1b2c3"}}""", "9F8E7D6C", "a1b2c3")
        assertHides(
            "sn=0123456789AB&device_id=DEADBEEF&device_id2=CAFEBABE&signature=F00DFACE",
            "0123456789AB", "DEADBEEF", "CAFEBABE", "F00DFACE",
        )
    }

    @Test
    fun `masks stream URL tokens in the query and in the path`() {
        assertHides("open http://h.example:80/play/live.php?stream=5&play_token=SECRET1", "SECRET1", "stream=5")
        assertHides("open http://h.example/live/user77/pass88/123.ts failed", "user77", "pass88")
        assertHides("open http://user77:pass88@h.example/x", "user77", "pass88")
        assertHides("""{"cmd":"ffmpeg http:\/\/h.example\/ch\/SECRET2"}""", "SECRET2")
        assertHides("play_token: SECRET3", "SECRET3")
    }

    @Test
    fun `keeps what is needed to debug`() {
        assertEquals("action=handshake http=200 ms=41", Redactor.redact("action=handshake http=200 ms=41"))
        assertEquals("http://***/***", Redactor.redact("http://h.example:8080/a/b?c=1"))
        assertEquals("PORTAL version: 5.3.0 at 12:34:56", Redactor.redact("PORTAL version: 5.3.0 at 12:34:56"))
    }

    @Test
    fun `hides servers that network errors name without a URL`() {
        assertHides("open http://portal-one.example:8080/c/", "portal-one")
        assertHides("""Unable to resolve host "cdn-two.example": No address""", "cdn-two")
        assertHides("Failed to connect to cdn-two.example/203.0.113.9:8080", "cdn-two", "203.0.113.9")
        assertHides("failed to connect to /2001:db8::7 (port 80)", "2001:db8")
        assertHides("connect to [2001:db8:0:0:0:0:0:7]:80 refused", "2001:db8")
        assertHides("CLEARTEXT communication to cdn-two.example not permitted", "cdn-two")
        assertHides("Hostname cdn-two.example not verified:\n subjectAltNames: [other.example]", "cdn-two", "other.example")
    }

    @Test
    fun `masks registered values wherever they appear`() {
        Redactor.register("SN998877", "Europe/London", null, "ab")
        assertHides("unit SN998877 rejected, tz Europe%2FLondon", "SN998877", "Europe%2FLondon")
        assertEquals("ab", Redactor.redact("ab"))
    }

    @Test
    fun `the logger redacts messages and exception causes`() {
        val lines = mutableListOf<String>()
        val previous = AppLog.sink
        AppLog.sink = { _, message -> lines.add(message) }
        try {
            AppLog.e(
                "playback error",
                RuntimeException("GET http://h.example/live/SECRET4", IllegalStateException("token=SECRET5")),
            )
        } finally {
            AppLog.sink = previous
        }
        val line = lines.single()
        assertTrue(line, line.startsWith("playback error <- RuntimeException"))
        assertFalse(line, line.contains("SECRET"))
    }
}
