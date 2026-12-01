package io.github.patschgoo.castapp.tv

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Switches the TV to the video's frame rate while it plays (4.9.0): a 23.976 fps anime on a 60 Hz screen
 * judders on every pan, because each frame stays on screen 2 or 3 refreshes in turn. Only the refresh rate
 * changes, never the resolution; the old mode comes back when the player closes. Off by default (some TVs
 * go black for a second or two while they switch). The same rules as AniBox for Android's player.
 */
object FrameRateMatch {
    data class Mode(val id: Int, val width: Int, val height: Int, val refresh: Float)

    /**
     * The mode to switch to for a video at [fps], or null to stay: the same size as [current], a refresh rate
     * that shows every frame equally long (fps itself, or 2x, 3x, 4x, 5x of it, within 0.2 %, so 24 Hz also fits
     * 23.976 fps, but an exact 23.976 Hz mode is lower and wins). The lowest fitting rate wins; null when the current one already fits.
     */
    fun pick(modes: List<Mode>, current: Mode, fps: Float): Mode? {
        if (fps < 10f || fps > 121f) return null
        fun fits(refresh: Float): Boolean = (1..5).any { k ->
            val want = fps * k
            abs(refresh - want) / want < 0.002f
        }
        if (fits(current.refresh)) return null
        return modes
            .filter { it.width == current.width && it.height == current.height && fits(it.refresh) }
            .minByOrNull { it.refresh }
    }

    private var before: Int? = null

    /** Switches [activity]'s window to fit [fps] (when the TV offers a fitting mode). */
    fun apply(activity: Activity, fps: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val display: Display = activity.windowManager.defaultDisplay ?: return
        val cur = display.mode
        val all = display.supportedModes.map { Mode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
        val current = Mode(cur.modeId, cur.physicalWidth, cur.physicalHeight, cur.refreshRate)
        val target = pick(all, current, fps) ?: return
        if (before == null) before = activity.window.attributes.preferredDisplayModeId
        val attrs = activity.window.attributes
        attrs.preferredDisplayModeId = target.id
        activity.window.attributes = attrs
        android.util.Log.i("FrameRateMatch", "Video ${(fps * 1000).roundToInt() / 1000.0} fps: screen to ${target.refresh} Hz")
    }

    /** Back to the mode the screen had before (when the player closes). */
    fun restore(activity: Activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val old = before ?: return
        before = null
        val attrs = activity.window.attributes
        attrs.preferredDisplayModeId = old
        activity.window.attributes = attrs
    }
}
