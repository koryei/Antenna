package com.koryei.antenna.data

import com.koryei.antenna.portal.Programme

/** Small decisions kept free of Android so they can be unit tested. */
object Rules {
    private const val MIN_RESUME_MS = 30_000L
    private const val FINISHED_FRACTION = 0.95

    /** Turns what was typed into an FTS4 prefix query; null if there is nothing to search for. */
    fun ftsQuery(input: String): String? {
        val words = input.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
        return words.joinToString(" ") { "$it*" }.ifEmpty { null }
    }

    fun isFinished(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs * FINISHED_FRACTION

    /** Worth offering "Resume": past the opening, not yet at the end. */
    fun canResume(positionMs: Long, durationMs: Long): Boolean =
        positionMs >= MIN_RESUME_MS && !isFinished(positionMs, durationMs)

    fun nowAndNext(programmes: List<Programme>, now: Long): Pair<Programme?, Programme?> {
        val upcoming = programmes.filter { it.stop > now }.sortedBy { it.start }
        val current = upcoming.firstOrNull { it.start <= now }
        val next = upcoming.firstOrNull { it.start > now }
        return current to next
    }

    /** The item [delta] steps away, wrapping at both ends; used for up/down zapping. */
    fun <T> neighbour(items: List<T>, index: Int, delta: Int): T? =
        if (items.isEmpty()) null else items[Math.floorMod(index + delta, items.size)]
}
