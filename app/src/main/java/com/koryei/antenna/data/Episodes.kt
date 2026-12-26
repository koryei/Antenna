package com.koryei.antenna.data

import com.koryei.antenna.portal.Episode

/** Which episode comes next. Portals list episodes in different orders, so numbers are used when clear. */
object Episodes {
    private val NUMBER = Regex("""(?i)(?:\bepisode\s*|\bs\d{1,2}\s*e|\bep?\.?\s*)(\d{1,4})\b""")

    private fun number(episode: Episode): Int? =
        episode.series.toIntOrNull() ?: NUMBER.find(episode.name)?.groupValues?.get(1)?.toIntOrNull()

    /** By episode number if every episode has its own; otherwise as the portal listed them. */
    fun ordered(episodes: List<Episode>): List<Episode> {
        val numbers = episodes.map(::number)
        val clear = numbers.all { it != null } && numbers.toSet().size == numbers.size
        return if (clear) episodes.sortedBy(::number) else episodes
    }

    /** Portals name an episode by its number in the series or by its own id. */
    fun matches(episode: Episode, id: String, series: String): Boolean =
        if (series.isNotEmpty()) episode.series == series else episode.id == id
}
