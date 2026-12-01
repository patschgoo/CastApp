package io.github.patschgoo.castapp.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameRateMatchTest {
    private val m60 = FrameRateMatch.Mode(1, 3840, 2160, 60f)
    private val m5994 = FrameRateMatch.Mode(2, 3840, 2160, 59.94f)
    private val m24 = FrameRateMatch.Mode(3, 3840, 2160, 24f)
    private val m23976 = FrameRateMatch.Mode(4, 3840, 2160, 23.976f)
    private val m50 = FrameRateMatch.Mode(5, 3840, 2160, 50f)
    private val hd24 = FrameRateMatch.Mode(6, 1920, 1080, 23.976f)
    private val all = listOf(m60, m5994, m24, m23976, m50, hd24)

    @Test fun animeAt23976GoesTo23976SameSize() {
        assertEquals(m23976, FrameRateMatch.pick(all, m60, 23.976f))
    }

    @Test fun twentyFiveGoesToFifty() {
        assertEquals(m50, FrameRateMatch.pick(all, m60, 25f))
    }

    @Test fun staysWhenTheCurrentRateFits() {
        assertNull(FrameRateMatch.pick(all, m60, 30f))
        assertNull(FrameRateMatch.pick(all, m5994, 29.97f))
    }

    @Test fun leavesSixtyForAnExactFit() {
        assertEquals(m5994, FrameRateMatch.pick(all, m60, 29.97f))
        assertEquals(m5994, FrameRateMatch.pick(all, m60, 59.94f))
        assertNull(FrameRateMatch.pick(listOf(m60, m24), m60, 29.97f))  // 60 is the closest there is
    }

    @Test fun prefers23976Over24AndUses24OnlyWithout() {
        assertEquals(m23976, FrameRateMatch.pick(all, m24, 23.976f))
        assertEquals(m23976, FrameRateMatch.pick(listOf(m24, m23976, m60), m60, 23.976f))
        assertEquals(m24, FrameRateMatch.pick(listOf(m60, m24), m60, 23.976f))
        assertNull(FrameRateMatch.pick(listOf(m60, m24), m24, 23.976f))
    }

    @Test fun neverChangesSizeAndIgnoresOddRates() {
        assertNull(FrameRateMatch.pick(listOf(m60, hd24), m60, 23.976f))
        assertNull(FrameRateMatch.pick(all, m60, 0f))
        assertNull(FrameRateMatch.pick(all, m60, 500f))
    }
}
