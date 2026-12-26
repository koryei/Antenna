package com.koryei.antenna.player

import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import java.util.Locale

/** What the player screen needs to know about audio languages. */
data class AudioState(val available: Boolean = false, val name: String = "") {
    val label: String get() = if (available) "Audio: $name" else "Only one audio track here"
}

data class AudioTrack(val group: TrackGroup, val index: Int, val language: String?, val selected: Boolean)

/** The audio tracks this device can play, in the order the stream lists them. */
@UnstableApi
fun audioTracks(tracks: Tracks): List<Pair<AudioTrack, Int>> = tracks.groups
    .filter { it.type == C.TRACK_TYPE_AUDIO }
    .flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            val format = group.getTrackFormat(index)
            AudioTrack(group.mediaTrackGroup, index, format.language, group.isTrackSelected(index)) to
                format.channelCount
        }
    }

/** Streams mark a track with no language as blank or "und", neither of which is a name to show. */
fun namedLanguage(code: String?): String? = code?.takeIf { it.isNotBlank() && it != "und" }

/**
 * A name for each track: its language, or its number when the stream gives none. Tracks that would
 * read the same are told apart by their speaker layout or number.
 */
fun audioNames(tracks: List<Pair<String?, Int>>, inLocale: Locale = Locale.getDefault()): List<String> {
    val plain = tracks.mapIndexed { index, (language, _) ->
        namedLanguage(language)?.let { Locale(it).getDisplayLanguage(inLocale) } ?: "Track ${index + 1}"
    }
    val detailed = plain.mapIndexed { index, name ->
        if (plain.count { it == name } == 1) return@mapIndexed name
        val layout = when (tracks[index].second) {
            1 -> "mono"
            2 -> "stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> null
        }
        if (layout == null) name else "$name $layout"
    }
    return detailed.mapIndexed { index, name ->
        if (detailed.count { it == name } == 1) name else "$name (${index + 1})"
    }
}
