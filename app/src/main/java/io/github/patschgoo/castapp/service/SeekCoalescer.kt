package io.github.patschgoo.castapp.service

/**
 * 4.10.1: holding rewind/fast-forward sends a seek every ~700 ms. A converted stream is started again for
 * each seek, so the wanted position is kept here and the stream is reloaded once, after [QUIET_MS] without a
 * new seek. Pure (the caller passes the clock), so it is unit tested.
 */
class SeekCoalescer {
    private var target: Long? = null
    private var lastAt = 0L

    @Synchronized fun request(positionMs: Long, nowMs: Long) {
        target = positionMs
        lastAt = nowMs
    }

    /** The position the user has asked for and the TV hasn't been reloaded to yet. */
    @Synchronized fun pending(): Long? = target

    /** How long to wait before reloading (0 = now). */
    @Synchronized fun waitMs(nowMs: Long): Long = (QUIET_MS - (nowMs - lastAt)).coerceIn(0L, QUIET_MS)

    /** The position to reload at, now handed over (null when nothing is waiting). */
    @Synchronized fun take(): Long? = target.also { target = null }

    companion object {
        const val QUIET_MS = 600L

        /** [position] + [delta] without overflow (a huge `by_ms`), never below 0. */
        fun add(position: Long, delta: Long): Long {
            val sum = if (delta > 0 && position > Long.MAX_VALUE - delta) Long.MAX_VALUE
            else if (delta < 0 && position < Long.MIN_VALUE - delta) Long.MIN_VALUE
            else position + delta
            return sum.coerceAtLeast(0L)
        }
    }
}
