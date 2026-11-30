package io.github.patschgoo.castapp.subtitles

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Which subtitles are burned into the picture when a video is converted for a Chromecast (Settings →
 * Subtitles, the same three choices as AniBox's `cast_burn_subs`). A Chromecast's receiver shows plain
 * WebVTT text only: styled subtitles (ASS/SSA) lose their look there, and picture subtitles (PGS,
 * VobSub, DVB) can't be sent at all.
 */
enum class CastBurn(val key: String) {
    /** Styled and picture subtitles (the default). */
    STYLED("styled"),

    /** Only picture subtitles; styled ones go as plain text. */
    PICTURES("pictures"),

    /** Never: picture subtitles can't be shown, styled ones go as plain text. */
    OFF("off"),
    ;

    /** A subtitle track inside the file with this [mime] type is burned in. */
    fun burnsTrack(mime: String?): Boolean = when (this) {
        STYLED -> BurnIn.isStyled(mime) || BurnIn.isPicture(mime)
        PICTURES -> BurnIn.isPicture(mime)
        OFF -> false
    }

    /** A subtitle file next to the video, named [name], is burned in (only styled ones: ASS/SSA). */
    fun burnsFile(name: String?): Boolean = this == STYLED && BurnIn.isStyledFile(name)

    companion object {
        fun fromKey(key: String?): CastBurn = entries.firstOrNull { it.key == key } ?: STYLED
    }
}

object BurnIn {
    private val PICTURES = setOf("application/pgs", "application/vobsub", "application/dvbsubs")
    private val STYLED = setOf("text/x-ssa", "text/x-ass")

    fun isPicture(mime: String?): Boolean = mime?.lowercase() in PICTURES
    fun isStyled(mime: String?): Boolean = mime?.lowercase() in STYLED

    /** "Film.en.ass", "…/Film.ssa?x=1": a styled subtitle file. */
    fun isStyledFile(name: String?): Boolean {
        val n = name?.substringBefore('?')?.substringBefore('#')?.lowercase() ?: return false
        return n.endsWith(".ass") || n.endsWith(".ssa")
    }
}

/**
 * The subtitles of one track, in time, as the burn-in reads them ahead of the picture. Each entry shows
 * from its start for its length; one without a length (PGS, VobSub, "until the next one") until the
 * next entry starts. Entries may overlap (styled subtitles show several lines at once).
 *
 * [T] is Media3's Cue on the phone; anything in the unit tests.
 */
class BurnTimeline<T> {
    private class Entry<T>(val id: Int, val startUs: Long, val durationUs: Long, val cues: List<T>)

    private val lock = ReentrantLock()
    private val moved = lock.newCondition()
    private val entries = ArrayList<Entry<T>>()
    private var nextId = 0

    /** How far the reader got in the file (the time of the last picture or sound it passed). */
    @Volatile var readToUs = Long.MIN_VALUE
        private set

    /** The reader got to the end of the file, or gave up. */
    @Volatile var finished = false
        private set

    /** [durationUs] ≤ 0: until the next entry. */
    fun add(startUs: Long, durationUs: Long, cues: List<T>) = lock.withLock {
        val e = Entry(nextId++, startUs, durationUs, cues)
        // Mostly in order: insert from the back.
        var i = entries.size
        while (i > 0 && entries[i - 1].startUs > startUs) i--
        entries.add(i, e)
        if (startUs > readToUs) readToUs = startUs
        moved.signalAll()
    }

    fun readTo(timeUs: Long) = lock.withLock {
        if (timeUs > readToUs) {
            readToUs = timeUs
            moved.signalAll()
        }
    }

    fun finish() = lock.withLock {
        finished = true
        moved.signalAll()
    }

    /** Waits until the reader got past [timeUs] (or finished); false when [timeoutMs] ran out first. */
    fun awaitReadTo(timeUs: Long, timeoutMs: Long): Boolean = lock.withLock {
        var left = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (!finished && readToUs < timeUs) {
            if (left <= 0) return false
            left = moved.awaitNanos(left)
        }
        true
    }

    /**
     * What shows at [timeUs]: a key that changes whenever the set of entries changes (0 = nothing) and
     * their cues in start order.
     */
    fun at(timeUs: Long): Pair<Long, List<T>> = lock.withLock {
        var key = 0L
        val cues = ArrayList<T>()
        for ((i, e) in entries.withIndex()) {
            if (e.startUs > timeUs) break
            val end = when {
                e.durationUs > 0 -> e.startUs + e.durationUs
                else -> entries.getOrNull(i + 1)?.startUs ?: (e.startUs + OPEN_END_US)
            }
            if (timeUs >= end || e.cues.isEmpty()) continue
            key = key * 31 + e.id + 1
            cues += e.cues
        }
        key to cues
    }

    val size: Int get() = lock.withLock { entries.size }

    companion object {
        /** The last entry without a length shows at most this long. */
        const val OPEN_END_US = 10_000_000L
    }
}
