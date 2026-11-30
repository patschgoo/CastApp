package io.github.patschgoo.castapp.subtitles

/**
 * Two subtitle languages at once (Settings → Subtitles → Second language): next to the subtitles
 * picked, the first other source in that language shows at the top of the picture. [C] is the
 * picker's choice (SubtitleChoice on the phone), each candidate with its language code.
 */
object SecondSubtitles {
    /** The source of [language] to show at the top, never [primary] itself; null when there's none or it's off. */
    fun <C> pick(language: String, primary: C?, candidates: List<Pair<C, String?>>): C? {
        val want = Sidecars.code(language) ?: return null
        if (primary == null) return null
        return candidates.firstOrNull { (c, lang) -> c != primary && Sidecars.code(lang) == want }?.first
    }
}
