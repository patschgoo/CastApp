package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** No regex in the app that Android's ICU engine refuses (copied from AniBox for Android's URegexTest). */
class IcuRegexTest {
    /**
     * Patterns the JVM's regex engine takes but Android's ICU engine refuses: a bare "}" outside a quantifier, the
     * inline flag "(?U)" and Java-only "\p{javaX}" classes. They pass every JVM test and then crash the class that
     * holds them on a device (AniBox for Android 0.36.3 and 0.44.1; review CODE-005). Plain strings, raw strings
     * (Regex("""…""")) and "…".toRegex() are all read. A bare "]" is fine for ICU (its must-quote list is
     * * ? + [ ( ) { } ^ $ | \ .). The same test is in AniBox for Android (home/URegexTest.kt).
     */
    @Test fun noPatternAndroidRefuses() {
        val src = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java") }.firstOrNull { it.isDirectory }
            ?: File("src/main/java")
        val bad = ArrayList<String>()
        src.walk().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            for ((pattern, shown) in patterns(f.readText())) {
                if (bareClose(pattern)) bad += "${f.name}: bare }: $shown"
                if ("\\p{java" in pattern) bad += "${f.name}: \\p{java…}: $shown"
                if ("(?U)" in pattern) bad += "${f.name}: (?U): $shown"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    private val calls = "(?:Regex|uRegex|toRegex|Pattern\\.compile|toPattern)\\(\\s*"
    private val plainCall = Regex(calls + "\"(?!\"\")((?:[^\"\\\\]|\\\\.)*)\"")
    private val rawCall = Regex(calls + "\"\"\"([\\s\\S]*?)\"\"\"(?!\")")
    private val plainToRegex = Regex("(?<!\")\"((?:[^\"\\\\\\n]|\\\\.)*)\"\\s*\\.toRegex\\(")
    private val rawToRegex = Regex("\"\"\"((?:(?!\"\"\")[\\s\\S])*?)\"\"\"\\s*\\.toRegex\\(")
    private val template = Regex("""(?<!\\)\$\{[^}]*\}""")

    /** Every regex literal in [code]: (the pattern as the regex engine sees it, the text as written). */
    internal fun patterns(code: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        // a plain string's text ("\\[" -> "\["), with Kotlin templates ${...} left out
        fun plain(s: String) = template.replace(s, "X").replace("\\\\", "\\")
        for (m in plainCall.findAll(code)) out += plain(m.groupValues[1]) to m.groupValues[1]
        for (m in plainToRegex.findAll(code)) out += plain(m.groupValues[1]) to m.groupValues[1]
        for (m in rawCall.findAll(code)) out += template.replace(m.groupValues[1], "X") to m.groupValues[1]
        for (m in rawToRegex.findAll(code)) out += template.replace(m.groupValues[1], "X") to m.groupValues[1]
        return out
    }

    private fun bareClose(p: String): Boolean {
        var i = 0
        var inClass = false
        var quant = false
        while (i < p.length) {
            val c = p[i]
            when {
                c == '\\' -> {
                    // \p{L}, \P{Mn}, \x{263A}: those braces belong to the escape
                    val end = if (p.getOrNull(i + 1) in setOf('p', 'P', 'x', 'N') && p.getOrNull(i + 2) == '{') p.indexOf('}', i + 3) else -1
                    i = if (end > 0) end else i + 1
                }
                inClass -> if (c == ']') inClass = false
                c == '[' -> { inClass = true; if (p.getOrNull(i + 1) == '^') i++; if (p.getOrNull(i + 1) == ']') i++ }
                c == '{' -> quant = Regex("\\{\\d+(,\\d*)?\\}").find(p, i)?.range?.first == i
                c == '}' -> { if (!quant) return true; quant = false }
            }
            i++
        }
        return false
    }

    @Test fun bareClosingBracesAreFound() {
        assertTrue(bareClose("\\{[^}]*}"))
        assertTrue(!bareClose("\\[[^\\]]*]")) // a bare "]" is fine for ICU
        assertTrue(!bareClose("\\[[^\\]]*\\]|\\{[^}]*\\}|a{1,3}|[\\p{L}]"))
    }

    @Test fun rawStringsAndToRegexAreRead() {
        val q = "\"\"\""
        val code = "val a = Regex(${q}\\{[^}]*}$q)\nval b = \"x}\".toRegex()\nval c = ${q}y}$q.toRegex()\nval d = Regex(\"\\\\d{2}\")\n" +
            "val e = Regex(\"(?U)\\\\w\")\nval f = Regex(\"\\\\p{javaLowerCase}\")"
        val got = patterns(code).map { it.first }
        assertEquals(setOf("\\{[^}]*}", "x}", "y}", "\\d{2}", "(?U)\\w", "\\p{javaLowerCase}"), got.toSet())
        assertEquals(setOf("\\{[^}]*}", "x}", "y}"), got.filter { bareClose(it) }.toSet())
    }
}
