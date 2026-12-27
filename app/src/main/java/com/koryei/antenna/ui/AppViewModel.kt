package com.koryei.antenna.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.AntennaApp
import com.koryei.antenna.data.CheckLine
import com.koryei.antenna.data.ConnectionCheck
import com.koryei.antenna.data.Episodes
import com.koryei.antenna.data.Fault
import com.koryei.antenna.data.Faults
import com.koryei.antenna.data.ProgressRow
import com.koryei.antenna.data.RetryBudget
import com.koryei.antenna.data.Rules
import com.koryei.antenna.data.awaitRetry
import com.koryei.antenna.data.storedTitle
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.log.Redactor
import com.koryei.antenna.net.awaitNetwork
import com.koryei.antenna.net.isOnline
import com.koryei.antenna.net.localAddress
import com.koryei.antenna.player.AudioState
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
import com.koryei.antenna.portal.hasEpisodes
import com.koryei.antenna.settings.Opening
import com.koryei.antenna.settings.PortalSettings
import com.koryei.antenna.settings.WelcomePreference
import com.koryei.antenna.setup.SetupServer
import com.koryei.antenna.update.Installer
import com.koryei.antenna.update.Release
import com.koryei.antenna.update.Releases
import com.koryei.antenna.update.UpdatePreference
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
    data object Check : Route { override val key = "check" }
    data object Phone : Route { override val key = "phone" }
    data object Guide : Route { override val key = "guide" }
    data object Walkthrough : Route { override val key = "walkthrough" }
    data object Credits : Route { override val key = "credits" }
}

sealed interface Connection {
    data class Connecting(val note: String = "Connecting to your portal…") : Connection
    data object Online : Connection
    /** [detail] is the technical reason, for whoever helps the viewer. */
    data class Failed(val message: String, val detail: String = "") : Connection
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
    if (title.hasEpisodes) "series:${title.id}:$seasonId:$episode" else "vod:${title.id}"

data class AppState(
    val ready: Boolean = false,
    /** The saved settings cannot be unlocked at the moment. */
    val locked: Boolean = false,
    val settings: PortalSettings = PortalSettings(),
    val stack: List<Route> = listOf(Route.Home),
    val connection: Connection = Connection.Connecting(),
    val playing: Playable? = null,
    val status: PlayerStatus = PlayerStatus.Loading,
    val audioWarning: String? = null,
    val nowNext: Pair<Programme?, Programme?> = null to null,
    val captions: CaptionState = CaptionState(),
    val audio: AudioState = AudioState(),
    /** The intro, while it is over the app. */
    val opening: Opening? = null,
) {
    val route: Route get() = stack.last()
}

data class Catalogue(
    val liveCategories: List<Category> = emptyList(),
    val movieCategories: List<Category> = emptyList(),
    val seriesCategories: List<Category> = emptyList(),
    val index: ChannelIndex = ChannelIndex(),
) {
    val channels: List<Channel> get() = index.all
}

/** The channel list, looked up once for every screen: a provider can list tens of thousands. */
class ChannelIndex(val all: List<Channel> = emptyList()) {
    val byId: Map<String, Channel> = all.associateBy { it.id }
    val byGenre: Map<String, List<Channel>> = all.groupBy { it.genreId }
}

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

/** [url] is empty when nothing is listening. */
data class PhoneState(val url: String = "", val pin: String = "", val message: String = "")

/** Where the update question has got to. */
sealed interface UpdateState {
    data object Hidden : UpdateState
    data object AskCheck : UpdateState
    data object Checking : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Message(val text: String) : UpdateState
}

data class CheckState(val lines: List<CheckLine> = emptyList(), val running: Boolean = false)

data class SearchState(
    val query: String = "",
    val channels: List<Channel> = emptyList(),
    val movies: List<Title> = emptyList(),
    val shows: List<Title> = emptyList(),
    val searching: Boolean = false,
)

/** How long a channel must be on to count as watched. */
private const val WATCHED_MS = 5_000L

private const val DAY_MS = 24 * 3600_000L
private const val ASK_AFTER_LATER_MS = 3 * DAY_MS
private const val ASK_AFTER_CHECK_MS = 7 * DAY_MS

private const val COUNTDOWN_SECONDS = 10
private const val MAX_UNATTENDED = 3

/** How many channels' guide listings are held in memory. */
private const val MOST_LISTINGS = 200

/** How long a phone setup code stays good. */
private const val PHONE_SETUP_MS = 10 * 60_000L

@UnstableApi
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AntennaApp
    private val library = app.library
    private val welcome = WelcomePreference(app)

