package com.koryei.antenna.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import com.koryei.antenna.log.AppLog
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-GCM with a key that never leaves the Android Keystore. Layout: 12-byte IV, ciphertext. */
internal object KeystoreCipher {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "antenna.settings"
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12

    /**
     * One caller at a time: at first launch the settings and the history both ask, and a second new
     * key would replace the first and make whatever it had locked unreadable.
     */
    @Synchronized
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
        // Too short to hold anything: damaged, the same as if it failed its check.
        if (data.size <= IV_BYTES) throw AEADBadTagException("truncated")
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_BYTES))
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }
}

/**
 * The secret behind the encrypted history, kept in a file only the Keystore can unlock. Entries are
 * then encrypted in memory, without a slow Keystore call for each one.
 */
@Synchronized
fun historyKey(context: Context): ByteArray {
    val file = File(context.filesDir, "history.key")
    // Any other Keystore failure is passed on: it may be temporary, and a new key would orphan the history.
    if (file.length() > 0) {
        try {
            return KeystoreCipher.decrypt(file.readBytes())
        } catch (e: AEADBadTagException) {
            AppLog.e("history key is damaged; starting a new one")
        } catch (e: KeyPermanentlyInvalidatedException) {
            AppLog.e("history key can never be unlocked; starting a new one")
        }
    }
    val key = ByteArray(32).also(SecureRandom()::nextBytes)
    // Written aside and renamed, so a power cut cannot leave half a key.
    val partial = File(context.filesDir, "history.key.new")
    FileOutputStream(partial).use {
        it.write(KeystoreCipher.encrypt(key))
        it.fd.sync()
    }
    check(partial.renameTo(file)) { "could not store the history key" }
    return key
}
