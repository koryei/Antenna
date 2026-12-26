package com.koryei.antenna

import com.koryei.antenna.data.Guide
import com.koryei.antenna.portal.Programme
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTest {
    private fun programme(start: Long, stop: Long, title: String = "$start") = Programme(start, stop, title, "")

    private fun shape(programmes: List<Programme>, from: Long, to: Long) =
        Guide.slots(programmes, from, to).map { Triple(it.start, it.stop, it.programme?.title) }

    @Test
    fun aRowAlwaysFillsTheWholeWindow() {
        val listing = listOf(programme(0, 2000), programme(3000, 5000), programme(4000, 9000))
        assertEquals(
            listOf(
                Triple(1000L, 2000L, "0"),
                Triple(2000L, 3000L, null),
                Triple(3000L, 5000L, "3000"),
                Triple(5000L, 6000L, "4000"), // Overlap trimmed to where the one before ends.
            ),
            shape(listing, 1000, 6000),
        )
        assertEquals(listOf(Triple(0L, 100L, null)), shape(emptyList(), 0, 100))
    }

    @Test
    fun rightAndLeftStepThroughProgrammes() {
        val listing = listOf(programme(0, 3600), programme(3600, 5400), programme(5400, 9000))
        val now = 1000L
        assertEquals(3600, Guide.later(listing, now, now))
        assertEquals(5400, Guide.later(listing, 3600, now))
        assertEquals(3600, Guide.earlier(listing, 5400, now))
        // Back onto the programme that is on: never before the present.
        assertEquals(now, Guide.earlier(listing, 3600, now))
    }

    @Test
    fun aChannelWithNothingListedStillMoves() {
        val now = 100_000L
        val on = Guide.later(emptyList(), now, now)
        assertEquals(100_800, on)
        assertEquals(102_600, Guide.later(emptyList(), on, now))
        assertEquals(now, Guide.earlier(emptyList(), on, now))
        assertEquals(now + 48 * 3600, Guide.later(emptyList(), now + 48 * 3600, now))
    }

    @Test
    fun theScreenOnlyMovesWhenTheCursorWouldLeaveIt() {
        val now = 36_000L
        assertEquals(36_000, Guide.window(0, now, now))
        assertEquals(36_000, Guide.window(36_000, 40_000, now))
        assertEquals(45_000, Guide.window(36_000, 46_800, now))
        assertEquals(36_000, Guide.window(45_000, 37_000, now))
    }
}
