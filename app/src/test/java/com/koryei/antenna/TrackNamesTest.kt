package com.koryei.antenna

import com.koryei.antenna.player.audioNames
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNamesTest {
    @Test
    fun aTrackWithNoLanguageIsNumberedRatherThanNamedNothing() {
        val tracks = listOf("" to 2, "und" to 2, null to 2, "fr" to 2)
        assertEquals(listOf("Track 1", "Track 2", "Track 3", "French"), audioNames(tracks, Locale.ENGLISH))
    }
}
