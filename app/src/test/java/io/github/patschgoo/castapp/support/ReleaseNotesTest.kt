package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ReleaseNotesTest {
    @Test fun dropsFullChangelogLineAndStars() {
        val body = "Updates by themselves.\r\n- **Settings** switch\r\n\r\n\r\n**Full Changelog**: https://github.com/patschgoo/CastApp/compare/v4.12.1...v4.13.0"
        val t = ReleaseInfo.plainNotes(body)
        assertEquals("Updates by themselves.\n• Settings switch", t)
        assertFalse(t.contains("compare"))
    }

    @Test fun headingsAndLinksBecomePlain() {
        val t = ReleaseInfo.plainNotes("## What's new\n* See [the help](https://example.org/help) and `code`")
        assertEquals("What's new\n• See the help and code", t)
    }

    @Test fun plainTextStaysAsItIs() {
        assertEquals("Fixes.\nMore fixes.", ReleaseInfo.plainNotes("Fixes.\nMore fixes.\n"))
        assertEquals("", ReleaseInfo.plainNotes("**Full Changelog**: https://x/compare/a...b"))
    }

    @Test fun parseUsesPlainNotes() {
        val r = ReleaseInfo.parse("""{"tag_name":"v4.13.1","body":"Fix\n\n**Full Changelog**: https://x/compare/a...b"}""")!!
        assertEquals("Fix", r.notes)
    }
}
