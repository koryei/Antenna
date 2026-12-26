package com.koryei.antenna

import android.app.Application
import com.koryei.antenna.data.AntennaDb
import com.koryei.antenna.data.ProgrammeRow
import com.koryei.antenna.data.Vault
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class GuideCacheTest {
    private fun row(channel: String, start: Long, name: String) = ProgrammeRow(channel, start, start + 100, name, "")

    @Test
    fun aShortAnswerReplacesOnlyTheHoursItCovers() = runBlocking {
        val db = AntennaDb.create(RuntimeEnvironment.getApplication(), Vault { ByteArray(32) }, "guide-test.db")
        val cache = db.cache()
        cache.replaceProgrammes(listOf(row("1", 0, "ended"), row("1", 1000, "a"), row("1", 1100, "b"), row("1", 1200, "c")), 0)
        cache.replaceProgrammes(listOf(row("2", 1000, "other")), 0)

        // Now and next again, one of them moved: what comes after stays.
        cache.replaceProgrammes(listOf(row("1", 1000, "a"), row("1", 1150, "b later")), before = 500)

        assertEquals(listOf("a", "b later"), cache.listing("1", 0).map { it.title })
        cache.replaceProgrammes(listOf(row("1", 1000, "a"), row("1", 1100, "b")), before = 500)
        cache.replaceProgrammes(listOf(row("1", 1400, "d")), before = 500)
        assertEquals(listOf("a", "b", "d"), cache.listing("1", 0).map { it.title })
        assertEquals(listOf("other"), cache.listing("2", 0).map { it.title })
        db.close()
    }
}
