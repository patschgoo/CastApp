package io.github.patschgoo.castapp.stream

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.io.encoding.Base64

/**
 * Relays web videos through the phone. Many sites only hand out their videos with
 * the right cookies/referrer, and HLS streams need CORS headers that a Cast
 * device's player insists on. The proxy adds both, and rewrites HLS playlists so
 * every segment also goes through it.
 */
class WebProxy(private val server: MediaServer, @Volatile var headers: Map<String, String> = emptyMap()) {

    /** Accept self-signed HTTPS certificates (the user's own NAS). */
    @Volatile var trustAll: Boolean = false

    /**
     * A party guest's link (4.9.2): the phone looks the name up itself, refuses home addresses and connects to the
     * address it checked, so a name that changes between the check and the fetch (DNS rebinding) can't send it home.
     * No redirects are followed or passed on. HTTPS connects by name: a device at home can't show that name's
     * certificate (never with [trustAll], which guests don't get).
     */
    @Volatile var publicOnly: Boolean = false

    /** When set, HLS master playlists are cut down to this quality level. */
    @Volatile var variantUrl: String? = null

    /** Called with the quality levels whenever a master playlist passes through. */
    @Volatile var onVariants: ((List<HlsVariant>) -> Unit)? = null

    init {
        server.addPrefixRoute(PREFIX) { request, socket, out -> handle(request, socket, out) }
    }

    /**
     * Path on our server that serves [url] through the proxy. A guest's path carries its own mark ([GUEST]), so a
     * segment or range request that arrives after the queue moved on to the host's item is still checked (4.9.10).
     */
    fun pathFor(url: String, guest: Boolean = publicOnly): String {
        val name = url.substringBefore('?').substringAfterLast('/').let(MediaServer::safeName).take(60)
        return "/${server.token}/$PREFIX" + (if (guest) GUEST else "") + ENCODER.encode(url.toByteArray()) + "/" + name
    }

