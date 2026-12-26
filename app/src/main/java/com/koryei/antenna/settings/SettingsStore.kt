package com.koryei.antenna.settings

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.koryei.antenna.log.AppLog
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.json.Json

private object SettingsSerializer : Serializer<PortalSettings> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue: PortalSettings get() = PortalSettings()

    override suspend fun readFrom(input: InputStream): PortalSettings {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        return try {
            json.decodeFromString(PortalSettings.serializer(), KeystoreCipher.decrypt(bytes).decodeToString())
        } catch (e: Exception) {
            // The exception may quote the decrypted text, so only its type is kept.
            AppLog.e("settings could not be read: ${e.javaClass.simpleName}")
            throw CorruptionException("Unreadable settings")
        }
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