    // Decided here and now, so the first thing drawn is already the intro.
    private val _state = MutableStateFlow(AppState(opening = openingForThisStart()))
    val state: StateFlow<AppState> = _state.asStateFlow()

    private fun <T> Flow<T>.shared(initial: T) = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    val catalogue: StateFlow<Catalogue> = combine(
        library.categories(Kind.LIVE), library.categories(Kind.MOVIE), library.categories(Kind.SERIES),
        // Indexed on the thread the list is read on, not the screen's.
        library.channels.map(::ChannelIndex).flowOn(Dispatchers.Default),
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

    private val _phone = MutableStateFlow(PhoneState())
    val phone: StateFlow<PhoneState> = _phone.asStateFlow()
    private var setupServer: SetupServer? = null
    private var setupTimeout: Job? = null

    private val updatePreference = UpdatePreference(app)
    private var updateJob: Job? = null
    private val _update = MutableStateFlow<UpdateState>(UpdateState.Hidden)
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    private val _updateChecks = MutableStateFlow(updatePreference.enabled)
    val updateChecks: StateFlow<Boolean> = _updateChecks.asStateFlow()
    val version: String = Installer.installedVersion(app)

    private val _sound = MutableStateFlow(welcome.sound)
    /** Whether the intro and the walkthrough are heard. */
    val sound: StateFlow<Boolean> = _sound.asStateFlow()

    private val _check = MutableStateFlow(CheckState())
    val check: StateFlow<CheckState> = _check.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    val stream = StreamPlayer(application, app.http).also { stream ->
        stream.onStatus = ::onPlayerStatus
        stream.onAudioWarning = { warning -> _state.update { it.copy(audioWarning = warning) } }
        stream.onCaptions = { captions -> _state.update { it.copy(captions = captions) } }
        stream.onAudio = { audio -> _state.update { it.copy(audio = audio) } }
    }

    private var client: PortalClient? = null
    /** Set at launch when the viewer asked for it; cleared as soon as they do anything else. */
    private var openLastPending = false
    private var connectedWith: PortalSettings? = null
    private var connectJob: Job? = null
    private var playJob: Job? = null
    private var progressJob: Job? = null
    private var guideJob: Job? = null
    private var listingJob: Job? = null
    private val _listings = MutableStateFlow<Map<String, List<Programme>>>(emptyMap())
    /** What the guide grid has read so far, by channel. */
    val listings: StateFlow<Map<String, List<Programme>>> = _listings.asStateFlow()
    private var searchJob: Job? = null
    private var seriesJob: Job? = null
    private var steadyJob: Job? = null
    private var upNext: Playable.Video? = null
    /** Episodes started by the countdown since a button was last pressed. */
    private var unattended = 0
    private val budget = RetryBudget(SystemClock::elapsedRealtime)
    private val network: suspend () -> Unit = { awaitNetwork(app) }
    private val shelfRequests = Semaphore(2)

    init {
        Installer.clear(app, olderThanMs = 3600_000L)
        viewModelScope.launch {
            val settings = savedSettings()
            _state.update {
                it.copy(
                    ready = true,
                    settings = settings,
                    stack = firstScreens(settings),
                )
            }
            openLastPending = settings.openLastChannel
            if (settings.isComplete) connect()
        }
    }

    /** A new install is shown round first; anyone who has set the app up already knows it. */
    private fun firstScreens(settings: PortalSettings): List<Route> = when {
        settings.isComplete -> listOf(Route.Home)
        welcome.walkthroughSeen -> listOf(Route.Settings)
        else -> listOf(Route.Settings, Route.Walkthrough)
    }

    // The intro and the walkthrough

    /** Once for each start of the app, so coming back to it never replays the intro. */
    private fun openingForThisStart(): Opening? {
        if (app.opened) return null
        app.opened = true
        return welcome.opening()
    }

    /** The intro's first picture is on the screen. */
    fun openingShown() {
        if (state.value.opening == Opening.Full) welcome.fullIntroShown()
    }

    /** A key was pressed, or the intro is over: it fades out. */
    fun leaveOpening() = _state.update { if (it.opening == null) it else it.copy(opening = Opening.Leaving) }

    fun endOpening() = _state.update { it.copy(opening = null) }

    fun leaveWalkthrough() {
        welcome.walkthroughSeen = true
        back()
    }

    fun setSound(on: Boolean) {
        welcome.sound = on
        _sound.value = on
    }

    /**
     * Keeps trying until the Keystore lets the settings be read. Carrying on without them would show
     * an empty setup form, and saving that would replace what is stored.
     */
    private suspend fun savedSettings(): PortalSettings {
        var wait = 500L
        while (true) {
            try {
                return app.settingsStore.data.first()
            } catch (e: IOException) {
                _state.update { it.copy(locked = true) }
                delay(wait)
                wait = (wait * 2).coerceAtMost(10_000)
            }
        }
    }

    // Navigation

    fun open(route: Route) {
        openLastPending = false
        _state.update { current ->
            val stack = when (route) {
                // Tabs replace each other; Back from any of them returns Home.
                Route.Home -> listOf(Route.Home)
                is Route.Details, Route.Settings, Route.Check, Route.Phone, Route.Walkthrough, Route.Credits ->
                    current.stack + route
                else -> listOf(Route.Home, route)
            }
            current.copy(stack = stack)
        }
        if (route is Route.Details && route.title.hasEpisodes) loadSeries(route.title)
        if (route == Route.Check) runCheck()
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
        viewModelScope.launch {
            // The Keystore can refuse for a moment; that must not close the app.
            attempt("save settings") { app.settingsStore.updateData { state.value.settings } }.onFailure {
                Toast.makeText(app, "Couldn't save your settings. Change them again to retry.", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun finishSettings() {
        val settings = state.value.settings
        if (!settings.isComplete) return
        // The start-up choice is not a portal detail, so changing it does not reconnect.
        val changed = connectedWith?.copy(openLastChannel = settings.openLastChannel) != settings
        if (changed || state.value.connection is Connection.Failed) connect()
        open(Route.Home)
    }

    /** "Reload channels" in Settings: a new copy of the list, however recent the stored one is. */
    fun reloadChannels() {
        // Nothing on the Settings page changes while it happens, which invites pressing again.
        Toast.makeText(app, "Reloading channels…", Toast.LENGTH_SHORT).show()
        connect(reload = true)
    }

    fun connect(reload: Boolean = false) {
        val settings = state.value.settings
        connectJob?.cancel()
        connectedWith = settings
        _shelves.value = emptyMap()
        _series.value = SeriesState()
        _search.value = SearchState()
        _state.update { it.copy(connection = Connection.Connecting()) }
        connectJob = viewModelScope.launch {
            // Separate from playback's: these tries never ask for a link.
            val tries = RetryBudget(SystemClock::elapsedRealtime)
            while (true) {
                val error = attempt("load") { load(settings, reload) }.exceptionOrNull() ?: break
                val dropped = error is PortalException && Faults.portal(error) is Fault.Dropped
                val again = dropped && awaitRetry(tries, network) { note, _ ->
                    _state.update { it.copy(connection = Connection.Connecting(note)) }
                }
                if (!again) {
                    // Shown on screen, where it may be photographed and passed on.
                    val detail = Redactor.redact(error.message.orEmpty())
                    val failed = if (error is PortalException) Connection.Failed(Faults.signIn(error), detail) else Connection.Failed(detail)
                    _state.update { it.copy(connection = failed) }
                    break
                }
            }
        }
    }

    private suspend fun load(settings: PortalSettings, reload: Boolean) {
        listingJob?.cancel()
        _listings.value = emptyMap()
        val portal = PortalClient(settings, app.http).also { client = it }
        app.imageUserAgent = Template(settings, System::currentTimeMillis).fill(settings.userAgent)
        library.adopt("${PortalUrl.normalize(settings.portalUrl)?.load} ${settings.mac}".hashCode().toString())
        portal.connect()
        // Never under the intro: many television chips can decode only one video at a time.
        if (openLastPending) viewModelScope.launch {
            state.first { it.opening == null }
            openLast()
        }
        library.refreshLive(portal, reload)
        // A row that asked during a failed try is asked again now that the portal answers.
        _shelves.update { shelves -> shelves.filterValues { it.error == null } }
        _state.update { it.copy(connection = Connection.Online) }
        // Live TV works without these, so a portal with no films is not an error.
        for (kind in listOf(Kind.MOVIE, Kind.SERIES)) attempt("categories") {
            library.refreshCategories(portal, kind)
        }
    }

    /** Starts the channel watched last time, if the viewer is still waiting on the first screen. */
    private suspend fun openLast() {
        if (!openLastPending) return
        openLastPending = false
        val channels = library.channels.first()
        val last = Rules.lastChannel(library.recents.first().map { it.channelId }, "", channels) ?: return
        if (state.value.playing == null && state.value.stack == listOf(Route.Home)) playChannel(last, channels)
    }

    fun startPhoneSetup() {
        stopPhoneSetup()
        val address = localAddress(app)
        if (address == null) {
            _phone.value = PhoneState(message = "Connect the TV to your network first, or type on the TV.")
            return
        }
        val pin = "%06d".format(Locale.US, SecureRandom().nextInt(1_000_000))
        val server = try {
            SetupServer(address, pin, state.value.settings, { outcome ->
                viewModelScope.launch { onPhoneSetup(outcome) }
            })
        } catch (e: IOException) {
            AppLog.e("phone setup could not listen", e)
            _phone.value = PhoneState(message = "Phone setup could not start. Type on the TV instead.")
            return
        }
        setupServer = server
        _phone.value = PhoneState(server.url, pin)
        setupTimeout = viewModelScope.launch {
            delay(PHONE_SETUP_MS)
            stopPhoneSetup()
            _phone.value = PhoneState(message = "The code expired.")
        }
    }

    fun stopPhoneSetup() {
        setupTimeout?.cancel()
        setupServer?.close()
        setupServer = null
        _phone.value = PhoneState()
    }

    private fun onPhoneSetup(outcome: SetupServer.Outcome) {
        stopPhoneSetup()
        when (outcome) {
            SetupServer.Outcome.LockedOut -> _phone.value = PhoneState(message = "Too many wrong PINs.")
            is SetupServer.Outcome.Received -> {
                saveSettings(outcome.apply)
                Toast.makeText(app, "Received from your phone", Toast.LENGTH_LONG).show()
                finishSettings()
            }
        }
    }

    fun runCheck() {
        if (_check.value.running) return
        _check.value = CheckState(running = true)
        fun add(line: CheckLine) {
            AppLog.i("check: $line")
            _check.update { it.copy(lines = it.lines + line) }
        }
        viewModelScope.launch {
            val version = app.packageManager.getPackageInfo(app.packageName, 0).versionName
            add(
                CheckLine(
                    null, "App",
                    "Antenna $version on ${Build.MANUFACTURER} ${Build.MODEL}, " +
                        "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                ),
            )
            attempt("check") {
                val channelIds = library.channels.first().map { it.id }
                ConnectionCheck(state.value.settings, app.http).run(isOnline(app), channelIds, ::add)
            }.onFailure { add(CheckLine(false, "Check", "could not finish")) }
            _check.update { it.copy(running = false) }
        }
    }

    // Movies and series

    fun shelfKey(kind: Kind, categoryId: String) = "${kind.api}:$categoryId"

    fun retryShelf(kind: Kind, categoryId: String) {
        val key = shelfKey(kind, categoryId)
        _shelves.update { shelves ->
            val shelf = shelves[key] ?: return@update shelves
            shelves + (key to shelf.copy(hasMore = true, error = null))
        }
        loadShelf(kind, categoryId)
    }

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

    private fun loadSeries(title: Title, seasonId: String? = null) {
        seriesJob?.cancel()
        _series.value = SeriesState(seriesId = title.id)
        val portal = client ?: return
        seriesJob = viewModelScope.launch {
            attempt("seasons") { seasonsOf(portal, title) }.onSuccess { seasons ->
                _series.update { it.copy(seasons = seasons) }
                val lastSeason = seasonId ?: progress.value.firstOrNull { it.titleId == title.id }?.seasonId
                selectSeason(seasons.indexOfFirst { it.id == lastSeason }.coerceAtLeast(0))
            }.onFailure { error -> _series.update { it.copy(error = error.message) } }
        }
    }

    /** The episode list for whatever is playing, fetched only when the viewer opens it. No link is asked for. */
    fun openEpisodes() {
        val video = state.value.playing as? Playable.Video ?: return
        if (!video.title.hasEpisodes) return
        val seasons = _series.value.takeIf { it.seriesId == video.title.id }?.seasons
        when {
            seasons == null -> loadSeries(video.title, video.seasonId)
            seasons.getOrNull(_series.value.selected)?.id != video.seasonId ->
                selectSeason(seasons.indexOfFirst { it.id == video.seasonId }.coerceAtLeast(0))
        }
    }

    fun switchEpisode(episode: Episode) {
        val video = state.value.playing as? Playable.Video ?: return
        val season = _series.value.seasons?.getOrNull(_series.value.selected) ?: return
        playEpisode(video.title, season, episode)
    }

    /** Some portals list a show under movies with its episode numbers on the item. */
    private suspend fun seasonsOf(portal: PortalClient, title: Title): List<Season> {
        val listed =
            if (title.episodeNumbers.isEmpty()) emptyList()
            else listOf(Season(title.id, "Episodes", title.cmd, title.episodeNumbers))
        // A movie's ID means nothing to the series library, so what came on the item is all there is.
        if (title.kind == Kind.MOVIE) return listed
        return portal.seasons(title.id).ifEmpty { listed }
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
                // Listed in the order they will play, whatever order the portal sent them in.
                else it.copy(episodes = result.getOrNull()?.let(Episodes::ordered), error = result.exceptionOrNull()?.message)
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

    /** Fills the guide's visible rows: the cache at once, then the portal, one channel at a time. */
    fun loadListings(channelIds: List<String>, from: Long, until: Long) {
        listingJob?.cancel()
        listingJob = viewModelScope.launch {
            suspend fun show(ids: List<String>) {
                val read = ids.associateWith { library.listing(it, from) }
                // Scrolling through thousands of channels must not keep them all, only those on screen.
                _listings.update { kept ->
                    (if (kept.size > MOST_LISTINGS) kept.filterKeys { it in channelIds } else kept) + read
                }
            }
            show(channelIds)
            val portal = client ?: return@launch
            delay(600)
            channelIds.forEach { if (library.refreshListing(portal, it, until)) show(listOf(it)) }
        }
    }

    // Updates

    /** Asks whether to check, if it is time to. Nothing is sent until the viewer says so. */
    fun offerUpdateCheck() {
        if (_update.value != UpdateState.Hidden || !updatePreference.enabled) return
        // Not the first thing a new viewer meets: a fresh install is as new as it will be for a while.
        if (!updatePreference.scheduled) updatePreference.nextAsk = System.currentTimeMillis() + ASK_AFTER_CHECK_MS
        if (System.currentTimeMillis() < updatePreference.nextAsk) return
        _update.value = UpdateState.AskCheck
    }

    /** [asked] is true from Settings, where a skipped version is shown again. */
    fun checkForUpdate(asked: Boolean = false) {
        updateJob?.cancel()
        _update.value = UpdateState.Checking
        updatePreference.nextAsk = System.currentTimeMillis() + ASK_AFTER_CHECK_MS
        updateJob = viewModelScope.launch {
            val release = try {
                Releases.latest(app.http)
            } catch (e: IOException) {
                AppLog.e("update check failed", e)
                _update.value = UpdateState.Message("Could not check for updates. Try again later.")
                return@launch
            }
            _update.value = when {
                release != null && Releases.isNewer(release.version, version) &&
                    (asked || release.version != updatePreference.skipped) -> UpdateState.Available(release)
                else -> UpdateState.Message("You have the latest version ($version).")
            }
        }
    }

    fun installUpdate() {
        val release = (_update.value as? UpdateState.Available)?.release ?: return
        updateJob?.cancel()
        _update.value = UpdateState.Downloading(0)
        updateJob = viewModelScope.launch {
            Installer.clear(app)
            val file = File(Installer.folder(app), "antenna.apk")
            val problem = try {
                Releases.download(app.http, release, file) { percent ->
                    _update.update { if (it is UpdateState.Downloading) UpdateState.Downloading(percent) else it }
                }
                Installer.problemWith(app, file)
            } catch (e: IOException) {
                AppLog.e("update download failed", e)
                "The download did not finish. Try again later."
            }
            _update.value = if (problem != null) {
                file.delete()
                UpdateState.Message(problem)
            } else {
                try {
                    Installer.open(app, file)
                    UpdateState.Message(
                        "Choose Install on the next screen. If your Fire TV blocks it, allow Antenna under " +
                            "Settings → My Fire TV → Developer options → Install unknown apps.",
                    )
                } catch (e: ActivityNotFoundException) {
                    AppLog.e("no installer on this device", e)
                    UpdateState.Message("This device has no installer. Update with adb instead.")
                } catch (e: SecurityException) {
                    AppLog.e("the installer refused the download", e)
                    UpdateState.Message("This device would not open the download. Update with adb instead.")
                }
            }
        }
    }

    fun updateLater() {
        updatePreference.nextAsk = System.currentTimeMillis() + ASK_AFTER_LATER_MS
        closeUpdate()
    }

    fun skipUpdate() {
        (_update.value as? UpdateState.Available)?.let { updatePreference.skipped = it.release.version }
        closeUpdate()
    }

    fun turnOffUpdates() {
        setUpdateChecks(false)
        _update.value = UpdateState.Message("Update checks are off. You can turn them on in Settings.")
    }

    fun setUpdateChecks(on: Boolean) {
        updatePreference.enabled = on
        updatePreference.nextAsk = 0
        _updateChecks.value = on
    }

    fun closeUpdate() {
        updateJob?.cancel()
        _update.value = UpdateState.Hidden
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

    /** Left in the player: back to the channel watched before this one. */
    fun lastChannel() {
        val live = state.value.playing as? Playable.Live ?: return
        val channels = catalogue.value.channels
        val last = Rules.lastChannel(recents.value.map { it.channelId }, live.channel.id, channels) ?: return
        playChannel(last, live.zapList.takeIf { list -> list.any { it.id == last.id } } ?: channels)
    }

    fun playChannel(channel: Channel, zapList: List<Channel>, settleMs: Long = 0) {
        openLastPending = false
        val live = Playable.Live(channel, zapList)
        start(live)
        showGuide(channel.id, settleMs)
        playJob = viewModelScope.launch {
            delay(settleMs)
            request(live)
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
        playJob = viewModelScope.launch { request(video) }
    }

    fun playMovie(title: Title, fromStart: Boolean = false) {
        val position = progress.value.firstOrNull { it.key == videoKey(title) }?.positionMs ?: 0
        playVideo(Playable.Video(title, "", title.cmd, "", "", "", if (fromStart) 0 else position))
    }

    fun playEpisode(title: Title, season: Season, episode: Episode) = playVideo(episodeVideo(title, season, episode))

    private fun episodeVideo(title: Title, season: Season, episode: Episode): Playable.Video {
        val key = videoKey(title, season.id, episode.series.ifEmpty { episode.id })
        val position = progress.value.firstOrNull { it.key == key }?.positionMs ?: 0
        val name = "${season.name} · ${episode.name}"
        return Playable.Video(title, name, episode.cmd, episode.series, season.id, episode.id, position)
    }

    /** The episode after [finished], in this season or the first of the next. */
    private suspend fun episodeAfter(finished: Playable.Video): Playable.Video? {
        val portal = client ?: return null
        val title = finished.title
        return attempt("next episode") {
            val seasons = seasonsOf(portal, title)
            val at = seasons.indexOfFirst { it.id == finished.seasonId }
            if (at < 0) return@attempt null
            val here = Episodes.ordered(portal.episodes(title.id, seasons[at]))
            val playing = here.indexOfFirst { Episodes.matches(it, finished.episodeId, finished.series) }
            if (playing < 0) return@attempt null
            here.getOrNull(playing + 1)?.let { return@attempt episodeVideo(title, seasons[at], it) }
            val season = seasons.getOrNull(at + 1) ?: return@attempt null
            Episodes.ordered(portal.episodes(title.id, season)).firstOrNull()
                ?.let { episodeVideo(title, season, it) }
        }.getOrNull()
    }

    /** Counts down to the next episode. No link is asked for until it starts. */
    private fun offerNext(finished: Playable.Video) {
        rememberPosition()
        endAttempt()
        playJob?.cancel()
        upNext = null
        _state.update { it.copy(status = PlayerStatus.Loading) }
        playJob = viewModelScope.launch {
            val next = episodeAfter(finished)
            if (next == null) {
                stopPlayback()
                return@launch
            }
            upNext = next
            if (unattended >= MAX_UNATTENDED) {
                // Nobody has touched the remote for a while: wait rather than keep streaming.
                _state.update { it.copy(status = PlayerStatus.UpNext(next.episodeName, null)) }
                return@launch
            }
            for (seconds in COUNTDOWN_SECONDS downTo 1) {
                _state.update { it.copy(status = PlayerStatus.UpNext(next.episodeName, seconds)) }
                delay(1_000)
            }
            unattended++
            playVideo(next)
        }
    }

    /** OK during the countdown. */
    fun playNext() {
        val next = upNext ?: return
        upNext = null
        playVideo(next)
    }

    /** Any button in the player. */
    fun viewerPresent() {
        unattended = 0
    }

    fun resume(row: ProgressRow) {
        val title = storedTitle(row.payload) ?: return
        // Season and episode IDs may hold colons of their own. A film's row has no episode to find.
        val episodeId = row.key.substringAfter("series:${row.titleId}:${row.seasonId}:", "")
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
        endAttempt()
        unattended = 0
        _state.update { it.copy(playing = null, audioWarning = null) }
    }

    /** Releases the current item before anything else is asked of the portal. */
    private fun start(playable: Playable) {
        rememberPosition()
        endAttempt()
        playJob?.cancel()
        budget.clearRun()
        _state.update { it.copy(playing = playable, status = PlayerStatus.Loading, audioWarning = null) }
    }

    private fun endAttempt() {
        progressJob?.cancel()
        steadyJob?.cancel()
        stream.releaseItem()
    }

    /** Asks the portal for one link and plays it. */
    private suspend fun request(playable: Playable) {
        val portal = client ?: return
        val url = attempt("create_link") {
            when (playable) {
                is Playable.Live -> portal.createLink(playable.channel.cmd)
                is Playable.Video -> {
                    val cmd = playable.cmd.ifEmpty {
                        if (playable.title.kind == Kind.SERIES) {
                            portal.fileCmd(Kind.SERIES, playable.title.id, playable.seasonId, playable.episodeId)
                        } else {
                            portal.fileCmd(Kind.MOVIE, playable.title.id)
                        }
                    }
                    portal.createLink(cmd, playable.title.kind, playable.series)
                }
            }
        }.getOrElse { error ->
            val fault = (error as? PortalException)?.let(Faults::portal) ?: Fault.Final(error.message.orEmpty())
            recover(fault)
            return
        }
        play(url, (playable as? Playable.Video)?.startMs ?: 0)
        if (playable is Playable.Live) {
            // Channels passed while zapping, and ones that fail at once, do not count as watched.
            delay(WATCHED_MS)
            library.markWatched(playable.channel.id)
        }
    }

    /**
     * Playback stopped. After a dropped connection this waits for the network and asks for a new link,
     * within [RetryBudget]. A refusal, or anything a new link cannot fix, is shown and left alone.
     */
    private fun recover(fault: Fault) {
        var playing = state.value.playing ?: return
        val paused = !stream.player.playWhenReady
        val position = stream.player.currentPosition
        rememberPosition()
        endAttempt()
        playJob?.cancel()
        if (playing is Playable.Video && position > 0) {
            playing = playing.copy(startMs = position)
            _state.update { it.copy(playing = playing) }
        }
        fun giveUp(message: String) =
            _state.update { it.copy(status = PlayerStatus.Failed(Fault.Final(message))) }
        // A paused film is not worth a new link until someone is there to watch it.
        if (fault is Fault.Final || (playing is Playable.Video && paused)) {
            giveUp(fault.message)
            return
        }
        val target = playing
        playJob = viewModelScope.launch {
            val again = awaitRetry(budget, network) { note, offline ->
                _state.update { it.copy(status = PlayerStatus.Reconnecting(note, offline)) }
            }
            if (!again) {
                AppLog.w("reconnect: limit reached")
                giveUp("${fault.message}. Gave up after several tries")
                return@launch
            }
            _state.update { it.copy(status = PlayerStatus.Loading) }
            request(target)
        }
    }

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
        if (status != PlayerStatus.Playing) steadyJob?.cancel()
        when (status) {
            is PlayerStatus.Failed -> recover(status.fault)
            PlayerStatus.Ended -> when (val playing = state.value.playing) {
                is Playable.Video -> if (playing.title.hasEpisodes) offerNext(playing) else stopPlayback()
                is Playable.Live -> {
                    AppLog.w("playback ended: the server closed the stream")
                    recover(Fault.Dropped("The stream ended"))
                }
                null -> Unit
            }
            PlayerStatus.Playing -> {
                _state.update { it.copy(status = status) }
                if (steadyJob?.isActive != true) {
                    steadyJob = viewModelScope.launch {
                        delay(RetryBudget.STEADY_MS)
                        budget.clearRun()
                    }
                }
            }
            else -> _state.update { it.copy(status = status) }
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
        stopPhoneSetup()
        stream.release()
    }
}