    private fun handle(request: TokenHttpServer.Request, socket: java.net.Socket, out: OutputStream) {
        val raw = request.path.substringAfter("/$PREFIX").substringBefore('/')
        // Decided by the request, never by the current item: a guest's late segment request stays a guest's.
        val guest = raw.startsWith(GUEST)
        val encoded = raw.removePrefix(GUEST)
        val target = try { String(DECODER.decode(encoded)) } catch (_: Exception) { null }
        if (target == null || !(target.startsWith("http://") || target.startsWith("https://"))) {
            server.writeResponseHead(out, 404, "Not Found", "text/plain", 0, emptyMap())
            return
        }
        socket.soTimeout = 0
        var conn: HttpURLConnection? = null
        try {
            val opened = if (guest) openPublic(target) else URL(target).openConnection() as HttpURLConnection
            if (opened == null) {
                server.writeResponseHead(out, 403, "Forbidden", "text/plain", 0, emptyMap())
                return
            }
            conn = opened.apply {
                if (!guest && trustAll && this is javax.net.ssl.HttpsURLConnection) {
                    sslSocketFactory = io.github.patschgoo.castapp.network.RawHttp.trustAllFactory()
                    hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
                }
                connectTimeout = 10_000
                readTimeout = 30_000
                instanceFollowRedirects = !guest
                requestMethod = if (request.isHead) "HEAD" else "GET"
                // The host's item headers (cookies, referer, tokens) never go to a guest's link (B8).
                for ((k, v) in headersFor(guest, headers)) setRequestProperty(k, v)
                request.headers["range"]?.let { setRequestProperty("Range", it) }
            }
            val code = conn.responseCode
            if (guest && code in 300..399) {
                server.writeResponseHead(out, 502, "Bad Gateway", "text/plain", 0, emptyMap())
                return
            }
            val type = conn.contentType
            if (code in 200..299 && HlsRewriter.isPlaylist(target, type)) {
                var text = conn.inputStream.use { readLimited(it, 4 * 1024 * 1024) }.toString(Charsets.UTF_8)
                // A guest's plain-http link was fetched from the pinned address: resolve relative lines against the
                // name the guest sent, so the segments keep their Host (name-based hosting, CDNs).
                val base = if (guest) URI(target) else URI(conn.url.toString())
                if (HlsVariants.isMaster(text)) {
                    val variants = HlsVariants.parse(text, base)
                    onVariants?.invoke(variants)
                    val keep = variantUrl
                    if (keep != null && variants.any { it.url == keep }) text = HlsVariants.keepOnly(text, base, keep)
                }
                val rewritten = HlsRewriter.rewrite(text, base) { pathFor(it, guest) }.toByteArray()
                server.writeResponseHead(out, 200, "OK", "application/vnd.apple.mpegurl", rewritten.size.toLong(), emptyMap())
                if (!request.isHead) out.write(rewritten)
                out.flush()
                return
            }
            val extra = LinkedHashMap<String, String>()
            conn.getHeaderField("Content-Range")?.let { extra["Content-Range"] = it }
            conn.getHeaderField("Accept-Ranges")?.let { extra["Accept-Ranges"] = it }
            val length = conn.getHeaderField("Content-Length")?.toLongOrNull() ?: -1L
            val reason = when (code) { 200 -> "OK"; 206 -> "Partial Content"; else -> "Upstream $code" }
            server.writeResponseHead(out, code, reason, type, length, extra)
            if (!request.isHead && code < 400) {
                val input = conn.inputStream
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            out.flush()
        } catch (_: IOException) {
            try { server.writeResponseHead(out, 502, "Bad Gateway", "text/plain", 0, emptyMap()) } catch (_: IOException) {}
        } finally {
            conn?.disconnect()
        }
    }

    /** [target] opened for a party guest (see [publicOnly]), or null when its name points home. */
    private fun openPublic(target: String): HttpURLConnection? {
        val uri = URI(target)
        val host = uri.host?.removePrefix("[")?.removeSuffix("]") ?: return null
        val addresses = java.net.InetAddress.getAllByName(host).toList()
        if (addresses.isEmpty() || addresses.any(io.github.patschgoo.castapp.party.PartyRules::isLocalAddress)) return null
        if (uri.scheme.equals("https", ignoreCase = true)) return URL(target).openConnection() as HttpURLConnection
        return (URL(pinnedUrl(uri, addresses.first())).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Host", if (uri.port != -1) "${uri.host}:${uri.port}" else uri.host)
        }
    }

    private fun readLimited(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        const val PREFIX = "p/"

        /** Marks a guest's path; '.' never appears in URL-safe Base64. */
        const val GUEST = "g."

        /** The headers sent upstream: the current item's for the host's paths, none for a guest's. */
        fun headersFor(guest: Boolean, itemHeaders: Map<String, String>): Map<String, String> =
            if (guest) emptyMap() else itemHeaders

        /** [uri] (plain http) with its host replaced by [ip], the address that was checked. */
        fun pinnedUrl(uri: URI, ip: java.net.InetAddress): String {
            val host = if (ip is java.net.Inet6Address) "[" + ip.hostAddress!!.substringBefore('%') + "]" else ip.hostAddress!!
            return "http://" + host + (if (uri.port != -1) ":${uri.port}" else "") + (uri.rawPath?.ifEmpty { "/" } ?: "/") +
                (uri.rawQuery?.let { "?$it" } ?: "")
        }
        private val ENCODER = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        private val DECODER = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    }
}

/** Rewrites every URL in an HLS playlist (segments, keys, init sections, variants). */
object HlsRewriter {
    private val URI_ATTR = Regex("URI=\"([^\"]*)\"")

    fun isPlaylist(url: String, contentType: String?): Boolean =
        contentType?.contains("mpegurl", ignoreCase = true) == true ||
            url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

    fun rewrite(playlist: String, base: URI, mapper: (String) -> String): String {
        val out = StringBuilder(playlist.length + 1024)
        for (raw in playlist.lineSequence()) {
            val line = raw.trimEnd('\r')
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> out.append(line)
                trimmed.startsWith("#") -> out.append(
                    URI_ATTR.replace(line) { m -> "URI=\"" + mapper(resolve(base, m.groupValues[1])) + "\"" },
                )
                else -> out.append(mapper(resolve(base, trimmed)))
            }
            out.append('\n')
        }
        return out.toString().trimEnd('\n') + "\n"
    }

    fun resolve(base: URI, ref: String): String = try {
        base.resolve(URI(ref.replace(" ", "%20"))).toString()
    } catch (_: Exception) {
        if (ref.startsWith("http")) ref else base.toString().substringBeforeLast('/') + "/" + ref
    }
}
