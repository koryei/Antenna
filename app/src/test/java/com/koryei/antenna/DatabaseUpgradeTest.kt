package com.koryei.antenna

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.robolectric.RuntimeEnvironment
import com.koryei.antenna.data.AntennaDb
import com.koryei.antenna.data.Library
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.data.Vault
import com.koryei.antenna.portal.Kind
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Builds each old database from its recorded schema and opens it with today's code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class DatabaseUpgradeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val vault = Vault { ByteArray(32) { 7 } }
    private var opened: AntennaDb? = null

    @Before
    fun clean() {
        context.deleteDatabase(NAME)
    }

    private fun library(now: Long = 5_000_000L): Library {
        opened?.close()
        val db = AntennaDb.create(context, vault, NAME).also { opened = it }
        return Library(db, vault) { now }
    }

    /** A database exactly as version 1 of the app left it, with something in each of the viewer's lists. */
    private fun version1() {
        val schema = Json.parseToJsonElement(File("schemas/com.koryei.antenna.data.AntennaDb/1.json").readText())
            .jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(NAME).apply { parentFile?.mkdirs() }
        // Copied while still open and put back after closing, to leave a write-ahead log behind
        // the way a killed app does.
        val parts = listOf(file, File("${file.path}-wal"))
        val asKilled = HashMap<File, ByteArray>()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.enableWriteAheadLogging()
            for (element in schema.getValue("entities").jsonArray) {
                val entity = element.jsonObject
                val table = entity.getValue("tableName").jsonPrimitive.content
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
                run(entity.getValue("createSql").jsonPrimitive.content)
                entity["indices"]?.jsonArray?.forEach {
                    run(it.jsonObject.getValue("createSql").jsonPrimitive.content)
                }
                entity["contentSyncTriggers"]?.jsonArray?.forEach { run(it.jsonPrimitive.content) }
            }
            for (sql in schema.getValue("setupQueries").jsonArray) db.execSQL(sql.jsonPrimitive.content)
            db.execSQL("INSERT INTO meta VALUES ('owner', 'portal-a')")
            db.execSQL(
                "INSERT INTO saved VALUES ('itv:12', 'itv', '12', 'Secret Channel', 'logo.png', '', 1000)",
            )
            db.execSQL("INSERT INTO recents VALUES ('12', 2000)")
            db.execSQL(
                "INSERT INTO progress VALUES ('vod:7', 'vod', '7', 'Secret Film', '', 'poster.jpg', '{}', " +
                    "'ffmpeg http://host/secret-token', '', '', 120000, 600000, 3000)",
            )
            db.version = 1
            parts.filter { it.exists() }.forEach { asKilled[it] = it.readBytes() }
        }
        asKilled.forEach { (part, bytes) -> part.writeBytes(bytes) }
        assertTrue("no write-ahead log to test against", File("${file.path}-wal").length() > 0)
    }

    private fun bytesOnDisk(): String = context.getDatabasePath(NAME).parentFile!!.listFiles()!!
        .filter { it.name.startsWith(NAME) }
        .joinToString("") { it.readBytes().toString(Charsets.ISO_8859_1) }

    @Test
    fun upgradeKeepsFavouritesHistoryAndResumePoints() = runBlocking {
        version1()
        val library = library()

        val saved = library.saved.first { it.isNotEmpty() }.single()
        assertEquals("Secret Channel", saved.name)
        assertEquals(1000L, saved.addedAt)
        assertEquals("12", library.recents.first { it.isNotEmpty() }.single().channelId)
        val resume = library.progress.first { it.isNotEmpty() }.single()
        assertEquals(120_000L, resume.positionMs)
        assertEquals("ffmpeg http://host/secret-token", resume.cmd)
        assertEquals(resume, library.progressFor("vod:7"))
    }

    @Test
    fun nothingReadableIsLeftOnDisk() = runBlocking {
        version1()
        assertTrue(bytesOnDisk().contains("Secret Film"))

        library().progress.first { it.isNotEmpty() }

        // Looked at while still open: a television app is usually killed, not closed.
        val disk = bytesOnDisk()
        for (text in listOf("Secret Film", "Secret Channel", "secret-token", "poster.jpg")) {
            assertFalse("$text is still readable", disk.contains(text))
        }
    }

    @Test
    fun changingPortalHidesTheListsAndChangingBackRestoresThem() = runBlocking {
        version1()
        val library = library()
        library.adopt("portal-b")
        assertTrue(library.saved.first().isEmpty())
        assertTrue(library.progress.first().isEmpty())

        assertTrue(library.toggleSaved(Kind.LIVE, "99", "Other", ""))
        library.adopt("portal-a")

        assertEquals("Secret Channel", library.saved.first { it.isNotEmpty() }.single().name)
        assertEquals("vod:7", library.progress.first { it.isNotEmpty() }.single().key)
    }

    @Test
    fun savedEntriesSurviveClosingAndOpening() = runBlocking {
        val first = library()
        first.adopt("portal-a")
        first.markWatched("3")
        first.toggleSaved(Kind.LIVE, "3", "News", "")
        first.saveProgress(
            ProgressRow("vod:1", "vod", "1", "Film", "", "", "{}", "cmd", "", "", 90_000, 600_000, 0),
        )

        val again = library()
        assertEquals("3", again.recents.first { it.isNotEmpty() }.single().channelId)
        assertEquals("News", again.saved.first { it.isNotEmpty() }.single().name)
        assertEquals(90_000L, again.progressFor("vod:1")?.positionMs)
    }

    private companion object {
        const val NAME = "upgrade-test.db"
    }
}
