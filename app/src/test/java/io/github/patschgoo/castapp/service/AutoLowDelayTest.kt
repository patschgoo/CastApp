package io.github.patschgoo.castapp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoLowDelayTest {
    @Test
    fun stallGoesLowAndAGoodMinuteGoesBack() {
        val a = AutoLowDelay()
        assertNull(a.check(0, 1.3, stalled = false, weakWifi = false))
        assertEquals("the TV stalled", a.check(3_000, null, stalled = true, weakWifi = false))
        assertTrue(a.low)
        assertNull(a.check(6_000, 1.5, false, false))
        assertNull(a.check(60_000, 1.5, false, false))
        assertEquals("", a.check(66_000, 1.5, false, false))
        assertFalse(a.low)
    }

    @Test
    fun behindNeedsTwoChecks() {
        val a = AutoLowDelay()
        assertNull(a.check(0, 4.0, false, false))
        assertTrue(a.check(3_000, 4.0, false, false)!!.contains("4.0 s behind"))
    }

    @Test
    fun onceBehindThenFineDoesNothing() {
        val a = AutoLowDelay()
        assertNull(a.check(0, 4.0, false, false))
        assertNull(a.check(3_000, 1.0, false, false))
        assertNull(a.check(6_000, 4.0, false, false))
        assertFalse(a.low)
    }

    @Test
    fun weakWifiKeepsItLow() {
        val a = AutoLowDelay()
        assertEquals("weak 2.4 GHz Wi-Fi", a.check(0, 1.0, false, weakWifi = true))
        assertNull(a.check(120_000, 1.0, false, weakWifi = true))
        assertTrue(a.low)
    }

    @Test
    fun comingBackSoonStaysLow() {
        val a = AutoLowDelay()
        a.check(0, null, true, false)
        assertNull(a.check(3_000, 1.0, false, false))
        assertEquals("", a.check(63_000, 1.0, false, false))
        assertFalse(a.low)
        a.check(100_000, null, true, false)
        assertTrue(a.stuck)
        assertNull(a.check(500_000, 1.0, false, false))
        assertTrue(a.low)
        assertEquals(2, a.switches)
    }

    @Test
    fun lowIsSixtyPercent() = assertEquals(2_700_000, AutoLowDelay.lowBps(4_500_000))

    /** 4.9.10: switching away from Auto puts it back to full. */
    @Test
    fun resetGoesBackToFull() {
        val a = AutoLowDelay()
        a.check(0, null, stalled = true, weakWifi = false)
        assertTrue(a.low)
        a.reset()
        assertFalse(a.low)
        assertFalse(a.stuck)
    }

    /** B7: a weak 2.4 GHz signal alone must not lower DLNA, AirPlay or Roku casts. */
    @Test
    fun autoOnlyForCastAndCastAppTv() {
        val kinds = io.github.patschgoo.castapp.discovery.DeviceKind.entries
        assertTrue(AutoLowDelay.appliesTo(io.github.patschgoo.castapp.discovery.DeviceKind.CAST, false))
        assertTrue(AutoLowDelay.appliesTo(io.github.patschgoo.castapp.discovery.DeviceKind.DLNA, true))
        assertFalse(AutoLowDelay.appliesTo(io.github.patschgoo.castapp.discovery.DeviceKind.DLNA, false))
        assertTrue(kinds.filter { it != io.github.patschgoo.castapp.discovery.DeviceKind.CAST }.none { AutoLowDelay.appliesTo(it, false) })
    }
}
