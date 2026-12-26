package com.koryei.antenna.data

import com.koryei.antenna.portal.Programme

/** One stretch of a channel's row in the guide; [programme] is null where nothing is listed. */
data class Slot(val start: Long, val stop: Long, val programme: Programme?)

/** How the guide grid is cut up and moved around. All times are in seconds. */
object Guide {
    /** The time across the screen. */
    const val SPAN = 3 * 3600L
    private const val STEP = 1800L

    /** How far ahead the cursor can go on a channel with nothing listed. */
    private const val AHEAD = 48 * 3600L

    fun halfHour(time: Long): Long = time - Math.floorMod(time, STEP)

    /** [programmes] between [from] and [to], with gaps filled and overlaps trimmed. */
    fun slots(programmes: List<Programme>, from: Long, to: Long): List<Slot> {
        val result = ArrayList<Slot>()
        var at = from
        for (programme in programmes.sortedBy { it.start }) {
            val start = maxOf(programme.start, at)
            val stop = minOf(programme.stop, to)
            if (stop <= start) continue
            if (start > at) result += Slot(at, start, null)
            result += Slot(start, stop, programme)
            at = stop
        }
        if (at < to) result += Slot(at, to, null)
        return result
    }

    fun on(programmes: List<Programme>, time: Long): Programme? =
        programmes.firstOrNull { time >= it.start && time < it.stop }

    /** Right: the end of this programme, or the start of the next one, or half an hour on. */
    fun later(programmes: List<Programme>, time: Long, now: Long): Long {
        val next = programmes.filter { it.start > time }.minOfOrNull { it.start }
        val target = on(programmes, time)?.stop ?: next ?: (halfHour(time) + STEP)
        return minOf(target, now + AHEAD)
    }

    /** Left: the start of the programme before, or half an hour back, never earlier than now. */
    fun earlier(programmes: List<Programme>, time: Long, now: Long): Long {
        val edge = on(programmes, time)?.start ?: time
        val previous = programmes.filter { it.stop <= edge }.maxByOrNull { it.stop }
        val target = if (previous != null && previous.stop > edge - STEP) previous.start else edge - STEP
        return maxOf(target, now)
    }

    /** Where the screen's time starts: it moves only when the cursor would leave it. */
    fun window(start: Long, cursor: Long, now: Long): Long {
        val moved = when {
            cursor < start -> halfHour(cursor)
            cursor >= start + SPAN - STEP / 2 -> halfHour(cursor) - STEP
            else -> start
        }
        return maxOf(moved, halfHour(now))
    }
}
