package io.github.patschgoo.castapp.tv

import io.github.patschgoo.castapp.dlna.Dlna
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors

/** What is being played on the TV. */
enum class TvMediaKind { VIDEO, AUDIO, PHOTO }

data class TvMedia(
    val uri: String,
    val metadata: String,
    val title: String,
    val mimeType: String?,
    val kind: TvMediaKind,
    val subtitleUri: String?,
    val live: Boolean,
    /** Screen mirroring from CastApp: play with as little buffer as possible. */
    val lowLatency: Boolean,
    /** How CastApp on the phone wants the subtitles to look ([io.github.patschgoo.castapp.subtitles.SubtitleStyle.encode]). */
    val subtitleStyle: String? = null,
    /** Several screens / joined viewers: the host's shared timeline to follow (see [io.github.patschgoo.castapp.multi.SyncFollower]). */
    val syncUrl: String? = null,
    /** Joined from another CastApp device's cast ("http://host:port" of its peer server). */
    val joinedFrom: String? = null,
    /** Which subtitle track inside the file to show, from CastApp on the phone ([TextTrackHint.encode]). */
    val subtitleTrack: String? = null,
    /** The type the sender gave [subtitleUri] (its `<res>` protocolInfo, `sec:type`, `pv:subtitleFileType`), if any ([SubtitleFiles.mimeFor]). */
    val subtitleMime: String? = null,
    /** Which sound track inside the file to play (`castapp:audiotrack:`, [TrackHint.encode]). */
    val audioTrack: String? = null,
    /** Subtitle files to load next to the video (`castapp:subfiles:`, [SubtitleFiles.decode]). */
    val subtitleFiles: List<SubtitleFile> = emptyList(),
    /** Even loudness: level the sound (`castapp:level`, [io.github.patschgoo.castapp.capture.Leveler]). */
    val evenLoudness: Boolean = false,
    /** Slideshow with music: songs to play while photos show (`castapp:music:`). */
    val music: List<String> = emptyList(),
)

enum class TransportState(val upnp: String) {
    NO_MEDIA_PRESENT("NO_MEDIA_PRESENT"),
    STOPPED("STOPPED"),
    PLAYING("PLAYING"),
    PAUSED("PAUSED_PLAYBACK"),
    TRANSITIONING("TRANSITIONING"),
}

data class TvSnapshot(
    val state: TransportState = TransportState.NO_MEDIA_PRESENT,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val volume: Int = 100,
    val muted: Boolean = false,
    /**
     * Why the media could not be played ([PlaybackFailure]): `ERROR_OCCURRED` for DLNA senders, the reason
     * in `/castapp/status`. Kept until new media is set or played.
     */
    val error: TvError? = null,
    /** It plays, but with a problem worth telling the sender (no sound decoder): `/castapp/status` only. */
    val warning: TvError? = null,
)

/**
 * CastApp's own extras on top of DLNA (only between CastApp devices): a phone
 * asks a CastApp TV to mirror its screen back to it ("swap direction").
 */
interface CastAppCommands {
    /** Mirror this device's screen to the receiver described at [descriptionUrl]; returns null, or what went wrong. */
    fun mirrorTo(descriptionUrl: String): String?

    /** Stop mirroring this device's screen. */
    fun stopMirror()

    /** What this TV can do, served at GET /castapp/capabilities (e.g. "hevc" to true). */
    fun capabilities(): Map<String, Any> = emptyMap()

    /** Open [url], an already checked YouTube video link, in the TV's YouTube app; returns null, or what went wrong. */
    fun openYouTube(url: String): String? = "Not supported"
}

/** The TV side of the renderer: called from network threads, must not block. */
interface RendererBackend {
    fun setMedia(media: TvMedia)
    fun play()
    fun pause()
    fun stop()
    fun seek(positionMs: Long)
    fun setVolume(percent: Int)
    fun setMuted(muted: Boolean)
    val snapshot: TvSnapshot

    /**
     * Plays [media] right away as the next item (the one a sender queued with SetNextAVTransportURI, after
     * the item before played to its end, or on Next): like [setMedia] and [play], without a STOPPED between.
     * May be called on the main thread.
     */
    fun advance(media: TvMedia) {
        setMedia(media)
        play()
    }

    /** Where to tell that an item played to its end ([RendererEvents]); null when the renderer stops. */
    fun attach(events: RendererEvents?) {}
}

/** What the backend tells the renderer. */
fun interface RendererEvents {
    /**
     * [media] played to its end by itself (not stopped, not failed). True = the renderer started the item a
     * sender queued ([RendererBackend.advance] was called); false = nothing follows, it stays stopped.
     */
    fun playedToEnd(media: TvMedia): Boolean
}

/**
 * A UPnP/DLNA media renderer, so this TV box (Fire TV, Android TV, Google TV…)
 * can be cast to: CastApp on a phone finds it like any smart TV, and so do other
 * DLNA apps. It answers SSDP searches, serves its device description and handles
 * the AVTransport, RenderingControl and ConnectionManager SOAP actions.
 */
