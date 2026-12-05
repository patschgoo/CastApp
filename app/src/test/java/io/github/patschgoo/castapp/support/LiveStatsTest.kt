package io.github.patschgoo.castapp.support

import io.github.patschgoo.castapp.settings.CastSettings
import io.github.patschgoo.castapp.settings.Resolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStatsTest {
    @Test
    fun secondsCollectWhatWasSentAndReportShowsThem() {
        LiveStats.begin(nowMs = 0)
        LiveStats.player("Google's standard Cast player, MP4 (Low latency mode)", 0)
        LiveStats.video("720p 30 fps H.264")
        repeat(30) { LiveStats.frame() }
        LiveStats.sent(500_000)
        LiveStats.backlog(120_000)
        LiveStats.dropped()
        LiveStats.lag(1.4, nowMs = 900)
        LiveStats.tick(4500, nowMs = 1_000)
        val s = LiveStats.current(nowMs = 1_000)
        assertEquals(4000, s.last!!.sentKbps)
        assertEquals(30, s.last!!.fps)
        assertEquals(120, s.last!!.backlogMs)
        assertEquals(1, s.drops)
        assertEquals(1.4, s.last!!.lagS!!, 1e-9)

        val text = LiveStats.report(listOf("CastApp 4.9.5"), listOf("Connecting to 192.168.178.42:8009"), nowMs = 1_000)
        assertTrue(text, text.contains("TV behind phone: 1.4 s"))
        assertTrue(text, text.contains("720p 30 fps H.264"))
        assertTrue(text, text.contains("x.x.x.42:8009"))
        assertFalse(text, text.contains("192.168"))
        LiveStats.end()
    }

    @Test
    fun oldLagIsNotRepeatedInNewSeconds() {
        LiveStats.begin(nowMs = 0)
        LiveStats.lag(2.0, nowMs = 0)
        LiveStats.tick(1000, nowMs = 20_000)
        assertNull(LiveStats.current(nowMs = 20_000).last!!.lagS)
        LiveStats.end()
    }

    @Test
    fun lowDelayCapsPictureAndBitrate() {
        val s = CastSettings(resolution = Resolution.P1080, fps = 60, lowDelayMode = io.github.patschgoo.castapp.settings.LowDelayMode.ON).forMirroring()
        assertEquals(Resolution.P720, s.resolution)
        assertEquals(30, s.fps)
        assertEquals(4_500_000 * 3 / 5, s.effectiveBitrate)
        val normal = CastSettings(resolution = Resolution.P1080, fps = 60)
        assertEquals(normal, normal.forMirroring())
    }

    /** 4.9.10: IPv6 addresses are masked too; clock times stay. */
    @Test
    fun masksIpv6ButNotTimes() {
        assertEquals("TV x.x.x.42 at 12:30:45", LiveStats.maskAddresses("TV 192.168.1.42 at 12:30:45"))
        assertEquals("TV x:…:7 found", LiveStats.maskAddresses("TV 2001:db8:1:2:3:4:5:7 found"))
        assertEquals("TV x:…:1 found", LiveStats.maskAddresses("TV fe80::1%wlan0 found"))
    }

    /** 4.9.10: an old cast's late teardown leaves the new cast's numbers running. */
    @Test
    fun oldEndDoesNotStopNewCount() {
        val old = LiveStats.begin(nowMs = 0)
        val new = LiveStats.begin(nowMs = 0)
        LiveStats.end(old)
        assertTrue(LiveStats.current().running)
        LiveStats.end(new)
        assertFalse(LiveStats.current().running)
    }

    /** D9: the report has the Wi-Fi signal and the Auto-lowered flag of every second. */
    @Test
    fun reportRowsCarryWifiAndAutoLowered() {
        LiveStats.begin(nowMs = 0)
        LiveStats.tick(4500, nowMs = 1_000, wifiDbm = -48)
        LiveStats.autoLow(true)
        LiveStats.tick(2700, nowMs = 2_000, wifiDbm = null)
        val rows = LiveStats.history()
        assertEquals(-48, rows[0].wifiDbm)
        assertFalse(rows[0].autoLowered)
        assertNull(rows[1].wifiDbm)
        assertTrue(rows[1].autoLowered)
        val text = LiveStats.report(emptyList(), emptyList(), nowMs = 2_000)
        assertTrue(text, text.contains("Wi-Fi dBm  Auto lowered"))
        val lines = text.lines().filter { it.trimStart().startsWith("1 ") || it.trimStart().startsWith("2 ") }
        assertTrue(text, lines[0].contains("-48") && lines[0].trimEnd().endsWith("no"))
        assertTrue(text, lines[1].trimEnd().endsWith("yes"))
        LiveStats.end()
    }
}
