package com.koryei.antenna.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.koryei.antenna.data.Fault
import com.koryei.antenna.data.Faults
import com.koryei.antenna.data.Rules
import com.koryei.antenna.log.AppLog
import java.util.Locale
import okhttp3.OkHttpClient

/** Media3 logs URLs on its own, so its output is sent through the redacting logger too. */
@UnstableApi
fun routeMedia3Logs() {
    androidx.media3.common.util.Log.setLogger(object : androidx.media3.common.util.Log.Logger {
        override fun d(tag: String, message: String, throwable: Throwable?) = Unit
        override fun i(tag: String, message: String, throwable: Throwable?) = Unit
        override fun w(tag: String, message: String, throwable: Throwable?) = AppLog.w("$tag: $message", throwable)
        override fun e(tag: String, message: String, throwable: Throwable?) = AppLog.e("$tag: $message", throwable)
    })
}

sealed interface PlayerStatus {
    data object Loading : PlayerStatus
    data object Playing : PlayerStatus
    data object Ended : PlayerStatus
    data class Failed(val fault: Fault) : PlayerStatus {
        val message: String get() = fault.message
    }

    /** Trying again by itself. [offline] while there is no network to try with. */
    data class Reconnecting(val message: String, val offline: Boolean) : PlayerStatus

    /** An episode ended. [seconds] until the next starts by itself, or null to wait for OK. */
    data class UpNext(val name: String, val seconds: Int?) : PlayerStatus
}

private const val PICTURE_TIMEOUT_MS = 8_000L

/** Falling off the back of a live stream is rejoined by itself this often in [REJOIN_WINDOW_MS]. */
private const val REJOINS = 3
private const val REJOIN_WINDOW_MS = 60_000L

/** Buffering this long without a byte arriving counts as a dropped connection. */
private const val STALL_MS = 20_000L
private const val STALL_CHECK_MS = 5_000L

/** The player retries a failed request by itself. A server that says no is not asked again. */
@UnstableApi
private class StopWhenRefused : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val status = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (status != null && Faults.http(status) is Fault.Final) return C.TIME_UNSET
        return super.getRetryDelayMsFor(loadErrorInfo)
    }
}

/** The app's one ExoPlayer, using the device's own decoders. */
@UnstableApi
class StreamPlayer(context: Context, http: OkHttpClient) {
    private val httpSource = OkHttpDataSource.Factory(http)
    private val captionPreference = CaptionPreference(context)
    private var captions = emptyList<CaptionTrack>()
    private var caption = 0
    private var portalLanguage = "en"

