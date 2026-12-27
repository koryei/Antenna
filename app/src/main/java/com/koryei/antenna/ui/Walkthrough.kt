package com.koryei.antenna.ui

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes

/** A key of the remote in the walkthrough's pictures. */
internal enum class RemoteKey { Up, Down, Left, Right, Ok, Back }

/** Something that happens [atMs] into a page. Whatever is left out stays as it was. */
internal data class Cue(
    val atMs: Int,
    @param:DrawableRes val picture: Int = 0,
    val caption: String? = null,
    /** The key that is pressed now, and for [holdMs] if it is held down. */
    val key: RemoteKey? = null,
    val holdMs: Int = 0,
)

internal data class WalkPage(
    val name: String,
    /** How long the narration and what goes with it take. The next page follows by itself. */
    val durationMs: Int,
    /** 1 to 4 in the walkthrough's four parts, or 0 before and after them. */
    val chapter: Int = 0,
    @param:RawRes val voice: Int = 0,
    val title: String = "",
    /** On the first and last page: when the logo takes over from a picture. */
    val logoAtMs: Int? = null,
    /** The pictures' credit, under the last logo. */
    val credit: Boolean = false,
    /** The keys to look for, shown faintly on the remote until the last press. */
    val hint: Set<RemoteKey> = emptySet(),
    val cues: List<Cue> = emptyList(),
)

/** What a page shows once the first [reached] of its cues have happened. */
internal data class Showing(val picture: Int, val caption: String, val hint: Set<RemoteKey>)

internal fun WalkPage.showing(reached: Int): Showing {
    val past = cues.take(reached)
    val pressesLeft = cues.drop(reached).any { it.key != null }
    return Showing(
        picture = past.lastOrNull { it.picture != 0 }?.picture ?: cues.firstOrNull { it.picture != 0 }?.picture ?: 0,
        caption = past.lastOrNull { it.caption != null }?.caption.orEmpty(),
        hint = if (pressesLeft) hint else emptySet(),
    )
}
