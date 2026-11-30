package io.github.patschgoo.castapp.subtitles

import android.graphics.Color
import androidx.media3.common.text.Cue
import io.github.patschgoo.castapp.stream.MediaSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.InputStream

/**
 * Burning subtitles into a converted video for Chromecasts: the ASS file and the ASS track inside an MKV
 * (src/test/resources, made with FFmpeg: "First line" 0.5–1.5 s, "Sign at the top" ({\an8}) 1.0–2.0 s,
 * "Late line" 4.0–5.5 s) become a timeline, and the painter puts them where they belong.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class SubtitleBurnerTest {
    private fun bytes(path: String) = javaClass.getResourceAsStream(path)!!.readBytes()

    private fun source(path: String): MediaSource {
        val data = bytes(path)
        return object : MediaSource {
            override val length: Long = data.size.toLong()
            override fun open(offset: Long): InputStream = data.inputStream(offset.toInt(), data.size - offset.toInt())
        }
    }

    private fun texts(timeline: BurnTimeline<Cue>, ms: Long) = timeline.at(ms * 1000).second.map { it.text.toString() }

    private fun checkTimeline(timeline: BurnTimeline<Cue>) {
        assertEquals(listOf("First line"), texts(timeline, 700))
        assertEquals(listOf("First line", "Sign at the top"), texts(timeline, 1200).sorted())
        assertEquals(emptyList<String>(), texts(timeline, 3000))
        assertEquals(listOf("Late line"), texts(timeline, 4500))
        assertEquals(emptyList<String>(), texts(timeline, 5800))
    }

    @Test
    fun aStyledSubtitleFileIsReadAtOnce() {
        val timeline = BurnTimeline<Cue>()
        SubtitleBurner.file(bytes("/subtitles/burn.ass")).read(timeline, 0) { false }
        checkTimeline(timeline)
    }

    @Test
    fun theTrackInsideTheVideoIsReadAlongWithThePicture() {
        val timeline = BurnTimeline<Cue>()
        SubtitleBurner.track(source("/media/h264_ass.mkv"), 0).read(timeline, 0) { false }
        checkTimeline(timeline)
        // The picture's samples tell how far the reader got.
        assertTrue(timeline.readToUs >= 5_000_000)
    }

    @Test
    fun aLaterStartReadsOnFromThere() {
        val timeline = BurnTimeline<Cue>()
        SubtitleBurner.track(source("/media/h264_ass.mkv"), 0).read(timeline, 3_500_000) { false }
        assertEquals(listOf("Late line"), texts(timeline, 4500))
    }

    @Test
    fun theSubtitlesArePaintedWhereTheyBelong() {
        val context = RuntimeEnvironment.getApplication()
        val burner = SubtitleBurner(context, SubtitleStyle(), 0, SubtitleBurner.file(bytes("/subtitles/burn.ass")))
        burner.start(0)
        assertTrue(burner.timeline.awaitReadTo(Long.MAX_VALUE, 5000))

        val w = 640
        val h = 360
        fun painted(bmp: android.graphics.Bitmap, fromY: Int, toY: Int): Boolean {
            for (y in fromY until toY step 2) for (x in 0 until w step 2) if (Color.alpha(bmp.getPixel(x, y)) > 0) return true
            return false
        }
        val first = burner.frameAt(700_000, w, h)
        assertNotNull(first)
        assertTrue("the first line at the bottom", painted(first!!.bitmap, h / 2, h))
        assertFalse("nothing at the top yet", painted(first.bitmap, 0, h / 4))
        val firstVersion = first.version
        // Same subtitles a moment later: the same picture, not painted again.
        assertEquals(firstVersion, burner.frameAt(800_000, w, h)!!.version)

        val both = burner.frameAt(1_200_000, w, h)!!
        assertNotEquals(firstVersion, both.version)
        assertTrue("the sign at the top", painted(both.bitmap, 0, h / 4))

        assertNull(burner.frameAt(3_000_000, w, h))
        burner.stop()
        burner.release()
    }

    @Test
    fun theTimingCorrectionMovesThem() {
        val context = RuntimeEnvironment.getApplication()
        // One second later: the first line shows from 1.5 s.
        val burner = SubtitleBurner(context, SubtitleStyle(), 1_000_000, SubtitleBurner.file(bytes("/subtitles/burn.ass")))
        burner.start(0)
        assertTrue(burner.timeline.awaitReadTo(Long.MAX_VALUE, 5000))
        assertNull(burner.frameAt(700_000, 320, 180))
        assertNotNull(burner.frameAt(1_700_000, 320, 180))
        burner.stop()
    }
}
