package io.github.patschgoo.castapp.service

import io.github.patschgoo.castapp.discovery.CastDevice
import io.github.patschgoo.castapp.discovery.DeviceKind
import io.github.patschgoo.castapp.render.CastRejoin
import io.github.patschgoo.castapp.settings.ConvertMode
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 4.10.0: MPEG-TS and other containers a Chromecast can't take are converted first; rejoining after a drop. */
class CastRemuxFirstTest {
    private val chromecast = CastDevice("cc", "Living room", "10.0.0.2", kind = DeviceKind.CAST)
    private val castAppTv = CastDevice("uuid:shield", "Shield", "10.0.0.4", 49152, model = "CastApp TV (SHIELD)", kind = DeviceKind.DLNA)
    private val ts = MediaItem("Digimon Adventure · Episode 23", "content://io.github.patschgoo.anibox.cast.files/abc/Digimon_Adventure_23.ts", "video/mp2t")
    private val mkv = MediaItem("Show 01", "content://x/abc/Show_01.mkv", "video/x-matroska")

    @Test
    fun tsGoesToTheConverterFirstOnAChromecast() {
        assertEquals(listOf(Delivery.CONVERT, Delivery.SERVE), PlaybackChecks.plan(ts, chromecast, ConvertMode.AUTO, picked = false))
        assertEquals(listOf(Delivery.SERVE), PlaybackChecks.plan(ts, chromecast, ConvertMode.OFF, picked = false))
        // CastApp TV plays .ts itself
        assertEquals(listOf(Delivery.SERVE, Delivery.CONVERT), PlaybackChecks.plan(ts, castAppTv, ConvertMode.AUTO, picked = false))
        // MKV stays as it was
        assertEquals(listOf(Delivery.SERVE, Delivery.CONVERT), PlaybackChecks.plan(mkv, chromecast, ConvertMode.AUTO, picked = false))
    }

    @Test
    fun containerByTypeOrEnding() {
        assertTrue(PlaybackChecks.castCantTakeContainer("video/mp2t", "x", "content://a/b"))
        assertTrue(PlaybackChecks.castCantTakeContainer("application/octet-stream", "Movie.AVI", "content://a/b"))
        assertTrue(PlaybackChecks.castCantTakeContainer("", "x", "http://h/rec.m2ts?x=1"))
        assertFalse(PlaybackChecks.castCantTakeContainer("video/mp4", "Clip.mp4", "http://h/Clip.mp4"))
        assertFalse(PlaybackChecks.castCantTakeContainer("video/webm", "a.webm", "http://h/a.webm"))
        assertTrue(PlaybackChecks.freshSound("video/mp2t", "", ""))
        assertFalse(PlaybackChecks.freshSound("video/x-matroska", "a.mkv", ""))
    }

    @Test
    fun rejoinOnlyWhileTheSessionRuns() {
        val running = JSONObject().put("applications", JSONArray().put(JSONObject().put("appId", "CC1AD845").put("sessionId", "s-1")))
        assertTrue(CastRejoin.stillRunning(running, "s-1"))
        assertFalse(CastRejoin.stillRunning(running, "s-2"))
        // after a restart the TV lists no app at all (or its backdrop)
        assertFalse(CastRejoin.stillRunning(JSONObject(), "s-1"))
        assertFalse(CastRejoin.stillRunning(JSONObject().put("applications", JSONArray()), "s-1"))
    }
}
