package io.github.patschgoo.castapp.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class LevelerTest {
    private val rate = 48_000

    /** [seconds] of a stereo tone at [amplitude] (0..1). */
    private fun tone(seconds: Double, amplitude: Double): ShortArray {
        val frames = (rate * seconds).toInt()
        return ShortArray(frames * 2) { i -> (sin(2 * PI * 440 * (i / 2) / rate) * amplitude * 32767).toInt().toShort() }
    }

    private fun rms(data: ShortArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += (data[i] / 32768.0).let { it * it }
        return sqrt(sum / (to - from))
    }

    @Test
    fun aQuietPartIsLiftedSlowly() {
        val leveler = Leveler(rate, 2)
        val quiet = tone(12.0, 0.02)
        // In blocks, as the converter feeds it.
        var i = 0
        while (i < quiet.size) {
            val n = minOf(2048, quiet.size - i)
            leveler.process(quiet, i, n)
            i += n
        }
        val before = 0.02 / sqrt(2.0)
        val after = rms(quiet, quiet.size - rate * 2, quiet.size)
        assertTrue("lifted: $after vs $before", after > before * 3)
        assertTrue("never above four times", leveler.currentGain <= 4.0)
    }

    @Test
    fun aLoudPartIsLoweredAndNeverClips() {
        val leveler = Leveler(rate, 2)
        val loud = tone(8.0, 1.0)
        leveler.process(loud, 0, loud.size)
        assertTrue(leveler.currentGain < 1.0)
        assertTrue(loud.all { abs(it.toInt()) <= 32767 })
        assertTrue(rms(loud, loud.size - rate, loud.size) < 1.0 / sqrt(2.0))
    }

    @Test
    fun silenceIsNotLifted() {
        val leveler = Leveler(rate, 2)
        val silence = ShortArray(rate * 2 * 5)
        leveler.process(silence, 0, silence.size)
        assertEquals(1.0, leveler.currentGain, 0.01)
        assertTrue(silence.all { it.toInt() == 0 })
    }

    @Test
    fun theVolumeChangesAtMostSixDecibelsASecond() {
        val leveler = Leveler(rate, 2)
        val quiet = tone(1.0, 0.01)
        leveler.process(quiet, 0, quiet.size)
        // 6 dB = twice as loud; a second of very quiet sound can't lift more than that.
        assertTrue(leveler.currentGain <= 2.0 + 1e-6)
    }
}
