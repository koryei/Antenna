package com.koryei.antenna.data

import com.koryei.antenna.log.AppLog
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Title
import com.koryei.antenna.portal.distinctById
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

private fun ChannelRow.toChannel() = Channel(id, number, name, genreId, cmd, logo)

fun savedKey(kind: Kind, id: String) = "${kind.api}:$id"

/** Everything kept on the device about one portal: the cache and the viewer's own lists. */
@OptIn(ExperimentalCoroutinesApi::class)
class Library(
    db: AntennaDb,
    private val vault: Vault,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val cache = db.cache()
    private val entries = db.history()

    /** When each channel's guide was last asked for, so a channel without one is not asked again soon. */
    private val guideAskedAt = HashMap<String, Long>()
    private val listingAskedAt = HashMap<String, Long>()

    /** Built away from the screen's thread: a provider can list tens of thousands. */
    val channels: Flow<List<Channel>> =
        // A list stored by an earlier version may still hold repeats.
        cache.channels().map { rows -> rows.map { it.toChannel() }.distinctById { it.id } }.flowOn(Dispatchers.Default)
    val saved: Flow<List<SavedRow>> = list(Lists.SAVED, -1, SavedRow.serializer())
    val recents: Flow<List<RecentRow>> = list(Lists.RECENT, RECENT_LIMIT, RecentRow.serializer())
    val progress: Flow<List<ProgressRow>> = list(Lists.PROGRESS, PROGRESS_LIMIT, ProgressRow.serializer())

    private fun <T> list(name: String, limit: Int, serializer: KSerializer<T>): Flow<List<T>> =
        cache.owner().distinctUntilChanged()
            .flatMapLatest { owner -> if (owner == null) flowOf(emptyList()) else entries.rows(owner, name, limit) }
            .map { rows -> rows.mapNotNull { read(it, serializer) } }
            .flowOn(Dispatchers.IO)

    /** An entry that cannot be decrypted is left in place and skipped. */
    private fun <T> read(row: VaultRow, serializer: KSerializer<T>): T? = try {
        vault.read(row, serializer)
    } catch (e: Exception) {
        AppLog.e("history entry could not be read: ${e.javaClass.simpleName}")
        null
    }

    /** Runs [block] for the current portal. A Keystore fault loses one change, not the app. */
    private suspend fun <T> change(otherwise: T, block: suspend (owner: String) -> T): T =
        withContext(Dispatchers.IO) {
            try {
                cache.meta(OWNER)?.let { block(it) } ?: otherwise
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("history could not be changed: ${e.javaClass.simpleName}")
                otherwise
            }
        }

    fun categories(kind: Kind): Flow<List<Category>> =
        cache.categories(kind.api).map { rows -> rows.map { Category(it.id, it.title) } }

    /** Cached lists belong to one portal and MAC. The viewer's lists are filed by both and kept. */
    suspend fun adopt(owner: String) {
        val previous = cache.meta(OWNER)
        if (previous == owner) return
        if (previous != null) cache.clearCache()
        guideAskedAt.clear()
        listingAskedAt.clear()
        cache.putMeta(MetaRow(OWNER, owner))
    }

    /**
     * The channel list is by far the largest download, so a copy less than a day old is used as it
     * is unless [reload] asks for a new one.
     */
    suspend fun refreshLive(portal: PortalClient, reload: Boolean = false) {
        refreshCategories(portal, Kind.LIVE)
        val age = clock() - (cache.meta(CHANNELS_AT)?.toLongOrNull() ?: 0)
        if (!reload && age in 0 until CHANNELS_FRESH_MS && cache.channelCount() > 0) return
        val channels = portal.channels()
        cache.replaceChannels(
            channels.map { ChannelRow(0, it.id, it.number, it.name, it.genreId, it.cmd, it.logo) },
        )
        cache.putMeta(MetaRow(CHANNELS_AT, clock().toString()))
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
        return cache.search(match, SEARCH_LIMIT).map { it.toChannel() }.distinctById { it.id }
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

    /** What the cache lists on [channelId] from [from] on. */
    suspend fun listing(channelId: String, from: Long): List<Programme> =
        cache.listing(channelId, from).map { Programme(it.start, it.stop, it.title, it.description) }

    /**
     * Asks the portal for more of one channel's guide when the cache stops short of [until], and not
     * again for a while. Returns true if there is something new to read.
     */
    suspend fun refreshListing(portal: PortalClient, channelId: String, until: Long): Boolean {
        val now = clock() / 1000
        if ((cache.listing(channelId, now).maxOfOrNull { it.stop } ?: 0) >= until) return false
        if (clock() - (listingAskedAt[channelId] ?: 0) < GUIDE_RETRY_MS) return false
        val fresh = try {
            portal.shortEpg(channelId, LISTING_SIZE)
        } catch (e: PortalException) {
            AppLog.w(e.message.orEmpty())
            emptyList()
        }
        // Noted afterwards, so that a request cut off by scrolling on can be made again.
        listingAskedAt[channelId] = clock()
        if (fresh.isEmpty()) return false
        cache.deleteProgrammes(channelId, now - STALE_SECONDS)
        cache.insertProgrammes(fresh.map { ProgrammeRow(channelId, it.start, it.stop, it.title, it.description) })
        return true
    }

    suspend fun markWatched(channelId: String) = change(Unit) { owner ->
        val now = clock()
        entries.put(vault.row(owner, Lists.RECENT, channelId, now, RecentRow.serializer(), RecentRow(channelId, now)))
    }

    /** Adds to My List, or removes if already there. Returns true if it is now saved. */
    suspend fun toggleSaved(kind: Kind, id: String, name: String, image: String, payload: String = ""): Boolean =
        change(false) { owner ->
            val key = savedKey(kind, id)
            if (entries.row(owner, Lists.SAVED, vault.id(key)) != null) {
                entries.remove(owner, Lists.SAVED, vault.id(key))
                false
            } else {
                val row = SavedRow(key, kind.api, id, name, image, payload, clock())
                entries.put(vault.row(owner, Lists.SAVED, key, row.addedAt, SavedRow.serializer(), row))
                true
            }
        }

    suspend fun toggleSaved(title: Title) =
        toggleSaved(title.kind, title.id, title.name, title.poster, Json.encodeToString(Title.serializer(), title))

    suspend fun progressFor(key: String): ProgressRow? = change(null) { owner ->
        entries.row(owner, Lists.PROGRESS, vault.id(key))?.let { read(it, ProgressRow.serializer()) }
    }

    /** Remembers the position, or forgets it once the end is reached. */
    suspend fun saveProgress(row: ProgressRow) = change(Unit) { owner ->
        if (Rules.isFinished(row.positionMs, row.durationMs)) {
            entries.remove(owner, Lists.PROGRESS, vault.id(row.key))
        } else if (Rules.canResume(row.positionMs, row.durationMs)) {
            val now = clock()
            val saved = row.copy(updatedAt = now)
            entries.put(vault.row(owner, Lists.PROGRESS, row.key, now, ProgressRow.serializer(), saved))
        }
    }

    private companion object {
        const val OWNER = "owner"
        const val CHANNELS_AT = "channelsAt"
        const val CHANNELS_FRESH_MS = 24 * 3600_000L
        const val RECENT_LIMIT = 20
        const val PROGRESS_LIMIT = 30
        const val SEARCH_LIMIT = 100
        const val GUIDE_RETRY_MS = 10 * 60_000L
        const val LISTING_SIZE = 24
        const val STALE_SECONDS = 6 * 3600L
    }
}

/** The title stored with a My List or Continue Watching entry. */
fun storedTitle(payload: String): Title? =
    runCatching { Json.decodeFromString(Title.serializer(), payload) }.getOrNull()
