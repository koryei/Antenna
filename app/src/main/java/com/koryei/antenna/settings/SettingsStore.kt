package com.koryei.antenna.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import com.koryei.antenna.log.AppLog
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.json.Json

/** AES-GCM with a key that never leaves the Android Keystore. Layout: 12-byte IV, ciphertext. */
private object KeystoreCipher {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "antenna.settings"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
            .apply { init(spec) }
            .generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }
}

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
