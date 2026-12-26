package com.koryei.antenna.settings

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.koryei.antenna.log.AppLog
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.AEADBadTagException
import kotlinx.serialization.json.Json

private object SettingsSerializer : Serializer<PortalSettings> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue: PortalSettings get() = PortalSettings()

    override suspend fun readFrom(input: InputStream): PortalSettings {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        val plain = unlock(bytes).decodeToString()
        return try {
            json.decodeFromString(PortalSettings.serializer(), plain)
        } catch (e: IllegalArgumentException) {
            throw damaged(e)
        }
    }

    /**
     * Only a file that can never be read again counts as damaged, because a damaged file is replaced
     * with empty settings. A television's Keystore can also fail for a moment, after starting up or
     * short of memory; that is reported as an [IOException], which leaves the file for another try.
     */
    private fun unlock(bytes: ByteArray): ByteArray = try {
        KeystoreCipher.decrypt(bytes)
    } catch (e: AEADBadTagException) {
        throw damaged(e)
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw damaged(e)
    } catch (e: Exception) {
        AppLog.e("settings are locked for now: ${e.javaClass.simpleName}")
        throw IOException("The settings could not be unlocked")
    }

    private fun damaged(e: Exception): CorruptionException {
        // The exception may quote the decrypted text, so only its type is kept.
        AppLog.e("settings could not be read: ${e.javaClass.simpleName}")
        return CorruptionException("Unreadable settings")
    }

    override suspend fun writeTo(t: PortalSettings, output: OutputStream) {
        val plain = json.encodeToString(PortalSettings.serializer(), t).encodeToByteArray()
        output.write(KeystoreCipher.encrypt(plain))
    }
}

fun createSettingsStore(context: Context): DataStore<PortalSettings> = DataStoreFactory.create(
    serializer = SettingsSerializer,
    corruptionHandler = ReplaceFileCorruptionHandler { PortalSettings() },
    produceFile = { File(context.filesDir, "portal_settings.bin") },
)
