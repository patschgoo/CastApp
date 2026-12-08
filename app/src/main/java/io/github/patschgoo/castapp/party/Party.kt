package io.github.patschgoo.castapp.party

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import io.github.patschgoo.castapp.discovery.NetworkScanner
import io.github.patschgoo.castapp.network.NetworkSources
import io.github.patschgoo.castapp.service.CastController
import io.github.patschgoo.castapp.service.CastKind
import io.github.patschgoo.castapp.service.CastState
import io.github.patschgoo.castapp.service.MediaItem
import io.github.patschgoo.castapp.service.PlaybackHub
import io.github.patschgoo.castapp.stream.TokenHttpServer
import io.github.patschgoo.castapp.tv.UpnpRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Party queue with a shared remote: guests on the same Wi-Fi scan a QR code and get a web page (no
 * app needed) where they add video links or upload videos from their phone to the play list, and,
 * when the host allows it, pause, skip and pick what plays next. Only while a file cast runs; the
 * page answers the local network only, behind a random token like every address CastApp serves.
 */
object Party {
    data class Info(
        /** The page's address (in the QR code). */
        val url: String,
        val allowControl: Boolean,
        /** Guests who sent anything. */
        val guests: Int,
        /** Videos guests added. */
        val added: Int,
    )

    /** A guest's link from a site that isn't a known video site, waiting for the host's OK (R7). */
    data class LinkAsk(val id: Long, val guest: String, val site: String, internal val item: MediaItem, internal val from: String)

    private val _asks = MutableStateFlow<List<LinkAsk>>(emptyList())
    /** Links waiting for the host's Allow / Decline, oldest first. */
    val asks: StateFlow<List<LinkAsk>> = _asks
    /** Sites the host allowed during this party. */
    private val allowedSites = ConcurrentHashMap.newKeySet<String>()
    private val nextAsk = java.util.concurrent.atomic.AtomicLong(1)

    private val _info = MutableStateFlow<Info?>(null)
    /** The running party, or null. */
    val info: StateFlow<Info?> = _info

    @SuppressLint("StaticFieldLeak")
    private var server: PartyServer? = null
    @Volatile private var allowControl = true
    private val addedBy = ConcurrentHashMap<Long, String>()
    /** Adds per guest phone (address), so a new name doesn't reset the limit. */
    private val perGuest = ConcurrentHashMap<String, Int>()
    /** Guest phones sending a file right now (one each) and the bytes still arriving, so parallel uploads can't fill the phone. */
    private val uploading = ConcurrentHashMap.newKeySet<String>()
    private val reserved = java.util.concurrent.atomic.AtomicLong(0)
    /** Guest phones whose link is being checked right now (one each). */
    private val checking = ConcurrentHashMap.newKeySet<String>()
    /** Queue entries guests added, kept until the cast ends (also when the host stops the party page earlier). */
    private val guestEntries = ConcurrentHashMap.newKeySet<Long>()

    /**
     * A guest's link, checked again right before it goes to the TV (the name could point home by now, see
     * [PartyLinkCheck]). True for the host's own entries and for files guests sent.
     */
    /** Did a guest add this queue entry? (Then it plays only through the phone, see WebProxy.publicOnly.) */
    fun isGuestEntry(entryId: Long): Boolean = entryId in guestEntries

    fun stillSafe(entryId: Long, url: String): Boolean {
        if (entryId !in guestEntries) return true
        if (!url.startsWith("http://") && !url.startsWith("https://")) return true
        return PartyLinkCheck.stillPublic(url)
    }

    /** Starts the party page; false when the phone has no Wi-Fi address to offer. */
    @Synchronized
    fun start(context: Context): Boolean {
        if (server != null) return true
        val address = NetworkScanner.localNetworks().firstOrNull()?.address ?: return false
        val app = context.applicationContext
        val s = PartyServer(app)
        try {
            s.start()
        } catch (e: IOException) {
            Log.w(TAG, "Can't start the party page", e)
            return false
        }
        server = s
        _info.value = Info(s.urlFor(address, "/${s.token}/"), allowControl, 0, 0)
        return true
    }

    @Synchronized
    fun stop() {
        server?.stop()
        server = null
        _info.value = null
        addedBy.clear()
        perGuest.clear()
        uploading.clear()
        checking.clear()
        allowedSites.clear()
        _asks.value = emptyList()
    }

    /** The host's answer to a waiting link: Allow adds it (and every later link from that site this party). */
    @Synchronized
    fun answerLink(id: Long, allow: Boolean) {
        val ask = _asks.value.firstOrNull { it.id == id } ?: return
        _asks.value = _asks.value.filter { it.id != id }
        if (!allow) return
        allowedSites += ask.site
        val session = PlaybackHub.session ?: return
        if (!mayAdd(ask.from)) return
        noteAdded(session.queueAdd(listOf(ask.item)), ask.guest, ask.from)
    }