class UpnpRenderer(
    @Volatile var friendlyName: String,
    private val uuid: String,
    private val backend: RendererBackend,
    private val modelNumber: String = "1",
) : RendererEvents {
    @Volatile var port = 0
        private set

    /** Handles CastApp's swap-direction requests; null = not offered. */
    @Volatile var commands: CastAppCommands? = null

    /** Decides who may cast here (see [ReceiverGuard]); null = anyone on the network. */
    @Volatile var guard: ReceiverGuard? = null
    @Volatile private var running = false
    /** What plays now, and what a sender queued to follow it (SetNextAVTransportURI); changed under [queueLock]. */
    @Volatile private var media: TvMedia? = null
    @Volatile private var next: TvMedia? = null
    private val queueLock = Any()
    private var server: ServerSocket? = null
    private var ssdpSocket: MulticastSocket? = null
    /** At most [MAX_WORKERS] requests at once: a flood of connections from the network can't pile up threads. */
    private val workers = java.util.concurrent.ThreadPoolExecutor(
        0, MAX_WORKERS, 30, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.SynchronousQueue(),
    ) { r -> Thread(r, "upnp-http").apply { isDaemon = true } }
    /** Who asked to hear about changes (UPnP eventing, GENA): SID -> subscription. */
    private val subscriptions = java.util.concurrent.ConcurrentHashMap<String, Subscription>()
    private val events = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "upnp-events").apply { isDaemon = true } }
    @Volatile private var eventsStarted = false
    private val ifacesLock = Any()
    private var ifaces: List<NetworkInterface> = emptyList()

    /** Starts the HTTP server (on [preferredPort] if free) and, if [ssdp], answers network searches. */
    fun start(preferredPort: Int = 0, ssdp: Boolean = true, interfaces: List<NetworkInterface> = emptyList()) {
        if (running) return
        running = true
        backend.attach(this)
        val ss = try {
            ServerSocket(preferredPort)
        } catch (_: IOException) {
            ServerSocket(0)
        }
        server = ss
        port = ss.localPort
        Thread({ acceptLoop(ss) }, "upnp-accept").apply { isDaemon = true; start() }
        if (ssdp) {
            synchronized(ifacesLock) { ifaces = interfaces }
            startSsdp()
        }
    }

    fun stop() {
        if (!running) return
        running = false
        backend.attach(null)
        try { sendNotify("ssdp:byebye") } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        try { ssdpSocket?.close() } catch (_: Exception) {}
        server = null
        ssdpSocket = null
    }

    /** The Wi-Fi changed: join the search group again on the new interfaces and announce ourselves. */
    fun networkChanged(interfaces: List<NetworkInterface>) {
        synchronized(ifacesLock) { ifaces = interfaces }
        joinGroups()
        try { sendNotify("ssdp:alive") } catch (_: Exception) {}
    }

    // ---- HTTP --------------------------------------------------------------------------------

    private fun acceptLoop(ss: ServerSocket) {
        while (running) {
            val socket = try { ss.accept() } catch (_: IOException) { break }
            try {
                workers.execute { serve(socket) }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                try { socket.close() } catch (_: IOException) {} // too many at once: this one is turned away
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use { s ->
            try {
                s.soTimeout = 10_000
                val input = BufferedInputStream(s.getInputStream())
                val request = readRequest(input) ?: return
                val response = try {
                    handle(request, s.localAddress, s.inetAddress)
                } catch (e: RuntimeException) {
                    // A bug or an odd request: the sender gets an answer instead of a dropped connection.
                    android.util.Log.w("CastAppTV", "Request ${request.method} ${request.path.substringBefore('?')} failed", e)
                    Response(500, "Internal Server Error", "text/plain", (e.javaClass.simpleName).toByteArray())
                }
                val out = s.getOutputStream()
                val head = StringBuilder()
                    .append("HTTP/1.1 ").append(response.code).append(' ').append(response.reason).append("\r\n")
                    .append("Content-Type: ").append(response.type).append("\r\n")
                    .append("Content-Length: ").append(response.body.size).append("\r\n")
                    .append("Server: ").append(SERVER).append("\r\n")
                    .append("Connection: close\r\n")
                response.headers.forEach { (k, v) -> head.append(k).append(": ").append(v).append("\r\n") }
                head.append("\r\n")
                out.write(head.toString().toByteArray(Charsets.UTF_8))
                if (request.method != "HEAD") out.write(response.body)
                out.flush()
            } catch (_: IOException) {
            }
        }
    }

    class Request(val method: String, val path: String, val headers: Map<String, String>, val body: String)

    class Response(
        val code: Int,
        val reason: String,
        val type: String,
        val body: ByteArray,
        val headers: Map<String, String> = emptyMap(),
    )

    private fun readRequest(input: InputStream): Request? {
        val line = readLine(input) ?: return null
        val parts = line.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        while (true) {
            val h = readLine(input) ?: break
            if (h.isEmpty()) break
            val i = h.indexOf(':')
            if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
        }
        if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
            // Some controllers send their SOAP request in chunks instead of with a length.
            val out = ByteArrayOutputStream()
            while (true) {
                val size = readLine(input)?.substringBefore(';')?.trim()?.toIntOrNull(16) ?: break
                if (size <= 0) {
                    while ((readLine(input) ?: "").isNotEmpty()) Unit // trailers
                    break
                }
                if (out.size() + size > MAX_BODY) throw IOException("Request body too big")
                val chunk = ByteArray(size)
                var got = 0
                while (got < size) {
                    val n = input.read(chunk, got, size - got)
                    if (n < 0) break
                    got += n
                }
                out.write(chunk, 0, got)
                readLine(input) // the line end after each chunk
            }
            return Request(parts[0].uppercase(), parts[1], headers, out.toString("UTF-8"))
        }
        val declared = headers["content-length"]?.toIntOrNull() ?: 0
        if (declared > MAX_BODY) throw IOException("Request body too big") // never read a cut-off request
        val length = declared.coerceAtLeast(0)
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) break
            read += n
        }
        return Request(parts[0].uppercase(), parts[1], headers, String(body, 0, read, Charsets.UTF_8))
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) return out.toString("UTF-8").trimEnd('\r')
            if (out.size() > 8192) throw IOException("Header line too long")
            out.write(b)
        }
    }

    internal fun handle(request: Request, local: InetAddress?, remote: InetAddress? = null): Response {
        val path = request.path.substringBefore('?')
        return when {
            request.method == "GET" || request.method == "HEAD" -> when (path) {
                "/description.xml" -> xml(descriptionXml())
                "/AVTransport.xml" -> xml(Scpd.AV_TRANSPORT)
                "/RenderingControl.xml" -> xml(Scpd.RENDERING_CONTROL)
                "/ConnectionManager.xml" -> xml(Scpd.CONNECTION_MANAGER)
                "/castapp/capabilities" -> capabilitiesResponse(remote)
                "/castapp/status" -> statusResponse(request, remote)
                else -> Response(404, "Not Found", "text/plain", ByteArray(0))
            }
            request.method == "POST" && path.startsWith("/control/") -> soap(path.removePrefix("/control/"), request, remote)
            request.method == "POST" && path.startsWith("/castapp/") -> castApp(path.removePrefix("/castapp/"), request, remote)
            request.method == "SUBSCRIBE" -> subscribe(path, request, remote)
            request.method == "UNSUBSCRIBE" -> {
                request.headers["sid"]?.let { subscriptions.remove(it) }
                Response(200, "OK", "text/plain", ByteArray(0))
            }
            else -> Response(405, "Method Not Allowed", "text/plain", ByteArray(0))
        }
    }

    // ---- events (GENA): controllers that subscribe hear about play/pause/stop and volume changes ----------

    private class Subscription(val service: String, val callbacks: List<String>, @Volatile var until: Long) {
        @Volatile var seq = 0L
        @Volatile var last: String = ""
    }

    private fun subscribe(path: String, request: Request, remote: InetAddress?): Response {
        val service = path.removePrefix("/event/")
        if (service !in setOf("AVTransport", "RenderingControl", "ConnectionManager")) return plain(404, "Not Found", "No such service")
        if (!isLocal(remote)) return plain(403, "Forbidden", "Only devices on the local network may ask that")
        // Events say what plays: the same rule as GetPositionInfo and /castapp/status ("Only paired phones").
        val denied = guard?.authorize(senderOf(request, remote), Access.STATUS)
        if (denied is Verdict.Denied) {
            val pairing = denied.message == ReceiverGuard.PAIRING_REQUIRED
            return plain(if (pairing) 401 else 403, if (pairing) "Unauthorized" else "Forbidden", denied.message)
        }
        val seconds = request.headers["timeout"]?.substringAfter("Second-", "")?.toIntOrNull()?.coerceIn(60, SUBSCRIPTION_SECONDS)
            ?: SUBSCRIPTION_SECONDS
        val sid = request.headers["sid"]
        if (sid != null) { // a renewal
            val sub = subscriptions[sid] ?: return plain(412, "Precondition Failed", "Unknown subscription")
            sub.until = System.currentTimeMillis() + seconds * 1000L
            return Response(200, "OK", "text/plain", ByteArray(0), mapOf("SID" to sid, "TIMEOUT" to "Second-$seconds"))
        }
        // Events only go back to the device that asked (never to another address it names).
        val callbacks = Regex("<([^>]+)>").findAll(request.headers["callback"].orEmpty()).map { it.groupValues[1] }
            .filter { cb ->
                val u = try { java.net.URI(cb) } catch (_: Exception) { null }
                u?.scheme == "http" && u.host?.trim('[', ']') == remote?.hostAddress
            }.toList()
        if (callbacks.isEmpty() || request.headers["nt"] != "upnp:event") return plain(412, "Precondition Failed", "No callback")
        val now = System.currentTimeMillis()
        subscriptions.entries.removeIf { it.value.until < now }
        if (subscriptions.size >= MAX_SUBSCRIPTIONS) return plain(503, "Service Unavailable", "Too many subscriptions")
        val newSid = "uuid:" + java.util.UUID.randomUUID()
        val sub = Subscription(service, callbacks, System.currentTimeMillis() + seconds * 1000L)
        subscriptions[newSid] = sub
        startEvents()
        events.schedule({ sendEvent(newSid, sub, force = true) }, 200, java.util.concurrent.TimeUnit.MILLISECONDS) // the first event
        return Response(200, "OK", "text/plain", ByteArray(0), mapOf("SID" to newSid, "TIMEOUT" to "Second-$seconds"))
    }

    private fun startEvents() {
        if (eventsStarted) return
        eventsStarted = true
        events.scheduleWithFixedDelay({
            val now = System.currentTimeMillis()
            subscriptions.entries.removeIf { it.value.until < now }
            subscriptions.forEach { (sid, sub) -> sendEvent(sid, sub, force = false) }
        }, 1, 1, java.util.concurrent.TimeUnit.SECONDS)
    }

    /** The service's state as a LastChange event (only sent when it changed, or [force] for the first one). */
    private fun eventBody(service: String): String {
        val snap = backend.snapshot
        val vars = when (service) {
            // Never the stream's address (it can carry the sender's private token): only whether something plays.
            "AVTransport" -> listOf(
                "TransportState" to stateOf(snap).upnp,
            )
            "RenderingControl" -> listOf("Volume" to snap.volume.toString(), "Mute" to if (snap.muted) "1" else "0")
            else -> emptyList()
        }
        val ns = if (service == "RenderingControl") "urn:schemas-upnp-org:metadata-1-0/RCS/" else "urn:schemas-upnp-org:metadata-1-0/AVT/"
        val inner = vars.joinToString("") { (k, v) ->
            val channel = if (service == "RenderingControl") " channel=\"Master\"" else ""
            "<$k val=\"${Dlna.escape(v)}\"$channel/>"
        }
        val last = "<Event xmlns=\"$ns\"><InstanceID val=\"0\">$inner</InstanceID></Event>"
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><e:propertyset xmlns:e=\"urn:schemas-upnp-org:event-1-0\">" +
            (if (service == "ConnectionManager") "<e:property><CurrentConnectionIDs>0</CurrentConnectionIDs></e:property>"
            else "<e:property><LastChange>${Dlna.escape(last)}</LastChange></e:property>") + "</e:propertyset>"
    }

    private fun sendEvent(sid: String, sub: Subscription, force: Boolean) {
        val body = try { eventBody(sub.service) } catch (_: RuntimeException) { return }
        if (!force && body == sub.last) return
        sub.last = body
        val bytes = body.toByteArray(Charsets.UTF_8)
        for (cb in sub.callbacks) {
            if (postEvent(cb, sid, sub.seq, bytes)) break // one callback that takes it is enough
        }
        sub.seq = if (sub.seq == Long.MAX_VALUE) 1 else sub.seq + 1
    }

    /** One NOTIFY over a plain socket (HttpURLConnection can't send that method). */
    private fun postEvent(callback: String, sid: String, seq: Long, body: ByteArray): Boolean = try {
        val u = java.net.URI(callback)
        val port = if (u.port > 0) u.port else 80
        val path = (u.rawPath ?: "").ifEmpty { "/" } + (u.rawQuery?.let { "?$it" } ?: "")
        Socket().use { sock ->
            sock.connect(InetSocketAddress(u.host.trim('[', ']'), port), 2000)
            sock.soTimeout = 2000
            val head = "NOTIFY $path HTTP/1.1\r\nHost: ${u.host}:$port\r\nContent-Type: text/xml; charset=\"utf-8\"\r\n" +
                "NT: upnp:event\r\nNTS: upnp:propchange\r\nSID: $sid\r\nSEQ: $seq\r\nContent-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n"
            val out = sock.getOutputStream()
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(body)
            out.flush()
            readLine(BufferedInputStream(sock.getInputStream()))?.contains(" 200") == true
        }
    } catch (_: Exception) {
        false
    }

    /**
     * POST /castapp/mirror {"description": "http://<requester>/description.xml"}, POST /castapp/stop-mirror
     * and POST /castapp/pair {"name": "...", "code": "1234"}.
     */
    private fun castApp(command: String, request: Request, remote: InetAddress?): Response {
        if (command == "pair") return pair(request, remote)
        val c = commands ?: return plain(404, "Not Found", "Not supported here")
        if (!isLocal(remote)) return plain(403, "Forbidden", "Only devices on the local network may ask that")
        val denied = guard?.authorize(senderOf(request, remote), if (command == "mirror" || command == "youtube") Access.START else Access.CONTROL)
        if (denied is Verdict.Denied) {
            val pairing = denied.message == ReceiverGuard.PAIRING_REQUIRED
            return plain(if (pairing) 401 else 403, if (pairing) "Unauthorized" else "Forbidden", denied.message)
        }
        return when (command) {
            "mirror" -> {
                val description = try {
                    org.json.JSONObject(request.body).optString("description")
                } catch (_: Exception) {
                    ""
                }
                if (!mirrorAllowed(remote, description)) return plain(403, "Forbidden", "A device can only ask to receive the screen itself")
                val error = c.mirrorTo(description)
                if (error == null) plain(200, "OK", "OK") else plain(409, "Conflict", error)
            }
            "stop-mirror" -> {
                c.stopMirror()
                plain(200, "OK", "OK")
            }
            "youtube" -> {
                val requested = try {
                    org.json.JSONObject(request.body).optString("url")
                } catch (_: Exception) {
                    ""
                }
                // Only YouTube video links, and only in their clean form: never an arbitrary intent.
                val link = io.github.patschgoo.castapp.youtube.YouTubeLink.parse(requested)
                    ?: return plain(400, "Bad Request", "Not a YouTube video link")
                val error = c.openYouTube(link.canonicalUrl)
                if (error == null) plain(200, "OK", "OK") else plain(409, "Conflict", error)
            }
            else -> plain(404, "Not Found", "Unknown command")
        }
    }

    /**
     * Pairing for "Only paired phones": no code = "do I need one?", with the right code the phone
     * gets a token that it sends with every later request (header X-CastApp-Token).
     */
    private fun pair(request: Request, remote: InetAddress?): Response {
        val g = guard ?: return plain(404, "Not Found", "Not supported here")
        if (!isLocal(remote)) return plain(403, "Forbidden", "Only devices on the local network may pair")
        val json = try { org.json.JSONObject(request.body) } catch (_: Exception) { org.json.JSONObject() }
        val sender = senderOf(request, remote)
        fun reply(code: Int, reason: String, vararg fields: Pair<String, Any>): Response {
            val o = org.json.JSONObject()
            fields.forEach { (k, v) -> o.put(k, v) }
            return Response(code, reason, "application/json; charset=utf-8", o.toString().toByteArray(Charsets.UTF_8))
        }
        return when (val outcome = g.pair(sender, json.optString("name"), json.optString("code").takeIf { it.isNotBlank() })) {
            is PairOutcome.NotRequired -> reply(200, "OK", "paired" to false, "mode" to outcome.mode.id)
            PairOutcome.Paired -> reply(200, "OK", "paired" to true, "mode" to ProtectionMode.PAIRED.id)
            is PairOutcome.Issued -> reply(200, "OK", "paired" to true, "mode" to ProtectionMode.PAIRED.id, "token" to outcome.token)
            PairOutcome.CodeRequired -> reply(401, "Unauthorized", "error" to "code_required", "mode" to ProtectionMode.PAIRED.id)
            is PairOutcome.WrongCode -> reply(403, "Forbidden", "error" to "wrong_code", "attemptsLeft" to outcome.attemptsLeft)
            is PairOutcome.Locked -> reply(429, "Too Many Requests", "error" to "locked", "retryInSeconds" to outcome.retryInSeconds)
        }
    }

    private fun senderOf(request: Request, remote: InetAddress?) = Sender(
        address = remote?.hostAddress ?: "unknown",
        userAgent = request.headers["user-agent"].orEmpty().take(200),
        name = request.headers[ReceiverGuard.NAME_HEADER.lowercase()].orEmpty().take(60),
        token = request.headers[ReceiverGuard.TOKEN_HEADER.lowercase()],
        local = isLocal(remote),
    )

    /** GET /castapp/capabilities: {"version": 2, "hevc": true, "youtube": true, "av1": false, ...} for devices on this network. */
    private fun capabilitiesResponse(remote: InetAddress?): Response {
        val c = commands ?: return Response(404, "Not Found", "text/plain", ByteArray(0))
        if (!isLocal(remote)) return plain(403, "Forbidden", "Only devices on the local network may ask that")
        val json = org.json.JSONObject().put("version", CAPABILITIES_VERSION)
        for ((k, v) in c.capabilities()) json.put(k, v)
        return Response(200, "OK", "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))
    }

    /**
     * GET /castapp/status: what plays and, after a failure, why ([PlaybackFailure]), for senders on this
     * network that may see what plays (the same rule as GetPositionInfo):
     * {"version": 1, "state": "STOPPED", "uri": ..., "error": {"code": "no_video_decoder", "message": ...}, ...}.
     */
    private fun statusResponse(request: Request, remote: InetAddress?): Response {
        if (!isLocal(remote)) return plain(403, "Forbidden", "Only devices on the local network may ask that")
        val denied = guard?.authorize(senderOf(request, remote), Access.STATUS)
        if (denied is Verdict.Denied) {
            val pairing = denied.message == ReceiverGuard.PAIRING_REQUIRED
            return plain(if (pairing) 401 else 403, if (pairing) "Unauthorized" else "Forbidden", denied.message)
        }
        val snap = backend.snapshot
        val (current, queued) = synchronized(queueLock) { media to next }
        val nothing = org.json.JSONObject.NULL
        val json = org.json.JSONObject()
            .put("version", STATUS_VERSION)
            .put("state", stateOf(snap).upnp)
            .put("uri", current?.uri ?: nothing)
            .put("title", current?.title ?: nothing)
            .put("position_ms", snap.positionMs)
            .put("duration_ms", snap.durationMs)
            .put("next_uri", queued?.uri ?: nothing)
            .put("error", snap.error?.toJson() ?: nothing)
            .put("warning", snap.warning?.toJson() ?: nothing)
        return Response(200, "OK", "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))
    }

    /** After a failure the transport is stopped, whatever the player says. */
    private fun stateOf(snap: TvSnapshot) = if (snap.error != null) TransportState.STOPPED else snap.state

    private fun plain(code: Int, reason: String, text: String) =
        Response(code, reason, "text/plain; charset=utf-8", text.toByteArray(Charsets.UTF_8))

    private fun xml(text: String) = Response(200, "OK", "text/xml; charset=\"utf-8\"", text.toByteArray(Charsets.UTF_8))

    fun descriptionXml(): String = """<?xml version="1.0" encoding="utf-8"?>
<root xmlns="urn:schemas-upnp-org:device-1-0" xmlns:dlna="urn:schemas-dlna-org:device-1-0">
<specVersion><major>1</major><minor>0</minor></specVersion>
<device>
<deviceType>${Dlna.MEDIA_RENDERER}</deviceType>
<friendlyName>${Dlna.escape(friendlyName)}</friendlyName>
<manufacturer>CastApp</manufacturer>
<manufacturerURL>https://github.com/patschgoo/CastApp</manufacturerURL>
<modelDescription>CastApp TV receiver</modelDescription>
<modelName>$MODEL_NAME</modelName>
<modelNumber>${Dlna.escape(modelNumber)}</modelNumber>
<UDN>uuid:$uuid</UDN>
<dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC>
<serviceList>
<service><serviceType>${Dlna.RENDERING_CONTROL}</serviceType><serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId><SCPDURL>/RenderingControl.xml</SCPDURL><controlURL>/control/RenderingControl</controlURL><eventSubURL>/event/RenderingControl</eventSubURL></service>
<service><serviceType>$CONNECTION_MANAGER</serviceType><serviceId>urn:upnp-org:serviceId:ConnectionManager</serviceId><SCPDURL>/ConnectionManager.xml</SCPDURL><controlURL>/control/ConnectionManager</controlURL><eventSubURL>/event/ConnectionManager</eventSubURL></service>
<service><serviceType>${Dlna.AV_TRANSPORT}</serviceType><serviceId>urn:upnp-org:serviceId:AVTransport</serviceId><SCPDURL>/AVTransport.xml</SCPDURL><controlURL>/control/AVTransport</controlURL><eventSubURL>/event/AVTransport</eventSubURL></service>
</serviceList>
</device>
</root>
"""

    // ---- SOAP --------------------------------------------------------------------------------

    private fun soap(serviceName: String, request: Request, remote: InetAddress?): Response {
        val soapAction = request.headers["soapaction"]?.trim('"', ' ') ?: ""
        val service = soapAction.substringBefore('#').ifEmpty { serviceTypeOf(serviceName) }
        val action = soapAction.substringAfter('#', "").ifEmpty {
            Regex("<(?:[A-Za-z0-9_]+:)?Body[^>]*>\\s*<(?:[A-Za-z0-9_]+:)?([A-Za-z]+)").find(request.body)?.groupValues?.get(1) ?: ""
        }
        val body = request.body
        fun arg(name: String) = Dlna.tag(body, name)?.let(Dlna::unescape)
        return try {
            guard?.let { g ->
                val verdict = g.authorize(senderOf(request, remote), ReceiverGuard.accessFor(serviceName, action))
                if (verdict is Verdict.Denied) throw SoapFault(verdict.code, verdict.message)
            }
            val out: List<Pair<String, String>> = when (serviceName) {
                "AVTransport" -> avTransport(action, ::arg)
                "RenderingControl" -> renderingControl(action, ::arg)
                "ConnectionManager" -> connectionManager(action)
                else -> throw SoapFault(401, "Invalid Action")
            }
            xml(Dlna.soapEnvelope(service, action + "Response", out))
        } catch (e: SoapFault) {
            val fault = """<?xml version="1.0" encoding="utf-8"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns="urn:schemas-upnp-org:control-1-0"><errorCode>${e.code}</errorCode><errorDescription>${Dlna.escape(e.message ?: "")}</errorDescription></UPnPError></detail></s:Fault></s:Body></s:Envelope>"""
            Response(500, "Internal Server Error", "text/xml; charset=\"utf-8\"", fault.toByteArray(Charsets.UTF_8))
        }
    }

    private class SoapFault(val code: Int, message: String) : Exception(message)

    private fun serviceTypeOf(name: String) = when (name) {
        "AVTransport" -> Dlna.AV_TRANSPORT
        "RenderingControl" -> Dlna.RENDERING_CONTROL
        else -> CONNECTION_MANAGER
    }

    private fun avTransport(action: String, arg: (String) -> String?): List<Pair<String, String>> {
        val snap = backend.snapshot
        val current = media
        val queued = next
        return when (action) {
            "SetAVTransportURI" -> {
                val uri = arg("CurrentURI")?.trim().orEmpty()
                if (uri.isEmpty()) throw SoapFault(716, "Resource not found")
                if (!playableScheme(uri)) throw SoapFault(714, "Only network addresses (http, https, rtsp …) can be played")
                val parsed = parseMedia(uri, arg("CurrentURIMetaData").orEmpty())
                synchronized(queueLock) {
                    media = parsed
                    // A new address replaces the queue: what was to follow the old one doesn't follow this one.
                    next = null
                    backend.setMedia(parsed)
                }
                emptyList()
            }
            "SetNextAVTransportURI" -> {
                // An empty address takes back what was queued.
                val uri = arg("NextURI")?.trim().orEmpty()
                if (uri.isNotEmpty() && !playableScheme(uri)) throw SoapFault(714, "Only network addresses (http, https, rtsp …) can be played")
                val parsed = if (uri.isEmpty()) null else parseMedia(uri, arg("NextURIMetaData").orEmpty())
                synchronized(queueLock) { next = parsed }
                emptyList()
            }
            "Play" -> {
                if (current == null) throw SoapFault(701, "Transition not available")
                backend.play()
                emptyList()
            }
            "Pause" -> { backend.pause(); emptyList() }
            "Stop" -> {
                synchronized(queueLock) { next = null }
                backend.stop()
                emptyList()
            }
            "Seek" -> {
                val unit = arg("Unit").orEmpty()
                val target = arg("Target").orEmpty()
                if (unit == "REL_TIME" || unit == "ABS_TIME") {
                    val ms = Dlna.parseTime(target) ?: throw SoapFault(711, "Illegal seek target")
                    backend.seek(ms)
                }
                emptyList()
            }
            "Next" -> {
                // Jumps to the queued item, if a sender queued one.
                synchronized(queueLock) {
                    next?.let { n ->
                        media = n
                        next = null
                        backend.advance(n)
                    }
                }
                emptyList()
            }
            "Previous" -> emptyList()
            "GetTransportInfo" -> listOf(
                "CurrentTransportState" to stateOf(snap).upnp,
                "CurrentTransportStatus" to if (snap.error != null) "ERROR_OCCURRED" else "OK",
                "CurrentSpeed" to "1",
            )
            "GetPositionInfo" -> listOf(
                "Track" to if (current != null) "1" else "0",
                "TrackDuration" to formatTime(snap.durationMs),
                "TrackMetaData" to (current?.metadata ?: ""),
                "TrackURI" to (current?.uri ?: ""),
                "RelTime" to formatTime(snap.positionMs),
                "AbsTime" to formatTime(snap.positionMs),
                "RelCount" to "2147483647",
                "AbsCount" to "2147483647",
            )
            "GetMediaInfo" -> listOf(
                "NrTracks" to if (current != null) "1" else "0",
                "MediaDuration" to formatTime(snap.durationMs),
                "CurrentURI" to (current?.uri ?: ""),
                "CurrentURIMetaData" to (current?.metadata ?: ""),
                "NextURI" to (queued?.uri ?: ""),
                "NextURIMetaData" to (queued?.metadata ?: ""),
                "PlayMedium" to "NETWORK",
                "RecordMedium" to "NOT_IMPLEMENTED",
                "WriteStatus" to "NOT_IMPLEMENTED",
            )
            "GetTransportSettings" -> listOf("PlayMode" to "NORMAL", "RecQualityMode" to "NOT_IMPLEMENTED")
            "GetDeviceCapabilities" -> listOf(
                "PlayMedia" to "NETWORK",
                "RecMedia" to "NOT_IMPLEMENTED",
                "RecQualityModes" to "NOT_IMPLEMENTED",
            )
            "GetCurrentTransportActions" -> listOf("Actions" to if (queued != null) "Play,Pause,Stop,Seek,Next" else "Play,Pause,Stop,Seek")
            else -> throw SoapFault(401, "Invalid Action")
        }
    }

    /**
     * The player played [media] to its end: start the item a sender queued (SetNextAVTransportURI), if
     * there is one and both are files that play one after the other. Never for photos, screen mirroring,
     * live streams or playback that follows another screen (several screens, joined).
     */
    override fun playedToEnd(media: TvMedia): Boolean = synchronized(queueLock) {
        val n = next ?: return false
        if (this.media !== media || !autoAdvances(media, n)) return false
        this.media = n
        next = null
        backend.advance(n)
        true
    }

    private fun renderingControl(action: String, arg: (String) -> String?): List<Pair<String, String>> {
        val snap = backend.snapshot
        return when (action) {
            "GetVolume" -> listOf("CurrentVolume" to snap.volume.toString())
            "SetVolume" -> {
                val v = arg("DesiredVolume")?.toIntOrNull() ?: throw SoapFault(402, "Invalid Args")
                backend.setVolume(v.coerceIn(0, 100))
                emptyList()
            }
            "GetMute" -> listOf("CurrentMute" to if (snap.muted) "1" else "0")
            "SetMute" -> {
                val m = arg("DesiredMute").orEmpty()
                backend.setMuted(m == "1" || m.equals("true", ignoreCase = true))
                emptyList()
            }
            "ListPresets" -> listOf("CurrentPresetNameList" to "FactoryDefaults")
            "SelectPreset" -> emptyList()
            else -> throw SoapFault(401, "Invalid Action")
        }
    }

    private fun connectionManager(action: String): List<Pair<String, String>> = when (action) {
        "GetProtocolInfo" -> listOf("Source" to "", "Sink" to SINK_PROTOCOLS)
        "GetCurrentConnectionIDs" -> listOf("ConnectionIDs" to "0")
        "GetCurrentConnectionInfo" -> listOf(
            "RcsID" to "0",
            "AVTransportID" to "0",
            "ProtocolInfo" to "",
            "PeerConnectionManager" to "",
            "PeerConnectionID" to "-1",
            "Direction" to "Input",
            "Status" to "OK",
        )
        else -> throw SoapFault(401, "Invalid Action")
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", total / 3600, (total % 3600) / 60, total % 60)
    }

    // ---- SSDP --------------------------------------------------------------------------------

    private fun startSsdp() {
        val socket = try {
            MulticastSocket(null as java.net.SocketAddress?).apply {
                reuseAddress = true
                bind(InetSocketAddress(Dlna.SSDP_PORT))
                soTimeout = 1000
                timeToLive = 4
            }
        } catch (_: IOException) {
            return
        }
        ssdpSocket = socket
        joinGroups()
        Thread({ ssdpLoop(socket) }, "upnp-ssdp").apply { isDaemon = true; start() }
        Thread({ notifyLoop() }, "upnp-notify").apply { isDaemon = true; start() }
    }

    private fun joinGroups() {
        val socket = ssdpSocket ?: return
        val group = InetSocketAddress(InetAddress.getByName(Dlna.SSDP_ADDRESS), Dlna.SSDP_PORT)
        val list = synchronized(ifacesLock) { ifaces }
        var joined = false
        for (iface in list) {
            try {
                socket.joinGroup(group, iface)
                joined = true
            } catch (_: Exception) {
                // Already a member, or the interface went away.
            }
        }
        if (!joined && list.isEmpty()) try { socket.joinGroup(group, null) } catch (_: Exception) {}
    }

    private fun ssdpLoop(socket: MulticastSocket) {
        val buf = ByteArray(4096)
        while (running && !socket.isClosed) {
            try {
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                val text = String(buf, 0, packet.length, Charsets.UTF_8)
                if (!text.startsWith("M-SEARCH", ignoreCase = true)) continue
                val headers = Dlna.parseSsdp(text)
                val st = headers["st"] ?: continue
                val targets = searchTargets(st)
                if (targets.isEmpty()) continue
                val sender = InetSocketAddress(packet.address, packet.port)
                val mx = headers["mx"]?.toIntOrNull()?.coerceIn(0, 2) ?: 1
                workers.execute {
                    try { Thread.sleep((Math.random() * mx * 400).toLong()) } catch (_: InterruptedException) {}
                    respondToSearch(sender, targets)
                }
            } catch (_: SocketTimeoutException) {
            } catch (_: Exception) {
                if (!running) return
            }
        }
    }

    /** Which of our identities answer a search for [st] (as pairs of ST and USN). */
    internal fun searchTargets(st: String): List<Pair<String, String>> {
        val all = listOf(
            "upnp:rootdevice" to "uuid:$uuid::upnp:rootdevice",
            "uuid:$uuid" to "uuid:$uuid",
            Dlna.MEDIA_RENDERER to "uuid:$uuid::${Dlna.MEDIA_RENDERER}",
            Dlna.AV_TRANSPORT to "uuid:$uuid::${Dlna.AV_TRANSPORT}",
            Dlna.RENDERING_CONTROL to "uuid:$uuid::${Dlna.RENDERING_CONTROL}",
            CONNECTION_MANAGER to "uuid:$uuid::$CONNECTION_MANAGER",
        )
        return if (st == "ssdp:all") all else all.filter { it.first.equals(st, ignoreCase = true) }
    }

    private fun respondToSearch(to: InetSocketAddress, targets: List<Pair<String, String>>) {
        val local = localAddressFor(to.address) ?: return
        DatagramSocket().use { s ->
            for ((st, usn) in targets) {
                val msg = "HTTP/1.1 200 OK\r\n" +
                    "CACHE-CONTROL: max-age=1800\r\n" +
                    "EXT:\r\n" +
                    "LOCATION: http://${local.hostAddress}:$port/description.xml\r\n" +
                    "SERVER: $SERVER\r\n" +
                    "ST: $st\r\n" +
                    "USN: $usn\r\n" +
                    "Content-Length: 0\r\n\r\n"
                val data = msg.toByteArray(Charsets.UTF_8)
                try { s.send(DatagramPacket(data, data.size, to)) } catch (_: IOException) {}
            }
        }
    }

    private fun notifyLoop() {
        var round = 0
        while (running) {
            try { sendNotify("ssdp:alive") } catch (_: Exception) {}
            // A few quick announcements at the start, then every 30 s; re-join the group now and then.
            val wait = if (round < 3) 2000L else 30_000L
            if (++round % 4 == 0) joinGroups()
            try { Thread.sleep(wait) } catch (_: InterruptedException) { return }
        }
    }

    private fun sendNotify(nts: String) {
        val group = InetAddress.getByName(Dlna.SSDP_ADDRESS)
        val list = synchronized(ifacesLock) { ifaces }
        val addresses = list.flatMap { iface -> iface.inetAddresses.toList().filterIsInstance<Inet4Address>().map { iface to it } }
        for ((iface, address) in addresses) {
            MulticastSocket(null as java.net.SocketAddress?).use { s ->
                try {
                    s.bind(InetSocketAddress(address, 0))
                    s.networkInterface = iface
                    s.timeToLive = 4
                } catch (_: Exception) {
                    return@use
                }
                for ((nt, usn) in searchTargets("ssdp:all")) {
                    val msg = "NOTIFY * HTTP/1.1\r\n" +
                        "HOST: ${Dlna.SSDP_ADDRESS}:${Dlna.SSDP_PORT}\r\n" +
                        "CACHE-CONTROL: max-age=1800\r\n" +
                        "LOCATION: http://${address.hostAddress}:$port/description.xml\r\n" +
                        "NT: $nt\r\n" +
                        "NTS: $nts\r\n" +
                        "SERVER: $SERVER\r\n" +
                        "USN: $usn\r\n\r\n"
                    val data = msg.toByteArray(Charsets.UTF_8)
                    try { s.send(DatagramPacket(data, data.size, group, Dlna.SSDP_PORT)) } catch (_: IOException) {}
                }
            }
        }
    }

    /** Our address on the network that [remote] is on. */
    private fun localAddressFor(remote: InetAddress): InetAddress? = try {
        DatagramSocket().use { s ->
            s.connect(remote, Dlna.SSDP_PORT)
            s.localAddress.takeIf { !it.isAnyLocalAddress }
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val MODEL_NAME = "CastApp TV"
        /** Version of the /castapp/capabilities answer (2: decoders, passthrough and subtitles; 3: file types). */
        const val CAPABILITIES_VERSION = 3

        /** Version of the /castapp/status answer. */
        const val STATUS_VERSION = 1

        /** Whether [next] may start by itself after [ended] (see [playedToEnd]). */
        fun autoAdvances(ended: TvMedia, next: TvMedia): Boolean {
            fun follows(m: TvMedia) = m.syncUrl != null || m.joinedFrom != null
            return ended.kind != TvMediaKind.PHOTO && !ended.lowLatency && !ended.live && !follows(ended) &&
                next.kind != TvMediaKind.PHOTO && !next.lowLatency && !follows(next)
        }

        /** Requests from this home network only (private, link-local or loopback addresses). */
        fun isLocal(remote: InetAddress?): Boolean =
            remote != null && (remote.isSiteLocalAddress || remote.isLinkLocalAddress || remote.isLoopbackAddress ||
                isTailnetOrUla(remote))

        /** Tailscale (100.64.0.0/10, shared address space) and IPv6 unique local addresses (fc00::/7): home too. */
        fun isTailnetOrUla(a: InetAddress): Boolean {
            val b = a.address
            return when (b.size) {
                4 -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 64
                16 -> (b[0].toInt() and 0xFE) == 0xFC
                else -> false
            }
        }

        /** Addresses the player may open: network streams only, never this TV's own files or other apps' data. */
        fun playableScheme(uri: String): Boolean =
            uri.substringBefore(':', "").lowercase() in PLAYABLE_SCHEMES

        private val PLAYABLE_SCHEMES = setOf("http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "rtp", "udp", "srt")
        private const val MAX_WORKERS = 32
        private const val SUBSCRIPTION_SECONDS = 1800
        private const val MAX_SUBSCRIPTIONS = 16

        /** A device may only ask to receive the screen itself: the receiver must be at the requester's address. */
        fun mirrorAllowed(remote: InetAddress?, descriptionUrl: String): Boolean {
            if (remote == null || !isLocal(remote)) return false
            val uri = try { java.net.URI(descriptionUrl) } catch (_: Exception) { return false }
            if (uri.scheme != "http" || uri.port !in 1..65535) return false
            val host = uri.host?.trim('[', ']') ?: return false
            return host == remote.hostAddress || (remote.isLoopbackAddress && (host == "localhost" || host.startsWith("127.")))
        }
        const val CONNECTION_MANAGER = "urn:schemas-upnp-org:service:ConnectionManager:1"
        private const val SERVER = "Android/1 UPnP/1.0 CastApp/1.0"
        private const val MAX_BODY = 512 * 1024
        /** Marker CastApp puts into the metadata of its screen-mirroring stream. */
        const val LOW_LATENCY_MARKER = "castapp:lowlatency"

        private val SINK_PROTOCOLS = listOf(
            "video/mp4", "video/x-matroska", "video/webm", "video/mp2t", "video/MP2T", "video/quicktime", "video/x-msvideo",
            "video/mpeg", "application/x-mpegurl", "application/vnd.apple.mpegurl", "application/dash+xml",
            "audio/mpeg", "audio/mp4", "audio/aac", "audio/x-aac", "audio/flac", "audio/x-flac", "audio/ogg", "audio/wav",
            "audio/x-wav", "audio/L16", "image/jpeg", "image/png", "image/webp", "image/gif",
        ).joinToString(",") { "http-get:*:$it:*" }

        /** Reads what to play from the URI and its DIDL-Lite metadata. */
        fun parseMedia(uri: String, metadata: String): TvMedia {
            val title = Dlna.tag(metadata, "title")?.let(Dlna::unescape)?.takeIf { it.isNotBlank() }
                ?: uri.substringBefore('?').substringAfterLast('/').ifEmpty { "Video" }
            val upnpClass = Dlna.tag(metadata, "class").orEmpty()
            val protocolInfo = Regex("protocolInfo=\"([^\"]*)\"").find(metadata)?.groupValues?.get(1).orEmpty()
            val mime = protocolInfo.split(':').getOrNull(2)?.takeIf { it.contains('/') }
            val kind = when {
                upnpClass.contains("imageItem") || mime?.startsWith("image/") == true -> TvMediaKind.PHOTO
                upnpClass.contains("audioItem") || mime?.startsWith("audio/") == true -> TvMediaKind.AUDIO
                else -> TvMediaKind.VIDEO
            }
            val subtitle = subtitleIn(metadata)?.takeIf { it.first.startsWith("http://", true) || it.first.startsWith("https://", true) }
            return TvMedia(
                uri = uri,
                metadata = metadata,
                title = title,
                mimeType = mime,
                kind = kind,
                subtitleUri = subtitle?.first,
                live = protocolInfo.contains("DLNA.ORG_OP=00"),
                lowLatency = metadata.contains(LOW_LATENCY_MARKER),
                subtitleStyle = Dlna.subtitleStyleIn(metadata),
                syncUrl = Dlna.syncUrlIn(metadata),
                subtitleTrack = Dlna.subtitleTrackIn(metadata),
                subtitleMime = subtitle?.second,
                audioTrack = Dlna.audioTrackIn(metadata),
                subtitleFiles = SubtitleFiles.decode(Dlna.subtitleFilesIn(metadata)),
                evenLoudness = metadata.contains(Dlna.LEVEL_MARKER),
                music = io.github.patschgoo.castapp.service.SlideshowMusic.decode(Dlna.musicIn(metadata)),
            )
        }

        /**
         * The one subtitle file of DLNA metadata and the type its sender gave it: Samsung's
         * `sec:CaptionInfoEx` / `sec:CaptionInfo`, else a `<res>` of a subtitle type, else
         * PacketVideo's `pv:subtitleFileUri`. The type: that of a `<res>` with the same address,
         * else the element's own (`sec:type`, `pv:subtitleFileType`).
         */
        private fun subtitleIn(metadata: String): Pair<String, String?>? {
            // (address as written, type) of each <res>.
            val res = Regex("<res\\b([^>]*)>([^<]*)</res>").findAll(metadata).map { m ->
                m.groupValues[2] to Regex("protocolInfo=\"([^\"]*)\"").find(m.groupValues[1])?.groupValues?.get(1)?.split(':')?.getOrNull(2)
            }.toList()
            fun resType(url: String) = res.firstOrNull { (u, mime) -> Dlna.unescape(u).trim() == url && SubtitleFiles.isSubtitleMime(mime) }?.second
            val caption = listOf("CaptionInfoEx", "CaptionInfo").firstNotNullOfOrNull { name ->
                Regex("<(?:[A-Za-z0-9_]+:)?$name(\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_]+:)?$name>", RegexOption.DOT_MATCHES_ALL).find(metadata)
            }
            val pv = Regex("\\bpv:subtitleFileUri=\"([^\"]*)\"").find(metadata)
            val (url, ownType) = when {
                caption != null -> caption.groupValues[2].trim() to typeAttribute(caption.groupValues[1])
                else -> res.firstOrNull { (_, mime) -> SubtitleFiles.isSubtitleMime(mime) }?.let { it.first to null }
                    ?: pv?.let { it.groupValues[1] to Regex("\\bpv:subtitleFileType=\"([^\"]*)\"").find(metadata)?.groupValues?.get(1) }
                    ?: return null
            }
            val address = Dlna.unescape(url).trim().takeIf { it.startsWith("http") } ?: return null
            return address to (resType(address) ?: ownType?.let(Dlna::unescape)?.trim()?.ifEmpty { null })
        }

        /** `sec:type="srt"` (any prefix) of a caption element. */
        private fun typeAttribute(attributes: String): String? =
            Regex("(?:^|\\s)(?:[A-Za-z0-9_]+:)?type=\"([^\"]*)\"").find(attributes)?.groupValues?.get(1)
    }
}

/** Service descriptions (SCPD) some DLNA apps read before they cast. */
private object Scpd {
    private class Arg(val name: String, val dir: String, val variable: String)
    private class Action(val name: String, val args: List<Arg>)
    private class Variable(val name: String, val type: String, val events: Boolean = false, val allowed: List<String> = emptyList())

    private fun inArg(name: String, v: String) = Arg(name, "in", v)
    private fun outArg(name: String, v: String) = Arg(name, "out", v)
    private val instance = inArg("InstanceID", "A_ARG_TYPE_InstanceID")

    private fun build(actions: List<Action>, variables: List<Variable>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\">")
        append("<specVersion><major>1</major><minor>0</minor></specVersion><actionList>")
        for (a in actions) {
            append("<action><name>").append(a.name).append("</name><argumentList>")
            for (arg in a.args) {
                append("<argument><name>").append(arg.name).append("</name><direction>").append(arg.dir)
                    .append("</direction><relatedStateVariable>").append(arg.variable).append("</relatedStateVariable></argument>")
            }
            append("</argumentList></action>")
        }
        append("</actionList><serviceStateTable>")
        for (v in variables) {
            append("<stateVariable sendEvents=\"").append(if (v.events) "yes" else "no").append("\"><name>").append(v.name)
                .append("</name><dataType>").append(v.type).append("</dataType>")
            if (v.allowed.isNotEmpty()) {
                append("<allowedValueList>")
                v.allowed.forEach { append("<allowedValue>").append(it).append("</allowedValue>") }
                append("</allowedValueList>")
            }
            append("</stateVariable>")
        }
        append("</serviceStateTable></scpd>")
    }

    val AV_TRANSPORT = build(
        listOf(
            Action("SetAVTransportURI", listOf(instance, inArg("CurrentURI", "AVTransportURI"), inArg("CurrentURIMetaData", "AVTransportURIMetaData"))),
            Action("SetNextAVTransportURI", listOf(instance, inArg("NextURI", "NextAVTransportURI"), inArg("NextURIMetaData", "NextAVTransportURIMetaData"))),
            Action("GetMediaInfo", listOf(
                instance, outArg("NrTracks", "NumberOfTracks"), outArg("MediaDuration", "CurrentMediaDuration"),
                outArg("CurrentURI", "AVTransportURI"), outArg("CurrentURIMetaData", "AVTransportURIMetaData"),
                outArg("NextURI", "NextAVTransportURI"), outArg("NextURIMetaData", "NextAVTransportURIMetaData"),
                outArg("PlayMedium", "PlaybackStorageMedium"), outArg("RecordMedium", "RecordStorageMedium"),
                outArg("WriteStatus", "RecordMediumWriteStatus"),
            )),
            Action("GetTransportInfo", listOf(
                instance, outArg("CurrentTransportState", "TransportState"),
                outArg("CurrentTransportStatus", "TransportStatus"), outArg("CurrentSpeed", "TransportPlaySpeed"),
            )),
            Action("GetPositionInfo", listOf(
                instance, outArg("Track", "CurrentTrack"), outArg("TrackDuration", "CurrentTrackDuration"),
                outArg("TrackMetaData", "CurrentTrackMetaData"), outArg("TrackURI", "CurrentTrackURI"),
                outArg("RelTime", "RelativeTimePosition"), outArg("AbsTime", "AbsoluteTimePosition"),
                outArg("RelCount", "RelativeCounterPosition"), outArg("AbsCount", "AbsoluteCounterPosition"),
            )),
            Action("GetDeviceCapabilities", listOf(
                instance, outArg("PlayMedia", "PossiblePlaybackStorageMedia"),
                outArg("RecMedia", "PossibleRecordStorageMedia"), outArg("RecQualityModes", "PossibleRecordQualityModes"),
            )),
            Action("GetTransportSettings", listOf(instance, outArg("PlayMode", "CurrentPlayMode"), outArg("RecQualityMode", "CurrentRecordQualityMode"))),
            Action("Stop", listOf(instance)),
            Action("Play", listOf(instance, inArg("Speed", "TransportPlaySpeed"))),
            Action("Pause", listOf(instance)),
            Action("Seek", listOf(instance, inArg("Unit", "A_ARG_TYPE_SeekMode"), inArg("Target", "A_ARG_TYPE_SeekTarget"))),
            Action("Next", listOf(instance)),
            Action("Previous", listOf(instance)),
            Action("GetCurrentTransportActions", listOf(instance, outArg("Actions", "CurrentTransportActions"))),
        ),
        listOf(
            Variable("TransportState", "string", allowed = TransportState.entries.map { it.upnp }),
            Variable("TransportStatus", "string", allowed = listOf("OK", "ERROR_OCCURRED")),
            Variable("PlaybackStorageMedium", "string"),
            Variable("RecordStorageMedium", "string"),
            Variable("PossiblePlaybackStorageMedia", "string"),
            Variable("PossibleRecordStorageMedia", "string"),
            Variable("CurrentPlayMode", "string", allowed = listOf("NORMAL")),
            Variable("TransportPlaySpeed", "string", allowed = listOf("1")),
            Variable("RecordMediumWriteStatus", "string"),
            Variable("CurrentRecordQualityMode", "string"),
            Variable("PossibleRecordQualityModes", "string"),
            Variable("NumberOfTracks", "ui4"),
            Variable("CurrentTrack", "ui4"),
            Variable("CurrentTrackDuration", "string"),
            Variable("CurrentMediaDuration", "string"),
            Variable("CurrentTrackMetaData", "string"),
            Variable("CurrentTrackURI", "string"),
            Variable("AVTransportURI", "string"),
            Variable("AVTransportURIMetaData", "string"),
            Variable("NextAVTransportURI", "string"),
            Variable("NextAVTransportURIMetaData", "string"),
            Variable("RelativeTimePosition", "string"),
            Variable("AbsoluteTimePosition", "string"),
            Variable("RelativeCounterPosition", "i4"),
            Variable("AbsoluteCounterPosition", "i4"),
            Variable("CurrentTransportActions", "string"),
            Variable("LastChange", "string", events = true),
            Variable("A_ARG_TYPE_SeekMode", "string", allowed = listOf("REL_TIME", "ABS_TIME", "TRACK_NR")),
            Variable("A_ARG_TYPE_SeekTarget", "string"),
            Variable("A_ARG_TYPE_InstanceID", "ui4"),
        ),
    )

    val RENDERING_CONTROL = build(
        listOf(
            Action("ListPresets", listOf(instance, outArg("CurrentPresetNameList", "PresetNameList"))),
            Action("SelectPreset", listOf(instance, inArg("PresetName", "A_ARG_TYPE_PresetName"))),
            Action("GetMute", listOf(instance, inArg("Channel", "A_ARG_TYPE_Channel"), outArg("CurrentMute", "Mute"))),
            Action("SetMute", listOf(instance, inArg("Channel", "A_ARG_TYPE_Channel"), inArg("DesiredMute", "Mute"))),
            Action("GetVolume", listOf(instance, inArg("Channel", "A_ARG_TYPE_Channel"), outArg("CurrentVolume", "Volume"))),
            Action("SetVolume", listOf(instance, inArg("Channel", "A_ARG_TYPE_Channel"), inArg("DesiredVolume", "Volume"))),
        ),
        listOf(
            Variable("PresetNameList", "string"),
            Variable("Mute", "boolean"),
            Variable("Volume", "ui2"),
            Variable("LastChange", "string", events = true),
            Variable("A_ARG_TYPE_Channel", "string", allowed = listOf("Master")),
            Variable("A_ARG_TYPE_InstanceID", "ui4"),
            Variable("A_ARG_TYPE_PresetName", "string", allowed = listOf("FactoryDefaults")),
        ),
    )

    val CONNECTION_MANAGER = build(
        listOf(
            Action("GetProtocolInfo", listOf(outArg("Source", "SourceProtocolInfo"), outArg("Sink", "SinkProtocolInfo"))),
            Action("GetCurrentConnectionIDs", listOf(outArg("ConnectionIDs", "CurrentConnectionIDs"))),
            Action("GetCurrentConnectionInfo", listOf(
                inArg("ConnectionID", "A_ARG_TYPE_ConnectionID"), outArg("RcsID", "A_ARG_TYPE_RcsID"),
                outArg("AVTransportID", "A_ARG_TYPE_AVTransportID"), outArg("ProtocolInfo", "A_ARG_TYPE_ProtocolInfo"),
                outArg("PeerConnectionManager", "A_ARG_TYPE_ConnectionManager"), outArg("PeerConnectionID", "A_ARG_TYPE_ConnectionID"),
                outArg("Direction", "A_ARG_TYPE_Direction"), outArg("Status", "A_ARG_TYPE_ConnectionStatus"),
            )),
        ),
        listOf(
            Variable("SourceProtocolInfo", "string", events = true),
            Variable("SinkProtocolInfo", "string", events = true),
            Variable("CurrentConnectionIDs", "string", events = true),
            Variable("A_ARG_TYPE_ConnectionStatus", "string", allowed = listOf("OK", "ContentFormatMismatch", "InsufficientBandwidth", "UnreliableChannel", "Unknown")),
            Variable("A_ARG_TYPE_ConnectionManager", "string"),
            Variable("A_ARG_TYPE_Direction", "string", allowed = listOf("Input", "Output")),
            Variable("A_ARG_TYPE_ProtocolInfo", "string"),
            Variable("A_ARG_TYPE_ConnectionID", "i4"),
            Variable("A_ARG_TYPE_AVTransportID", "i4"),
            Variable("A_ARG_TYPE_RcsID", "i4"),
        ),
    )
}
