package io.github.patschgoo.castapp.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4.10.0: the app that started the playing list controls it without the automation switch. */
class OwnerControlTest {
    private val key = "0123456789abcdef0123456789abcdef"
    private val owner = ReportTarget("io.github.patschgoo.anibox", key, listOf("content://a/1"), listOf("e1"))

    private fun parse(action: String, extras: Map<String, Any?>, who: ReportTarget? = owner, caller: CallerEvidence = CallerEvidence.NONE) =
        AutomationParser.parseOwnerControl(action, MapExtras(extras), who, caller)

    @Test
    fun theRightKeyControls() {
        assertEquals(ParsedRequest.Accepted(AutomationCommand.PlayPause), parse(AutomationApi.ACTION_PLAY_PAUSE, mapOf("request_id" to key)))
        assertEquals(ParsedRequest.Accepted(AutomationCommand.Stop), parse(AutomationApi.ACTION_STOP, mapOf("request_id" to key)))
        assertEquals(ParsedRequest.Accepted(AutomationCommand.Seek(null, -10_000)), parse(AutomationApi.ACTION_SEEK, mapOf("request_id" to key, "by_ms" to -10_000L)))
        assertEquals(ParsedRequest.Accepted(AutomationCommand.Seek(90_000, null)), parse(AutomationApi.ACTION_SEEK, mapOf("request_id" to key, "position_ms" to "90000")))
        assertTrue(parse(AutomationApi.ACTION_SEEK, mapOf("request_id" to key)) is ParsedRequest.Rejected)
    }

    @Test
    fun anythingElseFallsBackToTheUsualRules() {
        assertNull(parse(AutomationApi.ACTION_PLAY_PAUSE, mapOf("request_id" to "wrong-key-wrong-key-wrong")))
        assertNull(parse(AutomationApi.ACTION_PLAY_PAUSE, emptyMap()))
        assertNull(parse(AutomationApi.ACTION_PLAY_PAUSE, mapOf("request_id" to key), who = null))
        // not a control of the running list
        assertNull(parse(AutomationApi.ACTION_CAST_URL, mapOf("request_id" to key, "url" to "https://x/a.mp4")))
        assertNull(parse(AutomationApi.ACTION_MIRROR, mapOf("request_id" to key)))
        // a short request id is no key
        val weak = ReportTarget("io.github.patschgoo.anibox", "req-1", listOf("u"), listOf(null))
        assertNull(parse(AutomationApi.ACTION_STOP, mapOf("request_id" to "req-1"), who = weak))
        // another app that shares its identity (Android 14+) is refused even with the key
        assertNull(parse(AutomationApi.ACTION_STOP, mapOf("request_id" to key), caller = CallerEvidence(sharedIdentity = "com.other", sdk = 34)))
        assertEquals(ParsedRequest.Accepted(AutomationCommand.Stop),
            parse(AutomationApi.ACTION_STOP, mapOf("request_id" to key), caller = CallerEvidence(sharedIdentity = "io.github.patschgoo.anibox", sdk = 34)))
    }
}
