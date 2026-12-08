package io.github.patschgoo.castapp.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekCoalescerTest {
    @Test fun keepsOnlyTheLatestTarget() {
        val c = SeekCoalescer()
        c.request(10_000, 0)
        c.request(20_000, 700)
        assertEquals(20_000L, c.pending())
        assertEquals(20_000L, c.take())
        assertNull(c.take())
    }

    @Test fun waitsForQuietTime() {
        val c = SeekCoalescer()
        c.request(5_000, 1_000)
        assertEquals(400L, c.waitMs(1_200))
        assertEquals(0L, c.waitMs(1_700))
    }

    @Test fun addDoesNotOverflowOrGoNegative() {
        assertEquals(Long.MAX_VALUE, SeekCoalescer.add(5_000, Long.MAX_VALUE))
        assertEquals(0L, SeekCoalescer.add(5_000, Long.MIN_VALUE))
        assertEquals(0L, SeekCoalescer.add(1_000, -5_000))
        assertEquals(8_000L, SeekCoalescer.add(5_000, 3_000))
    }
}
