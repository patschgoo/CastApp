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
}
