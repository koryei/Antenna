package com.koryei.antenna.data

import android.database.Cursor
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Every change to the database needs a step here and its schema file in `app/schemas`.
 * There is deliberately no fallback that drops tables: a missing step fails loudly instead.
 */
fun migrations(vault: Vault): Array<Migration> = arrayOf(SealHistory(vault))

/** 1 to 2: My List, Recently Watched and resume points move into the encrypted [VaultRow] table. */
private class SealHistory(private val vault: Vault) : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Android normally overwrites freed pages already; asked for here so no readable rows can linger.
        db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `vault` (`owner` TEXT NOT NULL, `list` TEXT NOT NULL, " +
                "`id` TEXT NOT NULL, `at` INTEGER NOT NULL, `data` BLOB NOT NULL, " +
                "PRIMARY KEY(`owner`, `list`, `id`))",
        )
        val owner = db.query("SELECT value FROM meta WHERE `key` = 'owner'")
            .use { if (it.moveToFirst()) it.getString(0) else "" }

        fun move(table: String, convert: Cursor.() -> VaultRow) {
            db.query("SELECT * FROM $table").use { cursor ->
                while (cursor.moveToNext()) {
                    val row = cursor.convert()
                    db.execSQL(
                        "INSERT OR REPLACE INTO vault (owner, list, id, `at`, data) VALUES (?, ?, ?, ?, ?)",
                        arrayOf<Any>(row.owner, row.list, row.id, row.at, row.data),
                    )
                }
            }
            db.execSQL("DROP TABLE $table")
        }

        move("saved") {
            val saved = SavedRow(
                key = text("key"), kind = text("kind"), itemId = text("itemId"), name = text("name"),
                image = text("image"), payload = text("payload"), addedAt = number("addedAt"),
            )
            vault.row(owner, Lists.SAVED, saved.key, saved.addedAt, SavedRow.serializer(), saved)
        }
        move("recents") {
            val recent = RecentRow(channelId = text("channelId"), watchedAt = number("watchedAt"))
            vault.row(owner, Lists.RECENT, recent.channelId, recent.watchedAt, RecentRow.serializer(), recent)
        }
        move("progress") {
            val progress = ProgressRow(
                key = text("key"), kind = text("kind"), titleId = text("titleId"), name = text("name"),
                episode = text("episode"), image = text("image"), payload = text("payload"),
                cmd = text("cmd"), series = text("series"), seasonId = text("seasonId"),
                positionMs = number("positionMs"), durationMs = number("durationMs"),
                updatedAt = number("updatedAt"),
            )
            vault.row(owner, Lists.PROGRESS, progress.key, progress.updatedAt, ProgressRow.serializer(), progress)
        }
    }

    private fun Cursor.text(column: String): String = getString(getColumnIndexOrThrow(column))

    private fun Cursor.number(column: String): Long = getLong(getColumnIndexOrThrow(column))
}
