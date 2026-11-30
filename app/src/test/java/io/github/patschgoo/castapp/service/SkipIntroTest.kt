package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.capture.Chapter
import io.github.patschgoo.castapp.capture.MkvChapters
import io.github.patschgoo.castapp.stream.MediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

class SkipIntroTest {
    @Test
    fun theOpeningChapterIsTheIntro() {
        val chapters = listOf(
            Chapter(0, 90_000, "Prologue"),
            Chapter(90_000, 180_000, "Opening"),
            Chapter(180_000, 1_200_000, "Part A"),
        )
        assertEquals(Intro(90_000, 180_000), SkipIntro.fromChapters(chapters))
    }

    @Test
    fun namesLikeOp1AndVorspannCount() {
        assertEquals(Intro(0, 85_000), SkipIntro.fromChapters(listOf(Chapter(0, 85_000, "OP1"), Chapter(85_000, 600_000, "A"))))
        assertEquals(Intro(0, 60_000), SkipIntro.fromChapters(listOf(Chapter(0, 0, "Vorspann"), Chapter(60_000, 0, "Teil 1"))))
        assertNull(SkipIntro.fromChapters(listOf(Chapter(0, 85_000, "Operation"), Chapter(85_000, 600_000, "A"))))
    }

    @Test
    fun tooShortTooLongOrTooLateIsNoIntro() {
        assertNull(SkipIntro.valid(0, 5_000))
        assertNull(SkipIntro.valid(0, 10 * 60_000))
        assertNull(SkipIntro.valid(20 * 60_000, 20 * 60_000 + 90_000))
    }

    @Test
    fun theButtonShowsWhileTheOpeningPlays() {
        val intro = Intro(10_000, 100_000)
        assertFalse(SkipIntro.showsAt(intro, 5_000))
        assertTrue(SkipIntro.showsAt(intro, 10_000))
        assertTrue(SkipIntro.showsAt(intro, 97_000))
        assertFalse("gone just before the end", SkipIntro.showsAt(intro, 99_000))
        assertFalse(SkipIntro.showsAt(null, 50_000))
    }

    @Test
    fun chaptersAreReadFromAnMkv() {
        // src/test/resources/media/chapters.mkv (FFmpeg): Prologue 0–2 s, Opening 2–4.5 s, Part A 4.5–6 s.
        val data = javaClass.getResourceAsStream("/media/chapters.mkv")!!.readBytes()
        val source = object : MediaSource {
            override val length: Long = data.size.toLong()
            override fun open(offset: Long): InputStream = data.inputStream(offset.toInt(), data.size - offset.toInt())
        }
        val chapters = MkvChapters.read(source)
        assertEquals(listOf("Prologue", "Opening", "Part A"), chapters.map { it.title })
        assertEquals(listOf(0L, 2_000L, 4_500L), chapters.map { it.startMs })
        assertEquals(4_500L, chapters[1].endMs)
    }
}
