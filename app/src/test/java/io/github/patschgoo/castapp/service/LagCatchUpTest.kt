package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.service.LagCatchUp.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LagCatchUpTest {
    @Test
    fun speedsUpWhenBehindAndBackToNormalWhenClose() {
        val p = LagCatchUp()
        assertEquals(Action.NONE, p.next(0.8, fast = false, rateWorks = true, nowMs = 0))
        assertEquals(Action.SPEED_UP, p.next(1.2, fast = false, rateWorks = true, nowMs = 3_000))
        assertEquals(Action.NONE, p.next(0.9, fast = true, rateWorks = true, nowMs = 4_500))
        assertEquals(Action.NORMAL, p.next(0.5, fast = true, rateWorks = true, nowMs = 6_000))
    }

    @Test
    fun noSpeedUpWhenTheTvRefusedIt() {
        val p = LagCatchUp()
        assertEquals(Action.NONE, p.next(2.0, fast = false, rateWorks = false, nowMs = 0))
    }

    @Test
    fun restartsOnlyAfterTwoFarBehindChecksAndNotTooOften() {
        val p = LagCatchUp(maxRestarts = 2, restartGapMs = 60_000)
        assertEquals(Action.SPEED_UP, p.next(5.0, fast = false, rateWorks = true, nowMs = 0))
        assertEquals(Action.RESTART, p.next(5.0, fast = true, rateWorks = true, nowMs = 2_000))
        // Far behind again soon after: wait out the gap.
        p.next(5.0, fast = false, rateWorks = false, nowMs = 10_000)
        assertEquals(Action.NONE, p.next(5.0, fast = false, rateWorks = false, nowMs = 14_000))
        assertEquals(Action.RESTART, p.next(5.0, fast = false, rateWorks = false, nowMs = 62_000))
        // Limit reached.
        p.next(5.0, fast = false, rateWorks = false, nowMs = 200_000)
        assertEquals(Action.NONE, p.next(5.0, fast = false, rateWorks = false, nowMs = 204_000))
        assertEquals(2, p.restarts)
    }

    @Test
    fun threeSecondsBehindTwiceRestarts() {
        val p = LagCatchUp()
        p.next(3.5, fast = false, rateWorks = false, nowMs = 0)
        assertEquals(Action.RESTART, p.next(3.5, fast = false, rateWorks = false, nowMs = 3_000))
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
