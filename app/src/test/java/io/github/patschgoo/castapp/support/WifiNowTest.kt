package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiNowTest {
    @Test
    fun channels() {
        assertEquals(1, WifiNow.channelOf(2412))
        assertEquals(13, WifiNow.channelOf(2472))
        assertEquals(36, WifiNow.channelOf(5180))
        assertEquals(0, WifiNow.channelOf(0))
    }

    @Test
    fun accessPointTailOnlyWhenReal() {
        assertNull(WifiNow.tailOf("02:00:00:00:00:00"))
        assertNull(WifiNow.tailOf(null))
        assertEquals("4f", WifiNow.tailOf("AA:BB:CC:DD:EE:4F"))
    }

    @Test
    fun weakOnlyOn24() {
        assertTrue(WifiNow(-70, 72, "2.4 GHz", 6, null).weak)
        assertFalse(WifiNow(-48, 72, "2.4 GHz", 6, null).weak)
        assertFalse(WifiNow(-80, 400, "5 GHz", 36, null).weak)
        assertEquals("-50 dBm, link 540 Mbit/s, 5 GHz, channel 36", WifiNow(-50, 540, "5 GHz", 36, null).describe())
    }
}
