package com.koryei.antenna.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.koryei.antenna.AntennaApp
import com.koryei.antenna.log.AppLog
import com.koryei.antenna.player.LivePlayer
import com.koryei.antenna.player.PlayerStatus
import com.koryei.antenna.portal.Channel
import com.koryei.antenna.portal.Genre
import com.koryei.antenna.portal.PortalClient
import com.koryei.antenna.portal.PortalException
import com.koryei.antenna.portal.Template
import com.koryei.antenna.settings.PortalSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen { STARTING, SETTINGS, BROWSE, PLAYER }

sealed interface Catalogue {
    data object Loading : Catalogue
    data class Failed(val message: String) : Catalogue
    data class Ready(val genres: List<Genre>, val channels: List<Channel>) : Catalogue
}

data class UiState(
    val screen: Screen = Screen.STARTING,
    val settings: PortalSettings = PortalSettings(),
    val catalogue: Catalogue = Catalogue.Loading,
    val genreId: String = ALL_GENRES,
    val playing: Channel? = null,
    val lastPlayedId: String? = null,
    val playerStatus: PlayerStatus = PlayerStatus.Loading,
    val audioWarning: String? = null,
)

const val ALL_GENRES = "*"

@UnstableApi
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as AntennaApp
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val livePlayer = LivePlayer(application, app.http).also { live ->
        live.onStatus = { status -> _state.update { it.copy(playerStatus = status) } }
        live.onAudioWarning = { warning -> _state.update { it.copy(audioWarning = warning) } }
    }

    private var client: PortalClient? = null
    private var connectedWith: PortalSettings? = null
    private var loadJob: Job? = null
    private var playJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = app.settingsStore.data.first()
            _state.update { it.copy(settings = saved) }
            if (saved.isComplete) openBrowse() else openSettings()
        }
    }

    fun openSettings() {
        _state.update { it.copy(screen = Screen.SETTINGS) }
    }

    fun openBrowse() {
        val settings = state.value.settings
        _state.update { it.copy(screen = Screen.BROWSE) }
        if (connectedWith != settings || state.value.catalogue is Catalogue.Failed) reload()
    }

    fun saveSettings(change: (PortalSettings) -> PortalSettings) {
        _state.update { it.copy(settings = change(it.settings)) }
        viewModelScope.launch { app.settingsStore.updateData { state.value.settings } }
    }

    fun reload() {
        val settings = state.value.settings
        loadJob?.cancel()
        connectedWith = settings
        _state.update { it.copy(catalogue = Catalogue.Loading, genreId = ALL_GENRES, lastPlayedId = null) }
        loadJob = viewModelScope.launch {
            val result = attempt("load") {
                val portal = PortalClient(settings, app.http).also { client = it }
                portal.connect()
                val genres = portal.genres()
                val channels = portal.channels()
                AppLog.i("loaded genres=${genres.size} channels=${channels.size}")
                Catalogue.Ready(genres, channels)
            }
            _state.update { it.copy(catalogue = result.getOrElse { e -> Catalogue.Failed(e.message.orEmpty()) }) }
        }
    }

    fun selectGenre(id: String) {
        _state.update { it.copy(genreId = id) }
    }

    fun play(channel: Channel) {
        val portal = client ?: return
        val settings = state.value.settings
        playJob?.cancel()
        // Close the previous stream before asking the portal for the next one.
        livePlayer.releaseItem()
        _state.update {
            it.copy(
                screen = Screen.PLAYER,
                playing = channel,
                lastPlayedId = channel.id,
                playerStatus = PlayerStatus.Loading,
                audioWarning = null,
            )
        }
        playJob = viewModelScope.launch {
            attempt("create_link") { portal.createLink(channel.cmd) }
                .onSuccess { url ->
                    livePlayer.play(url, Template(settings, System::currentTimeMillis).fill(settings.userAgent))
                }
                .onFailure { e ->
                    _state.update { it.copy(playerStatus = PlayerStatus.Failed(e.message.orEmpty())) }
                }
        }
    }

    fun retryPlayback() {
        state.value.playing?.let(::play)
    }

    fun stopPlayback() {
        playJob?.cancel()
        livePlayer.releaseItem()
        if (state.value.screen == Screen.PLAYER) _state.update { it.copy(screen = Screen.BROWSE, playing = null) }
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
        livePlayer.release()
    }
}
