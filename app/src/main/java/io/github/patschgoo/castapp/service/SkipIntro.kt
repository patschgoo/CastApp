package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.capture.Chapter

/**
 * Where a part to skip is, in milliseconds: the opening, or (4.12.0, sent by the app that cast it) an ending,
 * a recap or the next episode's preview.
 */
data class Intro(val startMs: Long, val endMs: Long, val kind: String = SkipIntro.OPENING)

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

    /** 4.12.0: the part of [parts] whose button shows at [positionMs], or null. */
    fun partAt(parts: List<Intro>, positionMs: Long): Intro? = parts.firstOrNull { showsAt(it, positionMs) }

    /**
     * Where Skip jumps to: the part's end, or a second before the video's end when the part runs to it (an ending or
     * preview at the end: the next item comes, as after playing to the end).
     */
    fun skipTo(part: Intro, durationMs: Long): Long =
        if (durationMs > 0 && part.endMs >= durationMs - 1_000) maxOf(0L, durationMs - 1_000) else part.endMs

    const val OPENING = "opening"
    const val ENDING = "ending"
    const val RECAP = "recap"
    const val PREVIEW = "preview"
    val KINDS = setOf(OPENING, ENDING, RECAP, PREVIEW)
}
