package com.koryei.antenna.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(tableName = "categories", primaryKeys = ["kind", "id"])
data class CategoryRow(val kind: String, val id: String, val title: String, val position: Int)

@Entity(tableName = "channels")
data class ChannelRow(
    @PrimaryKey(autoGenerate = true) val rowid: Int = 0,
    val id: String,
    val number: Int,
    val name: String,
    val genreId: String,
    val cmd: String,
    val logo: String,
)

/** Full-text index over channel names, kept in step with `channels` by Room's triggers. */
@Fts4(contentEntity = ChannelRow::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "channels_fts")
data class ChannelFts(val name: String)

/** "My List": channels, movies and series the viewer saved. */
@Serializable
data class SavedRow(
    val key: String,
    val kind: String,
    val itemId: String,
    val name: String,
    val image: String,
    /** The whole [com.koryei.antenna.portal.Title] as JSON, for movies and series. */
    val payload: String,
    val addedAt: Long,
)

@Serializable
data class RecentRow(val channelId: String, val watchedAt: Long)

@Entity(tableName = "programmes", primaryKeys = ["channelId", "start"])
data class ProgrammeRow(
    val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String,
)

/** Where a movie or episode was left. [key] identifies the movie or the episode. */
@Serializable
data class ProgressRow(
    val key: String,
    val kind: String,
    /** The movie, or the series the episode belongs to. */
    val titleId: String,
    val name: String,
    val episode: String,
    val image: String,
    val payload: String,
    /** What create_link needs to start this again. */
    val cmd: String,
    val series: String,
    val seasonId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

@Entity(tableName = "meta")
data class MetaRow(@PrimaryKey val key: String, val value: String)

@Dao
abstract class CacheDao {
    @Query("SELECT * FROM categories WHERE kind = :kind ORDER BY position")
    abstract fun categories(kind: String): Flow<List<CategoryRow>>

    @Query("DELETE FROM categories WHERE kind = :kind")
    protected abstract suspend fun deleteCategories(kind: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertCategories(rows: List<CategoryRow>)

    @Transaction
    open suspend fun replaceCategories(kind: String, rows: List<CategoryRow>) {
        deleteCategories(kind)
        insertCategories(rows)
    }

    @Query("SELECT * FROM channels ORDER BY number, rowid")
    abstract fun channels(): Flow<List<ChannelRow>>

    @Query("DELETE FROM channels")
    protected abstract suspend fun deleteChannels()

    @Insert
    protected abstract suspend fun insertChannels(rows: List<ChannelRow>)

    @Transaction
    open suspend fun replaceChannels(rows: List<ChannelRow>) {
        deleteChannels()
        insertChannels(rows)
    }

    @Query(
        "SELECT channels.* FROM channels JOIN channels_fts ON channels.rowid = channels_fts.rowid " +
            "WHERE channels_fts MATCH :match ORDER BY channels.number LIMIT :limit",
    )
    abstract suspend fun search(match: String, limit: Int): List<ChannelRow>

    @Query("SELECT * FROM programmes WHERE channelId = :channelId AND stop > :after ORDER BY start LIMIT 2")
    abstract suspend fun programmes(channelId: String, after: Long): List<ProgrammeRow>

    @Query("SELECT * FROM programmes WHERE channelId = :channelId AND stop > :after ORDER BY start")
    abstract suspend fun listing(channelId: String, after: Long): List<ProgrammeRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertProgrammes(rows: List<ProgrammeRow>)

    @Query("DELETE FROM programmes WHERE stop < :before OR (channelId = :channelId AND start < :to AND stop > :from)")
    protected abstract suspend fun deleteProgrammes(channelId: String, from: Long, to: Long, before: Long)

    /**
     * Puts [rows], all of one channel, in place of whatever was listed over the same hours. A short
     * answer must not wipe the rest of a longer one. Programmes that ended [before] go too.
     */
    @Transaction
    open suspend fun replaceProgrammes(rows: List<ProgrammeRow>, before: Long) {
        deleteProgrammes(rows.first().channelId, rows.minOf { it.start }, rows.maxOf { it.stop }, before)
        insertProgrammes(rows)
    }

    @Query("DELETE FROM categories")
    protected abstract suspend fun deleteAllCategories()

    @Query("DELETE FROM programmes")
    protected abstract suspend fun deleteAllProgrammes()

    /** Forgets what was fetched from the portal. The viewer's own lists are not touched. */
    @Transaction
    open suspend fun clearCache() {
        deleteAllCategories()
        deleteChannels()
        deleteAllProgrammes()
    }

    @Query("SELECT value FROM meta WHERE `key` = 'owner'")
    abstract fun owner(): Flow<String?>

    @Query("SELECT value FROM meta WHERE `key` = :key")
    abstract suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putMeta(row: MetaRow)

    @Query("SELECT COUNT(*) FROM channels")
    abstract suspend fun channelCount(): Int
}

@Database(
    entities = [
        CategoryRow::class, ChannelRow::class, ChannelFts::class, ProgrammeRow::class,
        MetaRow::class, VaultRow::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AntennaDb : RoomDatabase() {
    abstract fun cache(): CacheDao
    abstract fun history(): VaultDao

    companion object {
        fun create(context: Context, vault: Vault, name: String = "antenna.db"): AntennaDb =
            Room.databaseBuilder(context, AntennaDb::class.java, name)
                .addMigrations(*migrations(vault))
                .addCallback(object : Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        // Clears the write-ahead log, which may still hold rows as they were before encryption.
                        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
                    }
                })
                .build()
    }
}
