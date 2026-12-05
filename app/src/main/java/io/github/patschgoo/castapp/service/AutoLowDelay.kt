package io.github.patschgoo.castapp.service

/**
 * Lower delay "Auto": while mirroring, checked every few seconds. Goes low (less data, same picture size, no
 * reload) when the TV stalled, stays more than [behindS] behind on two checks, or the phone is on a weak
 * 2.4 GHz Wi-Fi; goes back to full after [goodForMs] without any of that. Coming back low within
 * [againWithinMs] of going back up keeps it low for the rest of the cast, so it doesn't swing.
 */
class AutoLowDelay(
    private val behindS: Double = 3.0,
    private val goodForMs: Long = 60_000,
    private val againWithinMs: Long = 300_000,
) {
    var low = false
        private set
    var switches = 0
        private set
    /** Low for the rest of the cast. */
    var stuck = false
        private set
    private var behindChecks = 0
    private var goodSinceMs = -1L
    private var lastUpMs = Long.MIN_VALUE / 2

    /** Back to full quality, e.g. when the mode is switched away from Auto mid-cast. */
    fun reset() {
        low = false
        stuck = false
        behindChecks = 0
        goodSinceMs = -1
    }

    /** One check; returns the reason when it just went low, "" when it just went back up, null when nothing changed. */
    fun check(nowMs: Long, lagS: Double?, stalled: Boolean, weakWifi: Boolean): String? {
        behindChecks = if (lagS != null && lagS > behindS) behindChecks + 1 else 0
        val reason = when {
            stalled -> "the TV stalled"
            behindChecks >= 2 -> "the TV is ${"%.1f".format(java.util.Locale.US, lagS ?: 0.0)} s behind"
            weakWifi -> "weak 2.4 GHz Wi-Fi"
            else -> null
        }
        if (reason != null) {
            goodSinceMs = -1
            if (low) return null
            low = true
            switches++
            if (nowMs - lastUpMs < againWithinMs) stuck = true
            return reason
        }
        if (!low || stuck) return null
        if (goodSinceMs < 0) goodSinceMs = nowMs
        if (nowMs - goodSinceMs < goodForMs) return null
        low = false
        lastUpMs = nowMs
        goodSinceMs = -1
        return ""
    }

    companion object {
        /** Auto only works for Google Cast and CastApp TV; DLNA, AirPlay and Roku casts are left alone (B7). */
        fun appliesTo(kind: io.github.patschgoo.castapp.discovery.DeviceKind, isCastAppTv: Boolean): Boolean =
            kind == io.github.patschgoo.castapp.discovery.DeviceKind.CAST || isCastAppTv

        /** The bitrate while low: the same share as Lower delay On. */
        fun lowBps(fullBps: Int): Int = fullBps * 3 / 5
    }
}
