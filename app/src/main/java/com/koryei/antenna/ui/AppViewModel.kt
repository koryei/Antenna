package com.koryei.antenna.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.AntennaApp
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.data.Rules
import com.koryei.antenna.data.storedTitle
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.player.CaptionState
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.player.StreamPlayer
import com.koryei.antenna.portal.Category
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Episode
import com.koryei.antenna.portal.Kind
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.PortalUrl
import com.koryei.antenna.portal.Programme
import com.koryei.antenna.portal.Season
import com.koryei.antenna.portal.Template
import com.koryei.antenna.portal.Title
import com.koryei.antenna.settings.PortalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

sealed interface Route {
    val key: String

    data object Home : Route { override val key = "home" }
    data class Live(val categoryId: String = "") : Route { override val key = "live:$categoryId" }
    data object Movies : Route { override val key = "movies" }
    data object Shows : Route { override val key = "shows" }
    data object MyList : Route { override val key = "mylist" }
    data object Search : Route { override val key = "search" }
    data class Details(val title: Title) : Route { override val key = "details:${title.kind.api}:${title.id}" }
    data object Settings : Route { override val key = "settings" }
}

sealed interface Connection {
    data object Connecting : Connection
    data object Online : Connection
    data class Failed(val message: String) : Connection
}

/** What the player is showing. */
sealed interface Playable {
    /** A live channel, with the list that up and down move through. */
    data class Live(val channel: Channel, val zapList: List<Channel>) : Playable

    data class Video(
        val title: Title,
        val episodeName: String,
        val cmd: String,
        val series: String,
        val seasonId: String,
        val episodeId: String,
        val startMs: Long,
    ) : Playable {
        val key: String get() = videoKey(title, seasonId, series.ifEmpty { episodeId })
    }
}

fun videoKey(title: Title, seasonId: String = "", episode: String = ""): String =
    if (title.kind == Kind.SERIES) "series:${title.id}:$seasonId:$episode" else "vod:${title.id}"

data class AppState(
    val ready: Boolean = false,
    val settings: PortalSettings = PortalSettings(),
    val stack: List<Route> = listOf(Route.Home),
    val connection: Connection = Connection.Connecting,
    val playing: Playable? = null,
    val status: PlayerStatus = PlayerStatus.Loading,
    val audioWarning: String? = null,
    val nowNext: Pair<Programme?, Programme?> = null to null,
    val captions: CaptionState = CaptionState(),
) {
    val route: Route get() = stack.last()
}

data class Catalogue(
    val liveCategories: List<Category> = emptyList(),
    val movieCategories: List<Category> = emptyList(),
    val seriesCategories: List<Category> = emptyList(),
    val channels: List<Channel> = emptyList(),
)

/** One category's movies or series, loaded a page at a time. */
data class Shelf(
    val items: List<Title> = emptyList(),
    val page: Int = 0,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
)

data class SeriesState(
    val seriesId: String = "",
    val seasons: List<Season>? = null,
    val selected: Int = 0,
    val episodes: List<Episode>? = null,
    val error: String? = null,
)

data class SearchState(
    val query: String = "",
    val channels: List<Channel> = emptyList(),
    val movies: List<Title> = emptyList(),
    val shows: List<Title> = emptyList(),
    val searching: Boolean = false,
)

