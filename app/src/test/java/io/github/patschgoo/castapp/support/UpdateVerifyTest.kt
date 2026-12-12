package io.github.patschgoo.castapp.support

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SEC-006: the update's SHA-256 and signing key are checked before Android gets the file. */
class UpdateVerifyTest {
    private val a = "a".repeat(64)
    private val b = "b".repeat(64)

    @Test fun checksumForTheNamedFile() {
        val text = "$b  CastApp-wear-4.15.0.apk\n${a.uppercase()} *dist/CastApp-4.15.0.apk\n"
        assertEquals(a, UpdateVerify.checksumIn(text, "CastApp-4.15.0.apk"))
        assertEquals(b, UpdateVerify.checksumIn(text, "castapp-wear-4.15.0.apk"))
    }

    @Test fun loneChecksumCountsOnlyWithoutANamedOne() {
        assertEquals(a, UpdateVerify.checksumIn("﻿$a\n", "CastApp.apk"))
        assertNull(UpdateVerify.checksumIn("$a  Other.apk\n", "CastApp.apk"))
        assertNull(UpdateVerify.checksumIn("not a checksum\n<html>", "CastApp.apk"))
    }

    @Test fun matchesNeedsAPublishedChecksum() {
        assertTrue(UpdateVerify.matches(a.uppercase(), a))
        assertFalse(UpdateVerify.matches(null, a))
        assertFalse(UpdateVerify.matches(b, a))
        assertFalse(UpdateVerify.matches("", ""))
    }

    @Test fun sha256OfKnownText() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", UpdateVerify.sha256("abc".toByteArray()))
    }

    @Test fun keyComparesCertificates() {
        assertEquals(UpdateVerify.Key.SAME, UpdateVerify.key(setOf(a), setOf(b, a)))
        assertEquals(UpdateVerify.Key.OTHER, UpdateVerify.key(setOf(a), setOf(b)))
        assertEquals(UpdateVerify.Key.UNKNOWN, UpdateVerify.key(emptySet(), setOf(b)))
        assertEquals(UpdateVerify.Key.UNKNOWN, UpdateVerify.key(setOf(a), emptySet()))
    }

    @Test fun releaseFindsTheApksChecksumFile() {
        val r = ReleaseInfo.parse(
            """{"tag_name":"v4.15.0","assets":[
              {"name":"CastApp.apk","browser_download_url":"https://example.org/CastApp.apk","size":10},
              {"name":"CastApp-4.15.0.apk","browser_download_url":"https://example.org/CastApp-4.15.0.apk","size":10},
              {"name":"CastApp-4.15.0.apk.sha256","browser_download_url":"https://example.org/CastApp-4.15.0.apk.sha256","size":90},
              {"name":"CastApp.apk.sha256","browser_download_url":"https://example.org/CastApp.apk.sha256","size":80}]}"""
        )!!
        assertEquals("CastApp-4.15.0.apk", r.apkName)
        assertEquals("https://example.org/CastApp-4.15.0.apk.sha256", r.sha256Url)
    }

    @Test fun releaseWithoutChecksumHasNone() {
        val r = ReleaseInfo.parse(
            """{"tag_name":"v4.14.0","assets":[{"name":"CastApp.apk","browser_download_url":"https://example.org/CastApp.apk","size":10}]}"""
        )!!
        assertNull(r.sha256Url)
        assertEquals("CastApp.apk", r.apkName)
    }
}
