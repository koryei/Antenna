package com.koryei.antenna

import com.koryei.antenna.data.Rules
import com.koryei.antenna.portal.Programme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.koryei.antenna.portal.Channel

class RulesTest {
    @Test
    fun `search text becomes a safe prefix query`() {
        assertEquals("bbc* one*", Rules.ftsQuery("BBC One"))
        assertEquals("sky* 1*", Rules.ftsQuery("  sky-1 \"*: "))
        assertEquals("télé*", Rules.ftsQuery("Télé"))
        assertNull(Rules.ftsQuery(" -\"* "))
    }

    @Test
    fun `resume is offered only between the opening and the end`() {
        val hour = 3_600_000L
        assertFalse(Rules.canResume(10_000, hour))
        assertTrue(Rules.canResume(600_000, hour))
        assertTrue(Rules.isFinished(3_500_000, hour))
        assertFalse(Rules.canResume(3_500_000, hour))
        assertFalse(Rules.isFinished(600_000, 0))
    }

    @Test
    fun `picks the running and the following programme`() {
        val programmes = listOf(
            Programme(0, 100, "gone", ""), Programme(100, 200, "now", ""), Programme(200, 300, "next", ""),
        )
        val (now, next) = Rules.nowAndNext(programmes, 150)
        assertEquals("now", now?.title)
        assertEquals("next", next?.title)
        assertNull(Rules.nowAndNext(programmes, 50_000).first)
    }

    @Test
    fun `zapping wraps at both ends`() {
        val items = listOf("a", "b", "c")
        assertEquals("c", Rules.neighbour(items, 0, -1))
        assertEquals("a", Rules.neighbour(items, 2, 1))
        assertNull(Rules.neighbour(emptyList<String>(), 0, 1))
    }

    @Test
    fun captionsButtonGoesOffEachTrackOff() {
        assertEquals(true to 0, Rules.nextCaption(false, 0, 2))
        assertEquals(true to 1, Rules.nextCaption(true, 0, 2))
        assertEquals(false to 0, Rules.nextCaption(true, 1, 2))
        assertEquals(false to 0, Rules.nextCaption(true, 0, 1))
    }

    @Test
    fun captionsButtonDoesNothingWithoutCaptions() {
        assertEquals(true to 0, Rules.nextCaption(true, 0, 0))
        assertEquals(false to 0, Rules.nextCaption(false, 0, 0))
    }

    @Test
    fun leftGoesToTheLastOtherChannelStillListed() {
        val channels = listOf("1", "2", "3").map { Channel(it, it.toInt(), "Channel $it", "", "", "") }
        fun last(current: String, vararg recent: String) = Rules.lastChannel(recent.toList(), current, channels)?.id

        // Watched 1 then 2: back and forth between them.
        assertEquals("1", last("2", "2", "1"))
        assertEquals("2", last("1", "2", "1"))
        // Just zapped to 3, not yet counted as watched.
        assertEquals("2", last("3", "2", "1"))
        // A channel the portal has since dropped is passed over.
        assertEquals("1", last("3", "9", "1"))
        assertNull(last("1", "1"))
    }
}