@UnstableApi
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AntennaApp
    private val library = app.library

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private fun <T> Flow<T>.shared(initial: T) = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    val catalogue: StateFlow<Catalogue> = combine(
        library.categories(Kind.LIVE), library.categories(Kind.MOVIE), library.categories(Kind.SERIES),
        library.channels,
    ) { live, movies, series, channels ->
        Catalogue(live.filter { it.id != "*" }, movies, series, channels)
    }.shared(Catalogue())

    val saved = library.saved.shared(emptyList())
    val recents = library.recents.shared(emptyList())
    val progress = library.progress.shared(emptyList())

    private val _shelves = MutableStateFlow<Map<String, Shelf>>(emptyMap())
    val shelves: StateFlow<Map<String, Shelf>> = _shelves.asStateFlow()

    private val _series = MutableStateFlow(SeriesState())
    val series: StateFlow<SeriesState> = _series.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    val stream = StreamPlayer(application, app.http).also { stream ->
        stream.onStatus = ::onPlayerStatus
        stream.onAudioWarning = { warning -> _state.update { it.copy(audioWarning = warning) } }
        stream.onCaptions = { captions -> _state.update { it.copy(captions = captions) } }
    }

    private var client: PortalClient? = null
    private var connectedWith: PortalSettings? = null
    private var connectJob: Job? = null
    private var playJob: Job? = null
    private var progressJob: Job? = null
    private var guideJob: Job? = null
    private var searchJob: Job? = null
    private var seriesJob: Job? = null
    private val shelfRequests = Semaphore(2)

    init {
        viewModelScope.launch {
            val settings = app.settingsStore.data.first()
            _state.update {
                it.copy(
                    ready = true,
                    settings = settings,
                    stack = if (settings.isComplete) listOf(Route.Home) else listOf(Route.Settings),
                )
            }
            if (settings.isComplete) connect()
        }
    }

    // Navigation

    fun open(route: Route) {
        _state.update { current ->
            val stack = when (route) {
                // Tabs replace each other; Back from any of them returns Home.
                Route.Home -> listOf(Route.Home)
                is Route.Details, Route.Settings -> current.stack + route
                else -> listOf(Route.Home, route)
            }
            current.copy(stack = stack)
        }
        if (route is Route.Details && route.title.kind == Kind.SERIES) loadSeries(route.title)
    }

    fun back(): Boolean {
        val stack = state.value.stack
        if (stack.size <= 1) return false
        _state.update { it.copy(stack = stack.dropLast(1)) }
        return true
    }

    // Settings and connection

    fun saveSettings(change: (PortalSettings) -> PortalSettings) {
        _state.update { it.copy(settings = change(it.settings)) }
        viewModelScope.launch { app.settingsStore.updateData { state.value.settings } }
    }

    fun finishSettings() {
        val settings = state.value.settings
        if (!settings.isComplete) return
        if (connectedWith != settings || state.value.connection is Connection.Failed) connect()
        open(Route.Home)
    }

    fun connect() {
        val settings = state.value.settings
        connectJob?.cancel()
        connectedWith = settings
        _shelves.value = emptyMap()
        _series.value = SeriesState()
        _search.value = SearchState()
        _state.update { it.copy(connection = Connection.Connecting) }
        connectJob = viewModelScope.launch {
            attempt("load") {
                val portal = PortalClient(settings, app.http).also { client = it }
                library.adopt("${PortalUrl.normalize(settings.portalUrl)?.load} ${settings.mac}".hashCode().toString())
                portal.connect()
                library.refreshLive(portal)
                _state.update { it.copy(connection = Connection.Online) }
                // Live TV works without these, so a portal with no films is not an error.
                for (kind in listOf(Kind.MOVIE, Kind.SERIES)) attempt("categories") {
                    library.refreshCategories(portal, kind)
                }
            }.onFailure { error ->
                _state.update { it.copy(connection = Connection.Failed(error.message.orEmpty())) }
            }
        }
    }

    // Movies and series

    fun shelfKey(kind: Kind, categoryId: String) = "${kind.api}:$categoryId"

    /** Loads the next page of a category, if there is one and nothing is already loading it. */
    fun loadShelf(kind: Kind, categoryId: String) {
        val portal = client ?: return
        val key = shelfKey(kind, categoryId)
        val shelf = _shelves.value[key] ?: Shelf()
        if (shelf.loading || !shelf.hasMore) return
        _shelves.update { it + (key to shelf.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = shelfRequests.withPermit {
                attempt("get_ordered_list") { portal.titles(kind, categoryId, shelf.page + 1) }
            }
            _shelves.update { shelves ->
                val current = shelves[key] ?: return@update shelves
                shelves + (key to result.fold(
                    onSuccess = { page ->
                        current.copy(
                            items = (current.items + page.items).distinctBy { it.id },
                            page = page.page,
                            hasMore = page.hasMore,
                            loading = false,
                        )
                    },
                    onFailure = { current.copy(loading = false, hasMore = false, error = it.message) },
                ))
            }
        }
    }

    private fun loadSeries(title: Title) {
        seriesJob?.cancel()
        _series.value = SeriesState(seriesId = title.id)
        val portal = client ?: return
        seriesJob = viewModelScope.launch {
            attempt("seasons") {
                // Some portals list a show under movies with its episode numbers on the item.
                portal.seasons(title.id).ifEmpty {
                    if (title.episodeNumbers.isEmpty()) emptyList()
                    else listOf(Season(title.id, "Episodes", title.cmd, title.episodeNumbers))
                }
            }.onSuccess { seasons ->
                _series.update { it.copy(seasons = seasons) }
                val lastSeason = progress.value.firstOrNull { it.titleId == title.id }?.seasonId
                selectSeason(seasons.indexOfFirst { it.id == lastSeason }.coerceAtLeast(0))
            }.onFailure { error -> _series.update { it.copy(error = error.message) } }
        }
    }

    fun selectSeason(index: Int) {
        val portal = client ?: return
        val current = _series.value
        val season = current.seasons?.getOrNull(index) ?: return
        _series.update { it.copy(selected = index, episodes = null, error = null) }
        viewModelScope.launch {
            val result = attempt("episodes") { portal.episodes(current.seriesId, season) }
            _series.update {
                if (it.seriesId != current.seriesId || it.selected != index) it
                else it.copy(episodes = result.getOrNull(), error = result.exceptionOrNull()?.message)
            }
        }
    }

    fun toggleSaved(title: Title) = viewModelScope.launch {
        announce(library.toggleSaved(title), title.name)
    }

    fun toggleSaved(channel: Channel) = viewModelScope.launch {
        announce(library.toggleSaved(Kind.LIVE, channel.id, channel.name, channel.logo), channel.name)
    }

    private fun announce(saved: Boolean, name: String) {
        val message = if (saved) "Added to My List: $name" else "Removed from My List: $name"
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    }

    // Guide

    /** Shows now and next for [channelId], after focus or zapping has rested on it. */
    fun showGuide(channelId: String, settleMs: Long = 400) {
        guideJob?.cancel()
        _state.update { it.copy(nowNext = null to null) }
        guideJob = viewModelScope.launch {
            delay(settleMs)
            val guide = library.nowAndNext(client, channelId)
            _state.update { it.copy(nowNext = guide) }
        }
    }

    // Search

    fun setQuery(query: String) {
        searchJob?.cancel()
        _search.update { it.copy(query = query, searching = query.isNotBlank()) }
        if (query.isBlank()) {
            _search.value = SearchState(query = query)
            return
        }
        searchJob = viewModelScope.launch {
            // Channels come from the local index, so they appear with every letter.
            val channels = library.searchChannels(query)
            _search.update { it.copy(channels = channels, movies = emptyList(), shows = emptyList()) }
            val portal = client
            if (portal == null || query.trim().length < 3) {
                _search.update { it.copy(searching = false) }
                return@launch
            }
            delay(600)
            val movies = attempt("search") { portal.titles(Kind.MOVIE, "*", 1, query.trim()).items }
            _search.update { it.copy(movies = movies.getOrDefault(emptyList())) }
            val shows = attempt("search") { portal.titles(Kind.SERIES, "*", 1, query.trim()).items }
            _search.update { it.copy(shows = shows.getOrDefault(emptyList()), searching = false) }
        }
    }

    // Playback

    fun playChannel(channel: Channel, zapList: List<Channel>, settleMs: Long = 0) {
        start(Playable.Live(channel, zapList))
        showGuide(channel.id, settleMs)
        playJob = viewModelScope.launch {
            delay(settleMs)
            val portal = client ?: return@launch
            link { portal.createLink(channel.cmd) }?.let { url ->
                play(url, 0)
                library.markWatched(channel.id)
            }
        }
    }

    /** Up and down in the player. create_link waits until the presses stop. */
    fun zap(delta: Int) {
        val live = state.value.playing as? Playable.Live ?: return
        val index = live.zapList.indexOfFirst { it.id == live.channel.id }
        val next = Rules.neighbour(live.zapList, index, delta) ?: return
        playChannel(next, live.zapList, settleMs = 450)
    }

    fun playVideo(video: Playable.Video) {
        start(video)
        playJob = viewModelScope.launch {
            val portal = client ?: return@launch
            link {
                val cmd = video.cmd.ifEmpty {
                    if (video.title.kind == Kind.SERIES) {
                        portal.fileCmd(Kind.SERIES, video.title.id, video.seasonId, video.episodeId)
                    } else {
                        portal.fileCmd(Kind.MOVIE, video.title.id)
                    }
                }
                portal.createLink(cmd, video.title.kind, video.series)
            }?.let { url -> play(url, video.startMs) }
        }
    }

    fun playMovie(title: Title, fromStart: Boolean = false) {
        val position = progress.value.firstOrNull { it.key == videoKey(title) }?.positionMs ?: 0
        playVideo(Playable.Video(title, "", title.cmd, "", "", "", if (fromStart) 0 else position))
    }

    fun playEpisode(title: Title, season: Season, episode: Episode) {
        val key = videoKey(title, season.id, episode.series.ifEmpty { episode.id })
        val position = progress.value.firstOrNull { it.key == key }?.positionMs ?: 0
        val name = "${season.name} · ${episode.name}"
        playVideo(Playable.Video(title, name, episode.cmd, episode.series, season.id, episode.id, position))
    }

    fun resume(row: ProgressRow) {
        val title = storedTitle(row.payload) ?: return
        val episodeId = row.key.substringAfterLast(':')
        playVideo(
            Playable.Video(title, row.episode, row.cmd, row.series, row.seasonId, episodeId, row.positionMs),
        )
    }

    fun retry() {
        when (val playing = state.value.playing) {
            is Playable.Live -> playChannel(playing.channel, playing.zapList)
            is Playable.Video -> playVideo(playing.copy(startMs = maxOf(playing.startMs, stream.player.currentPosition)))
            null -> Unit
        }
    }

    fun stopPlayback() {
        rememberPosition()
        playJob?.cancel()
        progressJob?.cancel()
        stream.releaseItem()
        _state.update { it.copy(playing = null, audioWarning = null) }
    }

    /** Releases the current item before anything else is asked of the portal. */
    private fun start(playable: Playable) {
        rememberPosition()
        playJob?.cancel()
        progressJob?.cancel()
        stream.releaseItem()
        _state.update { it.copy(playing = playable, status = PlayerStatus.Loading, audioWarning = null) }
    }

    private suspend fun link(block: suspend () -> String): String? =
        attempt("create_link", block)
            .onFailure { e -> _state.update { it.copy(status = PlayerStatus.Failed(e.message.orEmpty())) } }
            .getOrNull()

    private fun play(url: String, fromMs: Long) {
        val settings = state.value.settings
        stream.play(url, Template(settings, System::currentTimeMillis).fill(settings.userAgent), settings.language, fromMs)
        progressJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                rememberPosition()
            }
        }
    }

    private fun rememberPosition() {
        val video = state.value.playing as? Playable.Video ?: return
        val duration = stream.player.duration
        val position = stream.player.currentPosition
        if (duration <= 0 || position <= 0) return
        val row = ProgressRow(
            key = video.key,
            kind = video.title.kind.api,
            titleId = video.title.id,
            name = video.title.name,
            episode = video.episodeName,
            image = video.title.poster,
            payload = kotlinx.serialization.json.Json.encodeToString(Title.serializer(), video.title),
            cmd = video.cmd,
            series = video.series,
            seasonId = video.seasonId,
            positionMs = position,
            durationMs = duration,
            updatedAt = 0,
        )
        viewModelScope.launch { library.saveProgress(row) }
    }

    private fun onPlayerStatus(status: PlayerStatus) {
        if (status == PlayerStatus.Ended) {
            if (state.value.playing is Playable.Video) {
                stopPlayback()
            } else {
                AppLog.w("playback ended: the server closed the stream")
                _state.update { it.copy(status = PlayerStatus.Failed("The stream ended")) }
            }
        } else {
            _state.update { it.copy(status = status) }
        }
    }

    private suspend fun <T> attempt(what: String, block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: PortalException) {
        AppLog.e(e.message.orEmpty())
        Result.failure(e)
    } catch (e: Exception) {
        AppLog.e("$what failed unexpectedly", e)
        Result.failure(IllegalStateException("$what failed: ${e.javaClass.simpleName}"))
    }

    override fun onCleared() {
        stream.release()
    }
}
