package io.github.patschgoo.castapp.party

import io.github.patschgoo.castapp.dlna.Dlna
import io.github.patschgoo.castapp.service.SlideshowMusic
import io.github.patschgoo.castapp.tv.UpnpRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Party queue: what guests may send; slideshow music and even loudness for CastApp TV. */
class PartyRulesTest {
    @Test
    fun linksAreCheckedBeforeTheyReachTheQueue() {
        assertNull(PartyRules.linkProblem("https://example.org/film.mp4"))
        assertEquals(PartyRules.LinkProblem.NOT_HTTP, PartyRules.linkProblem("file:///sdcard/x.mp4"))
        assertEquals(PartyRules.LinkProblem.NOT_HTTP, PartyRules.linkProblem("javascript:alert(1)"))
        assertEquals(PartyRules.LinkProblem.YOUTUBE, PartyRules.linkProblem("https://www.youtube.com/watch?v=abc"))
        assertEquals(PartyRules.LinkProblem.YOUTUBE, PartyRules.linkProblem("https://youtu.be/abc"))
        assertEquals(PartyRules.LinkProblem.TOO_LONG, PartyRules.linkProblem("https://x/" + "a".repeat(3000)))
    }

    @Test
    fun linksToTheHomeNetworkAreRefused() {
        for (u in listOf("http://192.168.178.1/", "http://10.0.0.5:8080/a.mp4", "http://127.0.0.1/x", "http://localhost/x",
                "http://[::1]/x", "http://[fd00::1]/x", "http://169.254.1.1/", "http://172.20.0.1/", "http://100.64.0.7/",
                "http://fritz.box/", "http://shield.local/x.mp4", "http://router/", "http://2130706433/", "http://0x7f.1/",
                "http://user@192.168.0.2/x")) {
            assertEquals(u, PartyRules.LinkProblem.LOCAL, PartyRules.linkProblem(u))
        }
        for (u in listOf("https://example.org/film.mp4", "http://203.0.113.9/v.mp4", "https://cdn.example.com:8443/v.m3u8", "http://172.32.0.1/")) {
            assertNull(u, PartyRules.linkProblem(u))
        }
    }

    @Test
    fun aHashOrAtSignCantHideTheRealHost() {
        // cross-check 2026-12-01: a URL parser sees the router here, not example.com
        assertEquals(PartyRules.LinkProblem.LOCAL, PartyRules.linkProblem("http://192.168.1.1#@example.com/"))
        assertEquals(PartyRules.LinkProblem.LOCAL, PartyRules.linkProblem("http://192.168.1.1?@example.com/"))
        assertEquals(PartyRules.LinkProblem.NOT_HTTP, PartyRules.linkProblem("http://example.com\\@192.168.1.1/"))
        assertEquals(PartyRules.LinkProblem.NOT_HTTP, PartyRules.linkProblem("http://user:pw@example.com/v.mp4"))
    }

