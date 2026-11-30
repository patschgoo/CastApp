package io.github.patschgoo.castapp.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondLanguageTest {
    @Test
    fun theFirstOtherSourceInTheLanguageIsPicked() {
        val candidates = listOf("file0" to "de", "track1" to "eng", "track2" to "en", "file1" to "ger")
        assertEquals("track1", SecondSubtitles.pick("en", "file0", candidates))
        assertEquals("file1", SecondSubtitles.pick("de", "file0", candidates))
    }

    @Test
    fun neverThePrimaryNorWithoutOne() {
        assertNull(SecondSubtitles.pick("en", "track1", listOf("track1" to "en")))
        assertNull(SecondSubtitles.pick("en", null, listOf("track1" to "en")))
        assertNull("off", SecondSubtitles.pick("", "a", listOf("b" to "en")))
    }

    @Test
    fun theSecondLanguageGoesToTheTop() {
        val first = listOf(Cue(1.0, 2.0, "Hallo"), Cue(5.0, 6.0, "Tschüss"))
        val second = listOf(Cue(1.1, 2.0, "Hello"))
        val both = CueBuilder.withSecond(first, second)
        assertEquals(listOf("Hallo", "Hello", "Tschüss"), both.map { it.text })
        assertTrue(both[1].top)
        assertTrue(CueBuilder.toWebVtt(both).contains("line:0 position:50% align:center"))
        assertTrue(CueBuilder.toSrt(both).contains("{\\an8}Hello"))
        assertEquals(first, CueBuilder.withSecond(first, emptyList()))
    }
}
