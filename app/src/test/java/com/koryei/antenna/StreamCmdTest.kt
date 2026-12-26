package com.koryei.antenna

import com.koryei.antenna.portal.StreamCmd
import com.koryei.antenna.settings.normalizeMac
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamCmdTest {
    @Test
    fun `strips a leading ffmpeg or auto`() {
        val url = "http://h.example/live/1.ts?play_token=abc"
        assertEquals(url, StreamCmd.stripPrefix("ffmpeg $url"))
        assertEquals(url, StreamCmd.stripPrefix("auto $url"))
        assertEquals(url, StreamCmd.stripPrefix("  FFmpeg   $url  "))
        assertEquals(url, StreamCmd.stripPrefix("auto ffmpeg $url"))
        assertEquals(url, StreamCmd.stripPrefix(url))
    }

    @Test
    fun `strips the player names portals put before an address`() {
        val url = "http://h.example/live/1.ts"
        for (player in listOf("ffrt", "ffrt2", "ffrt3", "ffrt4", "solution", "ext", "FFRT ffmpeg")) {
            assertEquals(player, url, StreamCmd.stripPrefix("$player $url"))
        }
    }

    @Test
    fun `only strips whole leading words`() {
        assertEquals("http://h.example/ffmpeg auto", StreamCmd.stripPrefix("http://h.example/ffmpeg auto"))
        assertEquals("autostream://x", StreamCmd.stripPrefix("autostream://x"))
        assertEquals("", StreamCmd.stripPrefix("   "))
    }

    @Test
    fun `mac can be typed with or without separators`() {
        assertEquals("00:1A:79:AB:CD:EF", normalizeMac("001a79abcdef"))
        assertEquals("00:1A:79:AB:CD:EF", normalizeMac("00-1a-79-ab-cd-ef"))
        assertNull(normalizeMac("001a79abcde"))
        assertNull(normalizeMac("00:1A:79:AB:CD:EG"))
    }
}
