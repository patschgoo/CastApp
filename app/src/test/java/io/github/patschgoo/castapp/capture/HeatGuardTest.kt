package io.github.patschgoo.castapp.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeatGuardTest {
    @Test
    fun aHotPhoneStepsDownOneQualityAtATime() {
        assertEquals(720, HeatGuard.lowerHeight(1080, HeatGuard.SEVERE))
        assertEquals(480, HeatGuard.lowerHeight(720, HeatGuard.SEVERE + 1))
        assertNull("480p is the lowest step", HeatGuard.lowerHeight(480, 6))
    }

    @Test
    fun aWarmPhoneKeepsItsQuality() {
        assertNull(HeatGuard.lowerHeight(1080, 0))
        assertNull(HeatGuard.lowerHeight(1080, HeatGuard.SEVERE - 1))
    }
}
