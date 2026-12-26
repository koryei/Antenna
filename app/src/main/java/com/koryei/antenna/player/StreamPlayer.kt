package com.koryei.antenna.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.koryei.antenna.log.AppLog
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
    data class Failed(val message: String) : PlayerStatus
}

/** The app's one ExoPlayer, using the device's own decoders. */
@UnstableApi
class StreamPlayer(context: Context, http: OkHttpClient) {
    private val httpSource = OkHttpDataSource.Factory(http)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                httpSource,
                // IPTV transport streams often start mid-GOP and lack access unit delimiters.
                DefaultExtractorsFactory().setTsExtractorFlags(
                    DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                        DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
                ),
            ),
        )
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 30_000, 1_000, 2_500).build())
        .build()

    var onStatus: (PlayerStatus) -> Unit = {}
    var onAudioWarning: (String) -> Unit = {}

    private var currentUrl: String? = null
    private var startMs = 0L
    private var triedHls = false

    init {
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

            override fun onTracksChanged(tracks: Tracks) = report(tracks)
        })
    }

    fun play(url: String, userAgent: String, fromMs: Long = 0) {
        httpSource.setUserAgent(userAgent)
        currentUrl = url
        startMs = fromMs
        val path = url.substringBefore('?').lowercase()
        triedHls = path.endsWith(".m3u8") || url.contains("extension=m3u8", ignoreCase = true)
        start(url, hls = triedHls)
    }

    /** Stops loading and drops the media item, closing the connection to the portal. */
    fun releaseItem() {
        currentUrl = null
        player.stop()
        player.clearMediaItems()
    }

    fun release() = player.release()

    private fun start(url: String, hls: Boolean) {
        val item = MediaItem.Builder().setUri(url)
        if (hls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        if (startMs > 0) player.setMediaItem(item.build(), startMs) else player.setMediaItem(item.build())
        player.prepare()
        player.playWhenReady = true
    }

    private fun handle(error: PlaybackException) {
        val url = currentUrl ?: return
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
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
        onStatus(PlayerStatus.Failed("Playback error: $detail"))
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