    private val extractors = DefaultExtractorsFactory()
        .setTsExtractorFlags(tsFlags(split = false))
        .setTsSubtitleFormats(listOf(assumedCaptionFormat))
    private val main = Handler(Looper.getMainLooper())
    private var framesSplit = false
    private var sawPicture = false
    private var lastMark = -1L
    private var quietMs = 0L
    private var rejoins = 0
    private var firstRejoinAt = 0L

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(httpSource, extractors).setLoadErrorHandlingPolicy(StopWhenRefused()),
        )
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_000, 2_500).build())
        .build()

    var onStatus: (PlayerStatus) -> Unit = {}
    var onAudioWarning: (String) -> Unit = {}
    var onCaptions: (CaptionState) -> Unit = {}
    var onAudio: (AudioState) -> Unit = {}

    private var currentUrl: String? = null
    private var startMs = 0L
    private var triedHls = false

    init {
        captionPreference.audioLanguage.ifEmpty { null }?.let { language ->
            player.trackSelectionParameters =
                player.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(language).build()
        }
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (currentUrl == null) return
                when (playbackState) {
                    Player.STATE_BUFFERING -> onStatus(PlayerStatus.Loading)
                    Player.STATE_READY -> onStatus(PlayerStatus.Playing)
                    Player.STATE_ENDED -> onStatus(PlayerStatus.Ended)
                }
            }

            override fun onPlayerError(error: PlaybackException) = handle(error)

            override fun onRenderedFirstFrame() {
                sawPicture = true
            }

            override fun onTracksChanged(tracks: Tracks) {
                report(tracks)
                findCaptions(tracks)
                reportAudio(tracks)
            }
        })
    }

    /** The captions button: off, each language in turn, off. The choice sticks. */
    fun cycleCaptions() {
        val (on, index) = Rules.nextCaption(captionPreference.on, caption, captions.size)
        if (captions.isNotEmpty()) {
            captionPreference.on = on
            caption = index
            if (on) captions[index].language?.let { captionPreference.language = it }
        }
        applyCaptions()
    }

    /** The next audio track. Its language is preferred from then on. */
    fun cycleAudio() {
        val tracks = audioTracks(player.currentTracks)
        if (tracks.size < 2) {
            reportAudio(player.currentTracks)
            return
        }
        val (next, _) = tracks[(tracks.indexOfFirst { it.first.selected } + 1) % tracks.size]
        val parameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(next.group, next.index))
        next.language?.let {
            captionPreference.audioLanguage = it
            parameters.setPreferredAudioLanguage(it)
        }
        player.trackSelectionParameters = parameters.build()
        // The player reports the change later; the name is wanted now.
        onAudio(AudioState(true, audioNames(tracks.map { it.first.language to it.second })[tracks.indexOfFirst { it.first == next }]))
    }

    private fun reportAudio(tracks: Tracks) {
        val found = audioTracks(tracks)
        val playing = found.indexOfFirst { it.first.selected }
        val names = audioNames(found.map { it.first.language to it.second })
        onAudio(AudioState(found.size > 1, names.getOrNull(playing).orEmpty()))
    }

    private fun preferredLanguage() = captionPreference.language.ifEmpty { portalLanguage }

    private fun findCaptions(tracks: Tracks) {
        val found = captionTracks(tracks, preferredLanguage())
        // Choosing a track also reports a track change; only a new set of tracks resets the choice.
        if (found != captions) {
            captions = found
            caption = 0
        }
        applyCaptions()
    }

    private fun applyCaptions() {
        val on = captionPreference.on
        val chosen = captions.getOrNull(caption)
        val parameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
        if (on && chosen != null) parameters.addOverride(TrackSelectionOverride(chosen.group, chosen.index))
        player.trackSelectionParameters = parameters.build()

        val name = namedLanguage(chosen?.language)?.let { Locale(it).displayLanguage }
            ?: if (captions.size > 1) "Track ${caption + 1}" else "On"
        onCaptions(CaptionState(available = chosen != null, on = on && chosen != null, name = name))
    }

    fun play(url: String, userAgent: String, language: String, fromMs: Long = 0) {
        httpSource.setUserAgent(userAgent)
        portalLanguage = language
        currentUrl = url
        startMs = fromMs
        rejoins = 0
        splitFrames(false)
        val path = url.substringBefore('?').lowercase()
        triedHls = path.endsWith(".m3u8") || url.contains("extension=m3u8", ignoreCase = true)
        start(url, hls = triedHls)
    }

    /** Stops loading and drops the media item, closing the connection to the portal. */
    fun releaseItem() {
        currentUrl = null
        main.removeCallbacksAndMessages(null)
        captions = emptyList()
        caption = 0
        onCaptions(CaptionState())
        onAudio(AudioState())
        // A choice of track belongs to one stream; the preferred language carries over.
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        player.stop()
        player.clearMediaItems()
        // With nothing loaded, nothing is paused. The player starts out "not playing", and keeps a pause
        // from the last film, either of which would pass for the viewer having paused the next one.
        player.playWhenReady = true
    }

    fun release() {
        main.removeCallbacksAndMessages(null)
        player.release()
    }

    /**
     * HLS keeps its own reader for the transport stream inside, so it needs telling separately. It
     * already assumes captions where the playlist does not mention any.
     */
    private fun hlsSource(item: MediaItem): MediaSource = HlsMediaSource.Factory(httpSource)
        .setExtractorFactory(DefaultHlsExtractorFactory(tsFlags(framesSplit), true))
        .setLoadErrorHandlingPolicy(StopWhenRefused())
        .createMediaSource(item)

    private fun start(url: String, hls: Boolean) {
        val item = MediaItem.Builder().setUri(url)
        if (hls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        // No position of our own means the source's default, which for live is the live edge.
        val from = if (startMs > 0) startMs else C.TIME_UNSET
        if (hls) player.setMediaSource(hlsSource(item.build()), from) else player.setMediaItem(item.build(), from)
        player.prepare()
        player.playWhenReady = true
        sawPicture = false
        lastMark = -1
        quietMs = 0
        main.removeCallbacksAndMessages(null)
        main.postDelayed(::retryUnmarkedFrames, PICTURE_TIMEOUT_MS)
        main.postDelayed(::watchForStall, STALL_CHECK_MS)
    }

    /** A dead connection can leave the player buffering for minutes without reporting anything. */
    private fun watchForStall() {
        if (currentUrl == null) return
        val mark = player.currentPosition + player.totalBufferedDuration
        val waiting = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
        quietMs = if (waiting && mark == lastMark) quietMs + STALL_CHECK_MS else 0
        lastMark = mark
        if (quietMs >= STALL_MS) {
            AppLog.e("playback error nothing received for ${STALL_MS / 1000}s")
            onStatus(PlayerStatus.Failed(Fault.Dropped("The stream stopped arriving")))
            return
        }
        main.postDelayed(::watchForStall, STALL_CHECK_MS)
    }

    // IPTV transport streams often start mid-GOP, so any keyframe will do.
    private fun tsFlags(split: Boolean) = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
        if (split) DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS else 0

    private fun splitFrames(split: Boolean) {
        framesSplit = split
        extractors.setTsExtractorFlags(tsFlags(split))
    }

    /**
     * H.264 without access unit delimiters yields no frames unless they are found from slice headers.
     * That cuts marked streams in two, so it is tried only when no picture has arrived. Same link.
     */
    private fun retryUnmarkedFrames() {
        val url = currentUrl ?: return
        val hasVideo = player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
        // With no frames found the video buffer stays empty; a slow link would have buffered something.
        val starved = player.playbackState == Player.STATE_BUFFERING && player.totalBufferedDuration == 0L
        if (sawPicture || framesSplit || !hasVideo || !starved) return
        AppLog.i("playback: no picture yet, finding frames from slice headers")
        splitFrames(true)
        player.stop()
        start(url, hls = triedHls)
    }

    private fun handle(error: PlaybackException) {
        val url = currentUrl ?: return
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            // A playlist that has stopped moving would otherwise be rejoined for ever.
            if (mayRejoin()) {
                player.seekToDefaultPosition()
                player.prepare()
            } else {
                onStatus(PlayerStatus.Failed(Fault.Dropped("The stream stopped moving")))
            }
            return
        }
        // Some portals serve HLS from a URL with no .m3u8 in it. Same link, no new create_link.
        val unknownFormat = generateSequence<Throwable>(error) { it.cause }
            .any { it is UnrecognizedInputFormatException }
        if (unknownFormat && !triedHls) {
            triedHls = true
            AppLog.i("playback: not a progressive stream, trying HLS")
            start(url, hls = true)
            return
        }
        val http = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
        val detail = error.errorCodeName + (http?.let { " (HTTP ${it.responseCode})" } ?: "")
        AppLog.e("playback error $detail", error)
        onStatus(PlayerStatus.Failed(Faults.player(error.errorCode, http?.responseCode, detail)))
    }

    private fun mayRejoin(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (rejoins == 0 || now - firstRejoinAt > REJOIN_WINDOW_MS) {
            rejoins = 0
            firstRejoinAt = now
        }
        return ++rejoins <= REJOINS
    }

    private fun report(tracks: Tracks) {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO && group.type != C.TRACK_TYPE_VIDEO) continue
            val kind = if (group.type == C.TRACK_TYPE_AUDIO) "audio" else "video"
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                AppLog.i(
                    "track $kind mime=${format.sampleMimeType} codecs=${format.codecs} " +
                        "size=${format.width}x${format.height} channels=${format.channelCount} " +
                        "supported=${group.isTrackSupported(i)} selected=${group.isTrackSelected(i)}",
                )
            }
        }
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audio.isNotEmpty() && audio.none { it.isSupported }) {
            val mime = audio.first().getTrackFormat(0).sampleMimeType
            AppLog.e("playback error unsupported audio codec $mime")
            onAudioWarning("No decoder for this audio ($mime)")
        }
    }
}
