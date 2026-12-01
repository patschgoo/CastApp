package io.github.patschgoo.castapp.service

/**
 * Keeps Google's standard Cast player close to the phone while mirroring. That player buffers on its
 * own and never catches up after a stall, so each Wi-Fi hiccup used to add delay for good. CastSession
 * measures the lag (media sent minus the TV's play position) every few seconds and asks this class what
 * to do: play a little faster where the TV allows it, back to normal once close, and as a last resort
 * restart the stream at the newest picture (about a second of black, at most [maxRestarts] times, not
 * more often than every [restartGapMs]).
 */
class LagCatchUp(
    private val speedUpAboveS: Double = 1.5,
    private val normalBelowS: Double = 0.8,
    private val restartAboveS: Double = 4.0,
    private val maxRestarts: Int = 3,
    private val restartGapMs: Long = 60_000,
) {
    enum class Action { NONE, SPEED_UP, NORMAL, RESTART }

    private var highChecks = 0
    var restarts = 0
        private set
    private var lastRestartMs = Long.MIN_VALUE / 2

    /**
     * [lagS]: seconds the TV's picture is behind; [fast]: the TV is playing faster right now;
     * [rateWorks]: false once the TV refused a faster speed.
     */
    fun next(lagS: Double, fast: Boolean, rateWorks: Boolean, nowMs: Long): Action {
        highChecks = if (lagS > restartAboveS) highChecks + 1 else 0
        if (highChecks >= 2 && restarts < maxRestarts && nowMs - lastRestartMs >= restartGapMs) {
            highChecks = 0
            restarts++
            lastRestartMs = nowMs
            return Action.RESTART
        }
        return when {
            !fast && rateWorks && lagS > speedUpAboveS -> Action.SPEED_UP
            fast && lagS < normalBelowS -> Action.NORMAL
            else -> Action.NONE
        }
    }

    companion object {
        const val FAST_RATE = 1.1

        /** Lag in seconds, or null when the numbers can't be on the same timeline (a new stream, a bad reply). */
        fun lagSeconds(sentUs: Long, tvPositionS: Double): Double? {
            if (sentUs <= 0 || tvPositionS.isNaN() || tvPositionS <= 0.0) return null
            val lag = sentUs / 1_000_000.0 - tvPositionS
            return if (lag < -1.0 || lag > 120.0) null else lag.coerceAtLeast(0.0)
        }
    }
}
