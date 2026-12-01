package io.github.patschgoo.castapp.service

/**
 * Keeps Google's standard Cast player close to the phone while mirroring. That player buffers on its own
 * (the user's Chromecast sat in BUFFERING for up to 27 s after a start and then played that far behind)
 * and never catches up by itself. CastSession measures the lag (media sent minus the TV's play position)
 * every few seconds and asks this class what to do:
 *  - far behind ([jumpAboveS]): jump ahead inside what the TV already holds (a SEEK, no new download),
 *    at most every [jumpGapMs]; once a jump didn't help, jumps are given up for this player;
 *  - a bit behind: play faster ([FAST_RATE] above [speedUpAboveS], [FASTER_RATE] above [fasterAboveS]),
 *    normal again below [normalBelowS].
 * Restarting the stream is never done: on that Chromecast every restart buffered again and ended further behind.
 * Jumps are off by default ([jumpAboveS] infinite): the user's Chromecast ignored the SEEK (4.9.6). Catching up
 * stops at about 2 s: at 1.25x it ran dry at 1.4 s behind, buffered and asked for the stream again.
 */
class LagCatchUp(
    private val speedUpAboveS: Double = 2.5,
    private val fasterAboveS: Double = 4.0,
    private val normalBelowS: Double = 1.8,
    private val jumpAboveS: Double = Double.POSITIVE_INFINITY,
    private val jumpGapMs: Long = 8_000,
) {
    sealed interface Action {
        data object None : Action
        /** Seek to the TV's position plus [byS]. */
        data class Jump(val byS: Double) : Action
        data class Rate(val rate: Double) : Action
    }

    var jumps = 0
        private set
    private var lastJumpMs = Long.MIN_VALUE / 2
    private var lagBeforeJump = -1.0
    /** False once a jump didn't bring the TV closer (the player ignores SEEK on this stream). */
    var jumpsWork = true
        private set

    /** [lagS]: seconds the TV is behind; [rate]: its playback speed now; [rateWorks]: false once the TV refused another speed. */
    fun next(lagS: Double, rate: Double, rateWorks: Boolean, nowMs: Long): Action {
        if (lagBeforeJump >= 0) {
            // The first measurement after a jump tells whether it worked.
            if (lagS > lagBeforeJump - 1.0) jumpsWork = false
            lagBeforeJump = -1.0
        }
        if (jumpsWork && lagS > jumpAboveS && nowMs - lastJumpMs >= jumpGapMs) {
            jumps++
            lastJumpMs = nowMs
            lagBeforeJump = lagS
            return Action.Jump(lagS - TARGET_S)
        }
        if (!rateWorks) return Action.None
        val wanted = when {
            lagS > fasterAboveS -> FASTER_RATE
            lagS > speedUpAboveS -> if (rate > 1.0) rate else FAST_RATE
            lagS < normalBelowS -> 1.0
            else -> rate
        }
        return if (wanted != rate) Action.Rate(wanted) else Action.None
    }

    companion object {
        const val FAST_RATE = 1.1
        const val FASTER_RATE = 1.25
        /** Where a jump lands: this far behind the newest picture sent, so the TV still has data to play. */
        const val TARGET_S = 0.8

        /** Lag in seconds, or null when the numbers can't be on the same timeline (a new stream, a bad reply). */
        fun lagSeconds(sentUs: Long, tvPositionS: Double): Double? {
            if (sentUs <= 0 || tvPositionS.isNaN() || tvPositionS <= 0.0) return null
            val lag = sentUs / 1_000_000.0 - tvPositionS
            return if (lag < -1.0 || lag > 120.0) null else lag.coerceAtLeast(0.0)
        }
    }
}
