package com.koryei.antenna.player

import android.content.Context
import android.view.accessibility.CaptioningManager
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale

/** What the player screen needs to know about captions. */
data class CaptionState(val available: Boolean = false, val on: Boolean = false, val name: String = "") {
    val label: String get() = if (!available) "No captions here" else "Captions: " + if (on) name else "Off"
}

/**
 * Most IPTV transport streams carry CEA-608 captions inside the video without announcing them, so
 * one is assumed to be there. Declared tracks (DVB, CEA-708, WebVTT) are found by Media3 itself.
 */
@UnstableApi
val assumedCaptionFormat: Format = Format.Builder()
    .setSampleMimeType(MimeTypes.APPLICATION_CEA608)
    .setAccessibilityChannel(1)
    .build()

data class CaptionTrack(val group: TrackGroup, val index: Int, val language: String?)

/** The stream's caption tracks, the viewer's language first. Guesses give way to announced tracks. */
@UnstableApi
fun captionTracks(tracks: Tracks, preferred: String): List<CaptionTrack> {
    val all = tracks.groups
        .filter { it.type == C.TRACK_TYPE_TEXT }
        .flatMap { group ->
            (0 until group.length).filter { group.isTrackSupported(it) }.map { group to it }
        }
    val announced = all.filterNot { (group, index) ->
        val format = group.getTrackFormat(index)
        val mime = format.codecs ?: format.sampleMimeType
        mime == MimeTypes.APPLICATION_CEA608 && format.language == null
    }
    val wanted = Locale(preferred).language
    return announced.ifEmpty { all }
        .map { (group, index) -> CaptionTrack(group.mediaTrackGroup, index, group.getTrackFormat(index).language) }
        .sortedBy { track -> track.language?.let { Locale(it).language } != wanted }
}

/** The viewer's caption and audio choices, kept between channels and launches. */
class CaptionPreference(context: Context) {
    private val prefs = context.getSharedPreferences("captions", Context.MODE_PRIVATE)
    private val system = context.getSystemService(Context.CAPTIONING_SERVICE) as? CaptioningManager

    /** Until the viewer chooses, follow the television's own caption setting. */
    var on: Boolean
        get() = prefs.getBoolean("on", system?.isEnabled == true)
        set(value) = prefs.edit().putBoolean("on", value).apply()

    var language: String
        get() = prefs.getString("language", "").orEmpty()
        set(value) = prefs.edit().putString("language", value).apply()

    var audioLanguage: String
        get() = prefs.getString("audio", "").orEmpty()
        set(value) = prefs.edit().putString("audio", value).apply()
}