    @Test
    fun namesAndRedirectsThatLeadHomeAreRefused() {
        val pub = listOf(java.net.InetAddress.getByAddress(byteArrayOf(93, 184.toByte(), 216.toByte(), 34)))
        val home = listOf(java.net.InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 178.toByte(), 1)))
        // a public name that points home
        assertEquals(PartyRules.LinkProblem.LOCAL,
            PartyLinkCheck.check("https://sneaky.example/v.mp4", resolve = { home }, next = { null }).problem)
        // a redirect to the router
        val hops = mapOf("https://a.example/v.mp4" to "http://192.168.178.1/admin")
        assertEquals(PartyRules.LinkProblem.LOCAL,
            PartyLinkCheck.check("https://a.example/v.mp4", resolve = { pub }, next = { hops[it] }).problem)
        // a redirect to another public host: the last address is queued
        val ok = PartyLinkCheck.check("https://a.example/v.mp4", resolve = { pub }, next = { if (it.startsWith("https://a.")) "https://cdn.example/v.mp4" else null })
        assertNull(ok.problem)
        assertEquals("https://cdn.example/v.mp4", ok.url)
        // endless redirects
        assertEquals(PartyRules.LinkProblem.NOT_HTTP,
            PartyLinkCheck.check("https://a.example/1", resolve = { pub }, next = { it + "1" }).problem)
    }

    @Test
    fun uploadsStillArrivingCountAgainstTheFreeSpace() {
        val gb = 1024L * 1024 * 1024
        assertTrue(PartyRules.uploadFits(2 * gb, 10 * gb, 0))
        assertFalse(PartyRules.uploadFits(2 * gb, 10 * gb, 8 * gb))
    }

    @Test
    fun namesTitlesAndFileNamesAreCleaned() {
        assertEquals("Guest", PartyRules.cleanName("  "))
        assertEquals("Anna", PartyRules.cleanName(" Anna\u0007 "))
        assertEquals(PartyRules.MAX_NAME, PartyRules.cleanName("x".repeat(100)).length)
        assertEquals("My Film", PartyRules.cleanTitle(null, "https://host/videos/My%20Film.mp4?token=1"))
        assertEquals("Mine", PartyRules.cleanTitle("Mine", "https://host/a.mp4"))
        assertEquals("passwd", PartyRules.safeFileName("../../etc/passwd"))
        assertEquals("evil_.mp4", PartyRules.safeFileName("..\\evil?.mp4"))
        assertEquals("video", PartyRules.safeFileName(""))
        assertFalse(PartyRules.safeFileName("..hidden.mkv").startsWith("."))
    }

    @Test
    fun uploadsMustFitAndLeaveRoom() {
        val gb = 1024L * 1024 * 1024
        assertTrue(PartyRules.uploadFits(2 * gb, 10 * gb))
        assertFalse("leaves less than 1 GB", PartyRules.uploadFits(2 * gb, 2 * gb + 100))
        assertFalse(PartyRules.uploadFits(0, 10 * gb))
        assertFalse(PartyRules.uploadFits(9 * gb, 100 * gb))
    }

    @Test
    fun slideshowMusicAndEvenLoudnessReachCastAppTv() {
        val songs = listOf("http://192.0.2.5:8080/t/music/0/a.mp3", "http://192.0.2.5:8080/t/music/1/b%20c.mp3")
        val didl = Dlna.didl("Photo", "http://192.0.2.5:8080/t/photo/1.jpg", "image/jpeg", false, evenLoudness = true, music = SlideshowMusic.encode(songs))
        val media = UpnpRenderer.parseMedia("http://192.0.2.5:8080/t/photo/1.jpg", didl)
        assertEquals(songs, media.music)
        assertTrue(media.evenLoudness)
        val plain = UpnpRenderer.parseMedia("http://x/f.mp4", Dlna.didl("F", "http://x/f.mp4", "video/mp4", false))
        assertFalse(plain.evenLoudness)
        assertTrue(plain.music.isEmpty())
        assertFalse("mirroring isn't levelled", UpnpRenderer.parseMedia("http://x/s", Dlna.didl("S", "http://x/s", "video/mp2t", true, lowLatency = true)).evenLoudness)
    }

    @Test
    fun onlyWebAddressesAreTakenAsSongs() {
        assertEquals(listOf("https://a/b.mp3"), SlideshowMusic.decode("""["https://a/b.mp3","file:///x.mp3","content://y"]"""))
        assertTrue(SlideshowMusic.decode("not json").isEmpty())
        assertTrue(SlideshowMusic.decode(null).isEmpty())
    }

    @Test fun pageHasMyTurn() {
        val html = PartyPage.html()
        assertTrue(html.contains("id=\"turn\""))
        assertTrue(html.contains("post('turn'"))
        // Every error the server can answer for "My turn" has words on the page.
        for (code in listOf("no_castapp", "busy", "not_casting")) assertTrue(code, html.contains("$code:"))
    }
}
