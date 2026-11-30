package io.github.patschgoo.castapp.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnTimelineTest {
    @Test
    fun whatIsBurnedInFollowsTheSetting() {
        assertTrue(CastBurn.STYLED.burnsTrack("text/x-ssa"))
        assertTrue(CastBurn.STYLED.burnsTrack("application/pgs"))
        assertTrue(CastBurn.STYLED.burnsTrack("application/vobsub"))
        assertFalse(CastBurn.STYLED.burnsTrack("application/x-subrip"))
        assertFalse(CastBurn.PICTURES.burnsTrack("text/x-ssa"))
        assertTrue(CastBurn.PICTURES.burnsTrack("application/dvbsubs"))
        assertFalse(CastBurn.OFF.burnsTrack("application/pgs"))

        assertTrue(CastBurn.STYLED.burnsFile("Show - 01.en.ASS"))
        assertTrue(CastBurn.STYLED.burnsFile("http://nas/Show.ssa?token=1"))
        assertFalse(CastBurn.STYLED.burnsFile("Show.srt"))
        assertFalse(CastBurn.PICTURES.burnsFile("Show.ass"))
        // The same names as AniBox's cast_burn_subs.
        assertEquals(listOf("styled", "pictures", "off"), CastBurn.entries.map { it.key })
        assertEquals(CastBurn.STYLED, CastBurn.fromKey(null))
    }

    @Test
    fun overlappingLinesShowTogether() {
        val t = BurnTimeline<String>()
        t.add(500_000, 1_000_000, listOf("a"))
        t.add(1_000_000, 1_000_000, listOf("b"))
        assertEquals(listOf("a"), t.at(700_000).second)
        assertEquals(listOf("a", "b"), t.at(1_200_000).second)
        assertEquals(listOf("b"), t.at(1_600_000).second)
        assertEquals(0L, t.at(2_500_000).first)
        assertNotEquals(t.at(700_000).first, t.at(1_200_000).first)
        assertEquals(t.at(700_000).first, t.at(800_000).first)
    }

    @Test
    fun pictureSubtitlesLastUntilTheNextOne() {
        val t = BurnTimeline<String>()
        // PGS: a picture, then an empty display set that clears it.
        t.add(1_000_000, -1, listOf("picture"))
        t.add(3_000_000, -1, emptyList())
        t.add(5_000_000, -1, listOf("second"))
        assertEquals(listOf("picture"), t.at(2_900_000).second)
        assertEquals(0L, t.at(3_500_000).first)
        assertEquals(listOf("second"), t.at(6_000_000).second)
        // The last one stops after a while.
        assertEquals(0L, t.at(5_000_000 + BurnTimeline.OPEN_END_US).first)
    }

    @Test
    fun thePictureWaitsForTheReader() {
        val t = BurnTimeline<String>()
        assertFalse(t.awaitReadTo(1_000_000, 50))
        Thread {
            Thread.sleep(50)
            t.readTo(2_000_000)
        }.start()
        assertTrue(t.awaitReadTo(1_000_000, 5000))
        t.finish()
        assertTrue(t.awaitReadTo(Long.MAX_VALUE, 10))
    }
}
