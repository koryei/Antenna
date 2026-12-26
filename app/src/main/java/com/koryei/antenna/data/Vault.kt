package com.koryei.antenna.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * One entry of My List, Recently Watched or Continue Watching. [data] is encrypted; [id] is a keyed
 * hash, so the database shows when something was watched but not what. [owner] ties the entry to one
 * portal and MAC, so changing portals hides it rather than erasing it.
 */
@Entity(tableName = "vault", primaryKeys = ["owner", "list", "id"])
class VaultRow(val owner: String, val list: String, val id: String, val at: Long, val data: ByteArray)

@Dao
interface VaultDao {
    /** A negative [limit] means all of them. */
    @Query("SELECT * FROM vault WHERE owner = :owner AND list = :list ORDER BY at DESC LIMIT :limit")
    fun rows(owner: String, list: String, limit: Int): Flow<List<VaultRow>>

    @Query("SELECT * FROM vault WHERE owner = :owner AND list = :list AND id = :id")
    suspend fun row(owner: String, list: String, id: String): VaultRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: VaultRow)

    @Query("DELETE FROM vault WHERE owner = :owner AND list = :list AND id = :id")
    suspend fun remove(owner: String, list: String, id: String)
}

/** AES-GCM and HMAC with keys made from one 32-byte secret, which [loadKey] supplies when first needed. */
class Vault(loadKey: () -> ByteArray) {
    private val secret by lazy { SecretKeySpec(loadKey(), HMAC) }
    private val sealKey by lazy { SecretKeySpec(hmac(secret, "seal"), "AES") }
    private val indexKey by lazy { SecretKeySpec(hmac(secret, "index"), HMAC) }

    private fun hmac(key: SecretKeySpec, text: String): ByteArray =
        Mac.getInstance(HMAC).run { init(key); doFinal(text.encodeToByteArray()) }

    /** The same name always gives the same id, and the id does not give the name away. */
    fun id(name: String): String = hmac(indexKey, name).joinToString("") { "%02x".format(it) }

    /** [place] is checked on opening, so an entry cannot be moved to another row. */
    fun seal(plain: String, place: String): ByteArray {
        val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, sealKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(place.encodeToByteArray())
        return iv + cipher.doFinal(plain.encodeToByteArray())
    }

    fun open(data: ByteArray, place: String): String {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, sealKey, GCMParameterSpec(128, data, 0, IV_BYTES))
        cipher.updateAAD(place.encodeToByteArray())
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES).decodeToString()
    }

    fun <T> row(owner: String, list: String, name: String, at: Long, serializer: KSerializer<T>, value: T): VaultRow {
        val id = id(name)
        return VaultRow(owner, list, id, at, seal(json.encodeToString(serializer, value), "$owner/$list/$id"))
    }

    fun <T> read(row: VaultRow, serializer: KSerializer<T>): T =
        json.decodeFromString(serializer, open(row.data, "${row.owner}/${row.list}/${row.id}"))

    private companion object {
        const val HMAC = "HmacSHA256"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** The names of the three lists in the vault. */
object Lists {
    const val SAVED = "saved"
    const val RECENT = "recent"
    const val PROGRESS = "progress"
}
