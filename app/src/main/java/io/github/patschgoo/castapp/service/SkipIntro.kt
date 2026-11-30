package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.capture.Chapter

/** Where a video's opening is, in milliseconds. */
data class Intro(val startMs: Long, val endMs: Long)

/**
 * Skip intro: a button on the casting card while the opening plays. The opening comes from the file's
 * chapters (MKV chapters named "Opening", "OP", "Intro") or from Plex / Jellyfin, which mark intros
 * themselves.
 */
object SkipIntro {
    private val NAMES = Regex("^(op\\s*\\d*|opening|intro|introduction|vorspann)\\b", RegexOption.IGNORE_CASE)

    /** An opening shorter or longer than this isn't one. */
    private const val MIN_MS = 10_000L
    private const val MAX_MS = 4 * 60_000L

    /** Openings start within the first quarter hour. */
    private const val LATEST_START_MS = 15 * 60_000L

    /** The button goes away shortly before the opening ends. */
    const val HIDE_BEFORE_END_MS = 2_000L

    fun fromChapters(chapters: List<Chapter>): Intro? {
        val sorted = chapters.sortedBy { it.startMs }
        for ((i, c) in sorted.withIndex()) {
            if (c.startMs > LATEST_START_MS || !NAMES.containsMatchIn(c.title.trim())) continue
            val end = if (c.endMs > c.startMs) c.endMs else sorted.getOrNull(i + 1)?.startMs ?: continue
            return valid(c.startMs, end)
        }
        return null
    }

    fun valid(startMs: Long, endMs: Long): Intro? =
        if (startMs >= 0 && endMs - startMs in MIN_MS..MAX_MS && startMs <= LATEST_START_MS) Intro(startMs, endMs) else null

    /** The button shows at [positionMs]. */
    fun showsAt(intro: Intro?, positionMs: Long): Boolean =
        intro != null && positionMs >= intro.startMs && positionMs < intro.endMs - HIDE_BEFORE_END_MS
}
