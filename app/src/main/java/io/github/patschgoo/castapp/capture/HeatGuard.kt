package io.github.patschgoo.castapp.capture

/**
 * Converting a video works the phone hard. When Android says the phone is getting too hot
 * (PowerManager's thermal status "severe" or worse), the converted picture steps down a quality
 * level: 1080p to 720p, then 480p. A picture that is copied as it is isn't touched (converting it
 * would make more heat, not less).
 */
object HeatGuard {
    /** PowerManager.THERMAL_STATUS_SEVERE. */
    const val SEVERE = 3

    /** At most one step down per this long, so the phone can cool down at the new level first. */
    const val PAUSE_MS = 60_000L

    /** The lower height to convert to at [status], or null to stay. */
    fun lowerHeight(currentHeight: Int, status: Int): Int? = when {
        status < SEVERE -> null
        currentHeight > 720 -> 720
        currentHeight > 480 -> 480
        else -> null
    }
}
