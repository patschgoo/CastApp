package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The help topics: both languages alike, every topic listed in HelpTopics, every "see" a real topic. */
class HelpTopicsTest {
    private fun read(dir: String): Map<String, String> {
        val f = listOf("src/main/res/$dir/strings_help.xml", "app/src/main/res/$dir/strings_help.xml").map(::File).first { it.exists() }
        return Regex("<string name=\"([a-z_]+)\">(.*?)</string>").findAll(f.readText()).associate { m ->
            m.groupValues[1] to m.groupValues[2].replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("\\\\", "\\")
        }
    }

    private val en = read("values")
    private val de = read("values-de")

    private fun topics(m: Map<String, String>) =
        m.filterKeys { it.startsWith("hlp_t_") }.map { (k, v) -> HelpTopic.parse(k.removePrefix("hlp_t_"), v) }

    @Test fun parses() {
        val t = HelpTopic.parse("a", "Title\ngroup: start\nsee: b, c\n> Short.\n1. One **Two**\n2. Three\n- Note")
        assertEquals("Title", t.title)
        assertEquals(listOf("b", "c"), t.see)
        assertEquals(listOf("One **Two**", "Three"), t.steps)
        assertEquals(listOf("Note"), t.notes)
        assertTrue(t.matches("two"))
    }

    @Test fun bothLanguagesAlike() {
        val e = topics(en).associateBy { it.id }
        val d = topics(de).associateBy { it.id }
        assertEquals(e.keys, d.keys)
        assertEquals(HelpTopics.TOPICS.map { it.first }.toSet(), e.keys)
        assertEquals(HelpTopics.GROUPS.map { "hlp_g_" + it.first }.toSet(), en.keys.filter { it.startsWith("hlp_g_") }.toSet())
        for ((id, t) in e) {
            val g = d.getValue(id)
            assertEquals(id, t.group, g.group)
            assertEquals(id, t.see, g.see)
            assertEquals(id, t.steps.size, g.steps.size)
            assertEquals(id, t.notes.size, g.notes.size)
        }
    }

    @Test fun everythingPointsSomewhere() {
        val groups = HelpTopics.GROUPS.map { it.first }
        for (lang in listOf(en, de)) for (t in topics(lang)) {
            assertTrue("${t.id}: title", t.title.isNotBlank())
            assertTrue("${t.id}: summary", t.summary.isNotBlank())
            assertTrue("${t.id}: group ${t.group}", t.group in groups)
            assertTrue("${t.id}: empty", t.steps.isNotEmpty() || t.notes.isNotEmpty())
            t.see.forEach { assertTrue("${t.id}: see $it", HelpTopics.TOPICS.any { p -> p.first == it }) }
            (t.steps + t.notes + t.summary).forEach { assertTrue("${t.id}: unclosed ** in $it", it.split("**").size % 2 == 1) }
        }
    }
}
