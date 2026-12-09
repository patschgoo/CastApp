package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4.13.0: updates by themselves only while CastApp isn't in use; no question only on Android 12+. */
class SelfInstallTest {
    @Test
    fun silentOnlyFromAndroid12() {
        assertFalse(SelfInstall.silentPossible(30)) // Shield, Fire TV
        assertTrue(SelfInstall.silentPossible(31))
    }

    @Test
    fun waitsWhileInUse() {
        assertEquals("", InUse.busyReason(false, emptyList()))
        assertTrue(InUse.busyReason(true, emptyList()).isNotEmpty())
        // CastApp TV's receiver runs all day: it doesn't hold the update back (it comes back after it)
        assertEquals("", InUse.busyReason(false, listOf("io.github.patschgoo.castapp.tv.TvReceiverService")))
        assertTrue(InUse.busyReason(false, listOf("io.github.patschgoo.castapp.service.CastService")).contains("CastService"))
        assertTrue(InUse.busyReason(false, listOf("io.github.patschgoo.castapp.iptv.RecordingService")).isNotEmpty())
    }

    @Test
    fun alwaysOnNamesTheRealService() {
        for (name in InUse.ALWAYS_ON) Class.forName(name, false, javaClass.classLoader)
    }
}
