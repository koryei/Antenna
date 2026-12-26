package com.koryei.antenna

import android.app.Application
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.screens.PretendKeystore
import com.koryei.antenna.settings.KeystoreCipher
import com.koryei.antenna.settings.createSettingsStore
import com.koryei.antenna.settings.historyKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class SettingsStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val file = File(context.filesDir, "portal_settings.bin")
    private val previousSink = AppLog.sink

    @Before
    fun setUp() {
        AppLog.sink = { _, _ -> }
        PretendKeystore.install()
    }

    @After
    fun tearDown() {
        PretendKeystore.failing = false
        AppLog.sink = previousSink
    }

    @Test
    fun aKeystoreThatFailsForAMomentDoesNotWipeTheSettings() = runBlocking {
        val stored = KeystoreCipher.encrypt("""{"portalUrl":"http://portal.invalid"}""".encodeToByteArray())
        file.writeBytes(stored)
        val store = createSettingsStore(context)

        PretendKeystore.failing = true
        assertThrows(IOException::class.java) { runBlocking { store.data.first() } }
        assertArrayEquals(stored, file.readBytes())

        PretendKeystore.failing = false
        assertEquals("http://portal.invalid", store.data.first().portalUrl)
    }

    @Test
    fun damagedFilesStartAgainInsteadOfFailingForEver() = runBlocking {
        file.writeBytes(ByteArray(5))
        File(context.filesDir, "history.key").writeBytes(ByteArray(5))

        assertEquals("", createSettingsStore(context).data.first().portalUrl)
        assertEquals(32, historyKey(context).size)
    }
}
