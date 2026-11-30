package io.github.patschgoo.castapp.support

import io.github.patschgoo.castapp.R
import java.util.Locale

/**
 * CastApp's help (Help screen). Each topic is one string resource `hlp_t_<id>` in strings_help.xml (English
 * and German), written as: title line, "group:", "see:", "> summary", numbered steps, "- good to know",
 * **bold** for a button. The sources are tools/help/en.md and de.md; tools/help/gen.py writes the XML.
 */
object HelpTopics {
    /** Groups in the order they show. */
    val GROUPS = listOf(
        "start" to R.string.hlp_g_start,
        "watching" to R.string.hlp_g_watching,
        "sources" to R.string.hlp_g_sources,
        "tv" to R.string.hlp_g_tv,
        "fix" to R.string.hlp_g_fix,
    )

    /** Topics in the order they show. */
    val TOPICS = listOf(
        "cast" to R.string.hlp_t_cast,
        "mirror" to R.string.hlp_t_mirror,
        "screenoff" to R.string.hlp_t_screenoff,
        "castingcard" to R.string.hlp_t_castingcard,
        "extras" to R.string.hlp_t_extras,
        "remote" to R.string.hlp_t_remote,
        "subs" to R.string.hlp_t_subs,
        "castapptv" to R.string.hlp_t_castapptv,
        "several" to R.string.hlp_t_several,
        "party" to R.string.hlp_t_party,
        "plex" to R.string.hlp_t_plex,
        "network" to R.string.hlp_t_network,
        "away" to R.string.hlp_t_away,
        "channels" to R.string.hlp_t_channels,
        "web" to R.string.hlp_t_web,
        "anibox" to R.string.hlp_t_anibox,
        "notfound" to R.string.hlp_t_notfound,
        "noplay" to R.string.hlp_t_noplay,
        "debug" to R.string.hlp_t_debug,
    )
}

data class HelpTopic(
    val id: String,
    val title: String,
    val group: String,
    val summary: String,
    val steps: List<String>,
    val notes: List<String>,
    val see: List<String>,
) {
    fun matches(query: String): Boolean {
        val words = query.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
        val all = (listOf(title, summary) + steps + notes).joinToString(" ").lowercase(Locale.ROOT)
        return words.all { it in all }
    }

    companion object {
        private val STEP = Regex("^\\d+\\.\\s+")

        fun parse(id: String, text: String): HelpTopic {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            var group = ""
            var summary = ""
            val steps = mutableListOf<String>()
            val notes = mutableListOf<String>()
            var see = emptyList<String>()
            for (l in lines.drop(1)) when {
                l.startsWith("group:") -> group = l.substringAfter(':').trim()
                l.startsWith("see:") -> see = l.substringAfter(':').split(',').map { it.trim() }.filter { it.isNotEmpty() }
                l.startsWith("> ") -> summary = l.drop(2)
                l.startsWith("- ") -> notes += l.drop(2)
                STEP.containsMatchIn(l) -> steps += l.replaceFirst(STEP, "")
            }
            return HelpTopic(id, lines.firstOrNull().orEmpty(), group, summary, steps, notes, see)
        }
    }
}
