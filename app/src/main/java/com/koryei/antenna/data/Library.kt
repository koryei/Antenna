package com.koryei.antenna.data

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Title
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private fun ChannelRow.toChannel() = Channel(id, number, name, genreId, cmd, logo)

fun savedKey(kind: Kind, id: String) = "${kind.api}:$id"

/** Everything kept on the device about one portal: the cache and the viewer's own lists. */
class Library(
    private val db: AntennaDb,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val cache = db.cache()
    private val user = db.user()

    /** When each channel's guide was last asked for, so a channel without one is not asked again soon. */
    private val guideAskedAt = HashMap<String, Long>()

    val channels: Flow<List<Channel>> = cache.channels().map { rows -> rows.map { it.toChannel() } }
    val saved: Flow<List<SavedRow>> = user.saved()
    val recents: Flow<List<RecentRow>> = user.recents()
    val progress: Flow<List<ProgressRow>> = user.progress()

    fun categories(kind: Kind): Flow<List<Category>> =
        cache.categories(kind.api).map { rows -> rows.map { Category(it.id, it.title) } }

    /** Cached lists and the viewer's lists belong to one portal and MAC; drop them if either changes. */
    suspend fun adopt(owner: String) {
        val previous = cache.meta(OWNER)
        if (previous == owner) return
        if (previous != null) db.clearAllTables()
        guideAskedAt.clear()
        cache.putMeta(MetaRow(OWNER, owner))
    }

    suspend fun refreshLive(portal: PortalClient) {
        refreshCategories(portal, Kind.LIVE)
        val channels = portal.channels()
        cache.replaceChannels(
            channels.map { ChannelRow(0, it.id, it.number, it.name, it.genreId, it.cmd, it.logo) },
        )
        AppLog.i("cached channels=${channels.size}")
    }

    suspend fun refreshCategories(portal: PortalClient, kind: Kind) {
        val categories = portal.categories(kind)
        cache.replaceCategories(
            kind.api,
            categories.mapIndexed { index, it -> CategoryRow(kind.api, it.id, it.title, index) },
        )
    }

    suspend fun searchChannels(text: String): List<Channel> {
        val match = Rules.ftsQuery(text) ?: return emptyList()
        return cache.search(match, SEARCH_LIMIT).map { it.toChannel() }
    }

    /** Current and next programme, from the cache when it still covers this moment. */
    suspend fun nowAndNext(portal: PortalClient?, channelId: String): Pair<Programme?, Programme?> {
        val now = clock() / 1000
        var rows = cache.programmes(channelId, now)
        val covered = rows.size == 2 && rows.first().start <= now
        val askedRecently = clock() - (guideAskedAt[channelId] ?: 0) < GUIDE_RETRY_MS
        if (!covered && !askedRecently && portal != null) {
            guideAskedAt[channelId] = clock()
            try {
                val fresh = portal.shortEpg(channelId)
                if (fresh.isNotEmpty()) {
                    cache.deleteProgrammes(channelId, now - STALE_SECONDS)
                    cache.insertProgrammes(
                        fresh.map { ProgrammeRow(channelId, it.start, it.stop, it.title, it.description) },
                    )
                    rows = cache.programmes(channelId, now)
                }
            } catch (e: PortalException) {
                AppLog.w(e.message.orEmpty())
            }
        }
        return Rules.nowAndNext(rows.map { Programme(it.start, it.stop, it.title, it.description) }, now)
    }

    suspend fun markWatched(channelId: String) = user.addRecent(RecentRow(channelId, clock()))

    /** Adds to My List, or removes if already there. Returns true if it is now saved. */
    suspend fun toggleSaved(kind: Kind, id: String, name: String, image: String, payload: String = ""): Boolean {
        val key = savedKey(kind, id)
        return if (user.isSaved(key) > 0) {
            user.unsave(key)
            false
        } else {
            user.save(SavedRow(key, kind.api, id, name, image, payload, clock()))
            true
        }
    }

    suspend fun toggleSaved(title: Title) =
        toggleSaved(title.kind, title.id, title.name, title.poster, Json.encodeToString(Title.serializer(), title))

    suspend fun progressFor(key: String): ProgressRow? = user.progressFor(key)

    /** Remembers the position, or forgets it once the end is reached. */
    suspend fun saveProgress(row: ProgressRow) {
        if (Rules.isFinished(row.positionMs, row.durationMs)) user.removeProgress(row.key)
        else if (Rules.canResume(row.positionMs, row.durationMs)) user.saveProgress(row.copy(updatedAt = clock()))
    }

    private companion object {
        const val OWNER = "owner"
        const val SEARCH_LIMIT = 100
        const val GUIDE_RETRY_MS = 10 * 60_000L
        const val STALE_SECONDS = 6 * 3600L
    }
}

/** The title stored with a My List or Continue Watching entry. */
fun storedTitle(payload: String): Title? =
    runCatching { Json.decodeFromString(Title.serializer(), payload) }.getOrNull()
