package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.service.LagCatchUp.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LagCatchUpTest {
    @Test
    fun speedsUpWhenBehindAndBackToNormalWhenClose() {
        val p = LagCatchUp()
        assertEquals(Action.None, p.next(2.0, rate = 1.0, rateWorks = true, nowMs = 0))
        assertEquals(Action.Rate(1.1), p.next(3.0, rate = 1.0, rateWorks = true, nowMs = 3_000))
        assertEquals(Action.None, p.next(2.2, rate = 1.1, rateWorks = true, nowMs = 4_500))
        // Back to normal at about 2 s: the user's Chromecast ran dry at 1.4 s.
        assertEquals(Action.Rate(1.0), p.next(1.7, rate = 1.1, rateWorks = true, nowMs = 6_000))
    }

    @Test
    fun noJumpsByDefaultOnlySpeed() {
        val p = LagCatchUp()
        assertEquals(Action.Rate(1.25), p.next(12.6, rate = 1.0, rateWorks = true, nowMs = 0))
        assertEquals(0, p.jumps)
    }

    @Test
    fun farBehindJumpsToNearTheNewestPicture() {
        // The user's Chromecast, 1 Dec 2026: 28.7 s behind right after it started playing.
        val p = LagCatchUp(jumpAboveS = 2.5)
        val a = p.next(28.7, rate = 1.0, rateWorks = true, nowMs = 0)
        assertTrue(a is Action.Jump)
        assertEquals(28.7 - LagCatchUp.TARGET_S, (a as Action.Jump).byS, 1e-9)
        // It worked: close now, nothing to do.
        assertEquals(Action.None, p.next(1.0, rate = 1.0, rateWorks = true, nowMs = 3_000))
        assertTrue(p.jumpsWork)
    }

    @Test
    fun aJumpThatDidNotHelpIsNotRepeatedAndSpeedTakesOver() {
        val p = LagCatchUp(jumpAboveS = 2.5)
        assertTrue(p.next(20.0, rate = 1.0, rateWorks = true, nowMs = 0) is Action.Jump)
        assertEquals(Action.Rate(1.25), p.next(20.5, rate = 1.0, rateWorks = true, nowMs = 10_000))
        assertFalse(p.jumpsWork)
        assertEquals(Action.None, p.next(20.0, rate = 1.25, rateWorks = true, nowMs = 30_000))
        assertEquals(1, p.jumps)
    }

    @Test
    fun jumpsAreSpacedOut() {
        val p = LagCatchUp(jumpAboveS = 2.5, jumpGapMs = 8_000)
        assertTrue(p.next(10.0, rate = 1.0, rateWorks = false, nowMs = 0) is Action.Jump)
        // It helped (down to 4 s), but the next jump waits for the gap.
        assertEquals(Action.None, p.next(4.0, rate = 1.0, rateWorks = false, nowMs = 3_000))
        assertTrue(p.next(4.0, rate = 1.0, rateWorks = false, nowMs = 9_000) is Action.Jump)
    }

    @Test
    fun noSpeedChangeWhenTheTvRefusedIt() {
        val p = LagCatchUp()
        assertEquals(Action.None, p.next(3.0, rate = 1.0, rateWorks = false, nowMs = 0))
    }

    @Test
    fun lagOnlyFromNumbersOnTheSameTimeline() {
        assertEquals(1.5, LagCatchUp.lagSeconds(11_500_000, 10.0)!!, 1e-9)
        assertEquals(0.0, LagCatchUp.lagSeconds(10_000_000, 10.4)!!, 1e-9) // reply raced the sender
        assertNull(LagCatchUp.lagSeconds(-1, 10.0)) // no stream open
        assertNull(LagCatchUp.lagSeconds(5_000_000, 0.0)) // not started
        assertNull(LagCatchUp.lagSeconds(1_000_000, 50.0)) // a new stream: different timeline
        assertNull(LagCatchUp.lagSeconds(500_000_000, 10.0))
        assertNull(LagCatchUp.lagSeconds(5_000_000, Double.NaN))
    }
}