    /** True when the link was put aside for the host's OK, false when the waiting list is full. */
    @Synchronized
    private fun askHost(guest: String, site: String, item: MediaItem, from: String): Boolean {
        val now = _asks.value
        if (now.size >= PartyRules.MAX_WAITING_LINKS || now.any { it.from == from }) return false
        _asks.value = now + LinkAsk(nextAsk.getAndIncrement(), guest.ifBlank { "A guest" }, site, item, from)
        return true
    }

    /** The cast ended: the party ends and the uploaded videos go. */
    fun castEnded(context: Context) {
        stop()
        guestEntries.clear()
        uploadsDir(context).deleteRecursively()
    }

    fun setAllowControl(on: Boolean) {
        allowControl = on
        _info.value = _info.value?.copy(allowControl = on)
    }

    /** Who added queue entry [id], or null for the host's own. */
    fun addedBy(id: Long): String? = addedBy[id]

    internal fun uploadsDir(context: Context) = File(context.cacheDir, "party")

    private fun noteAdded(ids: List<Long>, guest: String, from: String) {
        ids.forEach { addedBy[it] = guest }
        guestEntries.addAll(ids)
        perGuest.merge(from, ids.size, Int::plus)
        _info.value = _info.value?.copy(guests = perGuest.size, added = addedBy.size)
    }

    private fun mayAdd(from: String) = (perGuest[from] ?: 0) < PartyRules.MAX_ITEMS_PER_GUEST

    private class PartyServer(private val context: Context) : TokenHttpServer(PORT, "party") {
        override val acceptsPost = true

        override fun accepts(remote: InetAddress?) = UpnpRenderer.isLocal(remote)

        override fun handle(request: TokenHttpServer.Request, subPath: String, socket: Socket, out: OutputStream) {
            when (subPath.trimEnd('/')) {
                "", "index.html" -> serveBytes(out, PartyPage.html().toByteArray(), "text/html; charset=utf-8", request.isHead)
                "state" -> json(out, state())
                "add" -> json(out, add(request, socket.inetAddress?.hostAddress.orEmpty()))
                "upload" -> json(out, upload(request, socket.inetAddress?.hostAddress.orEmpty()))
                "control" -> json(out, control(request))
                "turn" -> json(out, turn(request, socket.inetAddress))
                else -> notFound(out)
            }
        }

        private fun json(out: OutputStream, o: JSONObject) =
            serveBytes(out, o.toString().toByteArray(), "application/json; charset=utf-8", false)

        private fun error(code: String) = JSONObject().put("ok", false).put("error", code)
        private val ok get() = JSONObject().put("ok", true)

        private fun smallBody(request: TokenHttpServer.Request): JSONObject? {
            val length = request.contentLength
            val body = request.body ?: return null
            if (length !in 1..PartyRules.MAX_SMALL_BODY.toLong()) return null
            val bytes = ByteArray(length.toInt())
            var read = 0
            while (read < bytes.size) {
                val n = body.read(bytes, read, bytes.size - read)
                if (n < 0) return null
                read += n
            }
            return PartyRules.json(String(bytes, Charsets.UTF_8))
        }

        private fun state(): JSONObject {
            val o = JSONObject().put("control", allowControl)
            val s = CastController.state.value as? CastState.Active
            val session = PlaybackHub.session
            if (s == null || session == null || s.kind != CastKind.FILE) return o.put("casting", false)
            o.put("casting", true)
                .put("device", s.device.name)
                .put("title", s.title.orEmpty())
                .put("paused", s.paused)
                .put("photo", s.isPhoto)
                .put("live", s.live)
                .put("position", s.positionNow(SystemClock.elapsedRealtime()))
                .put("duration", s.durationMs)
            val queue = PlaybackHub.queue.value
            if (queue != null) {
                o.put("current", queue.currentId)
                o.put("queue", JSONArray().apply {
                    queue.entries.forEach { e ->
                        put(JSONObject().put("id", e.id).put("title", e.title).put("by", addedBy[e.id] ?: ""))
                    }
                })
            }
            return o
        }

