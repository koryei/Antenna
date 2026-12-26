package com.koryei.antenna

import com.koryei.antenna.portal.PortalUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortalUrlTest {
    private fun load(input: String) = PortalUrl.normalize(input)?.load.toString()
    private fun referer(input: String) = PortalUrl.normalize(input)?.referer

    @Test
    fun `portal pages map to server load php`() {
        val expected = "http://tv.example.com/stalker_portal/server/load.php"
        for (input in listOf(
            "http://tv.example.com/stalker_portal/c/",
            "http://tv.example.com/stalker_portal/c",
            "http://tv.example.com/stalker_portal/c/index.html",
            "http://tv.example.com/stalker_portal/",
            "http://tv.example.com/stalker_portal",
            "  http://tv.example.com/stalker_portal/server/  ",
            "tv.example.com/stalker_portal/c/",
            expected,
        )) {
            assertEquals(input, expected, load(input))
            assertEquals(input, "http://tv.example.com/stalker_portal/c/", referer(input))
        }
    }

    @Test
    fun `ministra and root portals`() {
        assertEquals("http://h.example/ministra/server/load.php", load("http://h.example/ministra/"))
        assertEquals("http://h.example/ministra/server/load.php", load("http://h.example/ministra/c/"))
        assertEquals("http://h.example/server/load.php", load("http://h.example/c/"))
        assertEquals("http://h.example/server/load.php", load("http://h.example"))
        assertEquals("http://h.example/c/", referer("http://h.example/c/"))
    }

    @Test
    fun `port and https are kept, query is dropped`() {
        assertEquals("https://h.example:8443/c2/server/load.php", load("https://h.example:8443/c2/c/?x=1#top"))
        assertEquals("http://10.0.0.5:8080/stalker_portal/server/load.php", load("10.0.0.5:8080/stalker_portal/c/"))
    }

    @Test
    fun `an explicit php endpoint is used as typed`() {
        assertEquals("http://h.example/portal.php", load("http://h.example/portal.php"))
        assertEquals("http://h.example/c/", referer("http://h.example/portal.php"))
    }

    @Test
    fun `rubbish is rejected`() {
        assertNull(PortalUrl.normalize(""))
        assertNull(PortalUrl.normalize("http://"))
        assertNull(PortalUrl.normalize("ftp://h.example/c/"))
    }
}
