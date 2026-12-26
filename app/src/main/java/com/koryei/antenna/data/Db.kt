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
import kotlinx.coroutines.flow.Flow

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
@Entity(tableName = "saved")
data class SavedRow(
    @PrimaryKey val key: String,
    val kind: String,
    val itemId: String,
    val name: String,
    val image: String,
    /** The whole [com.koryei.antenna.portal.Title] as JSON, for movies and series. */
    val payload: String,
    val addedAt: Long,
)

@Entity(tableName = "recents")
data class RecentRow(@PrimaryKey val channelId: String, val watchedAt: Long)

@Entity(tableName = "programmes", primaryKeys = ["channelId", "start"])
data class ProgrammeRow(
    val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String,
)

/** Where a movie or episode was left. [key] identifies the movie or the episode. */
@Entity(tableName = "progress")
data class ProgressRow(
    @PrimaryKey val key: String,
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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertProgrammes(rows: List<ProgrammeRow>)

    @Query("DELETE FROM programmes WHERE channelId = :channelId OR stop < :before")
    abstract suspend fun deleteProgrammes(channelId: String, before: Long)

    @Query("SELECT value FROM meta WHERE `key` = :key")
    abstract suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putMeta(row: MetaRow)
}

@Dao
interface UserDao {
    @Query("SELECT * FROM saved ORDER BY addedAt DESC")
    fun saved(): Flow<List<SavedRow>>

    @Query("SELECT COUNT(*) FROM saved WHERE `key` = :key")
    suspend fun isSaved(key: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(row: SavedRow)

    @Query("DELETE FROM saved WHERE `key` = :key")
    suspend fun unsave(key: String)

    @Query("SELECT * FROM recents ORDER BY watchedAt DESC LIMIT 20")
    fun recents(): Flow<List<RecentRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addRecent(row: RecentRow)

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 30")
    fun progress(): Flow<List<ProgressRow>>

    @Query("SELECT * FROM progress WHERE `key` = :key")
    suspend fun progressFor(key: String): ProgressRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(row: ProgressRow)

    @Query("DELETE FROM progress WHERE `key` = :key")
    suspend fun removeProgress(key: String)
}

@Database(
    entities = [
        CategoryRow::class, ChannelRow::class, ChannelFts::class, SavedRow::class,
        RecentRow::class, ProgrammeRow::class, ProgressRow::class, MetaRow::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AntennaDb : RoomDatabase() {
    abstract fun cache(): CacheDao
    abstract fun user(): UserDao

    companion object {
        fun create(context: Context): AntennaDb =
            Room.databaseBuilder(context, AntennaDb::class.java, "antenna.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