        private fun add(request: TokenHttpServer.Request, from: String): JSONObject {
            val body = smallBody(request) ?: return error("bad_request")
            val session = PlaybackHub.session ?: return error("not_casting")
            val url = body.optString("url").trim()
            val guest = PartyRules.cleanName(body.optString("name"))
            if (!mayAdd(from)) return error("too_many")
            // One link check at a time per guest phone (each may take up to PartyLinkCheck.TOTAL_MS)
            if (!checking.add(from)) return error("one_at_a_time")
            // The name and every redirect are looked up, so a public link can't lead the phone or TV home
            val checked = try { PartyLinkCheck.check(url) } finally { checking.remove(from) }
            when (checked.problem) {
                PartyRules.LinkProblem.YOUTUBE -> return error("youtube")
                PartyRules.LinkProblem.LOCAL -> return error("local_link")
                PartyRules.LinkProblem.NOT_HTTP, PartyRules.LinkProblem.TOO_LONG -> return error("bad_link")
                null -> {}
            }
            val link = checked.url ?: return error("bad_link")
            val mime = MediaItem.mimeForUrl(link).takeIf { it.startsWith("video/") || it.startsWith("audio/") || it.contains("mpegurl") }
                ?: "video/mp4"
            val item = MediaItem(PartyRules.cleanTitle(body.optString("title"), url), link, mime)
            // R7: other sites wait for the host's OK, since the phone fetches them from the host's address
            val site = PartyRules.hostOf(link) ?: return error("bad_link")
            if (!PartyRules.knownVideoSite(site) && site !in allowedSites) {
                return if (askHost(guest, site, item, from)) JSONObject().put("ok", true).put("waiting", true) else error("busy")
            }
            noteAdded(session.queueAdd(listOf(item)), guest, from)
            return ok
        }

        private fun upload(request: TokenHttpServer.Request, from: String): JSONObject {
            val session = PlaybackHub.session ?: return error("not_casting")
            val body = request.body ?: return error("bad_request")
            val name = PartyRules.safeFileName(decode(request.headers["x-file-name"]))
            if (!NetworkSources.isMediaName(name)) return error("not_media")
            val guest = PartyRules.cleanName(decode(request.headers["x-guest"]))
            if (!mayAdd(from)) return error("too_many")
            val dir = uploadsDir(context).apply { mkdirs() }
            val length = request.contentLength
            if (!uploading.add(from)) return error("one_at_a_time")
            val file = File(dir, "${System.currentTimeMillis()}-$name")
            synchronized(reserved) {
                if (!PartyRules.uploadFits(length, StatFs(dir.path).availableBytes, reserved.get())) {
                    uploading.remove(from)
                    return error("too_big")
                }
                reserved.addAndGet(length)
            }
            try {
                file.outputStream().buffered().use { sink ->
                    val buf = ByteArray(64 * 1024)
                    var left = length
                    while (left > 0) {
                        val n = body.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) throw IOException("upload cut off")
                        sink.write(buf, 0, n)
                        left -= n
                    }
                }
            } catch (e: IOException) {
                file.delete()
                return error("upload_failed")
            } finally {
                reserved.addAndGet(-length)
                uploading.remove(from)
            }
            val item = MediaItem(PartyRules.cleanTitle(decode(request.headers["x-title"]), name), Uri.fromFile(file).toString(), MediaItem.mimeForName(name))
            noteAdded(session.queueAdd(listOf(item)), guest, from)
            return ok
        }

        private fun control(request: TokenHttpServer.Request): JSONObject {
            if (!allowControl) return error("not_allowed")
            val body = smallBody(request) ?: return error("bad_request")
            val session = PlaybackHub.session ?: return error("not_casting")
            when (body.optString("action")) {
                "toggle" -> session.togglePlay()
                "next" -> session.next()
                "previous" -> session.previous()
                "back" -> session.seekBy(-10_000)
                "forward" -> session.seekBy(30_000)
                "jump" -> session.queueJump(body.optLong("id", -1))
                else -> return error("bad_request")
            }
            return ok
        }

        /**
         * "My turn": hands the TV to the guest's own phone when CastApp runs there. With the remote allowed for
         * guests, the host's phone offers the cast straight away (the guest says yes in CastApp); otherwise the
         * host is asked first, like CastApp's own "Ask to cast".
         */
        private fun turn(request: TokenHttpServer.Request, remote: InetAddress?): JSONObject {
            val body = smallBody(request) ?: return error("bad_request")
            remote ?: return error("bad_request")
            val name = PartyRules.cleanName(body.optString("name"))
            return when (val r = io.github.patschgoo.castapp.multi.Peers.turnFor(context, remote, name, direct = allowControl)) {
                io.github.patschgoo.castapp.multi.Peers.Turn.HANDING -> ok.put("result", "handing")
                io.github.patschgoo.castapp.multi.Peers.Turn.ASKED -> ok.put("result", "asked")
                else -> error(r.code)
            }
        }

        private fun decode(s: String?): String? = s?.let { try { URLDecoder.decode(it, "UTF-8") } catch (_: Exception) { it } }
    }

    private const val TAG = "Party"
    /** The page's preferred port (or the next free one), so the address stays the same between parties. */
    private const val PORT = 49_620
}
