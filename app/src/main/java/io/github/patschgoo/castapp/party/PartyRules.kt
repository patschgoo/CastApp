package io.github.patschgoo.castapp.party

import org.json.JSONObject

/** What guests may send, checked before anything reaches the queue (plain JVM, tested). */
object PartyRules {
    /** Uploads up to this size; the phone also keeps [KEEP_FREE_BYTES] free. */
    const val MAX_UPLOAD_BYTES = 8L * 1024 * 1024 * 1024
    const val KEEP_FREE_BYTES = 1L * 1024 * 1024 * 1024
    /** Bodies of the small requests (add a link, a control). */
    const val MAX_SMALL_BODY = 16 * 1024
    const val MAX_NAME = 40
    const val MAX_TITLE = 120
    /** Adds per guest phone (its address, not the typed name) before the host's queue is protected (no flooding). */
    const val MAX_ITEMS_PER_GUEST = 50

    enum class LinkProblem { NOT_HTTP, YOUTUBE, TOO_LONG, LOCAL }

    /** Links the host has not said OK to yet, at most this many at once (all guests together). */
    const val MAX_WAITING_LINKS = 5

    /**
     * 4.11.0 (risk check R7): a guest's link is fetched by the host's phone, from the host's internet address.
     * Links from these well-known video sites go straight into the queue; any other site waits for the
     * host's OK (once per site and party).
     */
    val KNOWN_VIDEO_SITES = listOf(
        "archive.org", "vimeo.com", "vimeocdn.com", "dailymotion.com", "dmcdn.net",
        "wikimedia.org", "commondatastorage.googleapis.com", "twitch.tv", "ttvnw.net",
    )

    /** The link's host name in lower case, or null. */
    fun hostOf(url: String): String? = try { java.net.URI(url.trim()).host?.lowercase()?.trimEnd('.') } catch (_: Exception) { null }

    /** Is [host] one of [KNOWN_VIDEO_SITES] or below one (player.vimeo.com, ia800.us.archive.org)? */
    fun knownVideoSite(host: String?): Boolean {
        val h = host?.lowercase()?.trimEnd('.') ?: return false
        return KNOWN_VIDEO_SITES.any { h == it || h.endsWith(".$it") }
    }

    /** Why a link can't go in the queue, or null when it can. */
    fun linkProblem(url: String): LinkProblem? {
        if (url.length > 2048) return LinkProblem.TOO_LONG
        val text = url.trim()
        val lower = text.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return LinkProblem.NOT_HTTP
        // Parsed the way the player reads it (cross-check 2026-12-01): "#", "@" or "\" can't hide the real host,
        // e.g. "http://192.168.1.1#@example.com/" is the router, not example.com.
        if ('\\' in text) return LinkProblem.NOT_HTTP
        val uri = try { java.net.URI(text) } catch (_: Exception) { return LinkProblem.NOT_HTTP }
        // A name the URI parser can't read as a host name (e.g. "0x7f.1") still counts as home when it looks like one.
        val host = uri.host?.lowercase() ?: run {
            val auth = uri.rawAuthority?.substringAfterLast('@')?.lowercase().orEmpty()
            return if (auth.isNotEmpty() && isLocalHost(auth)) LinkProblem.LOCAL else LinkProblem.NOT_HTTP
        }
        val bare = host.removePrefix("www.").removePrefix("m.")
        if (bare == "youtube.com" || bare == "youtu.be" || bare.endsWith(".youtube.com")) return LinkProblem.YOUTUBE
        if (isLocalHost(host)) return LinkProblem.LOCAL
        if (uri.rawUserInfo != null) return LinkProblem.NOT_HTTP // a name and password in a guest's link: refused
        return null
    }

    /** An address on this phone or the home network (also Tailscale's 100.64/10 and IPv6 private ranges). */
    fun isLocalAddress(a: java.net.InetAddress): Boolean {
        if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return true
        val b = a.address
        if (b.size == 4) {
            val x = b[0].toInt() and 0xFF
            val y = b[1].toInt() and 0xFF
            return x == 0 || (x == 100 && y in 64..127) || x >= 224
        }
        // IPv6 unique local (fc00::/7) and IPv4 written as IPv6
        if ((b[0].toInt() and 0xFE) == 0xFC) return true
        if (b.size != 16) return false
        return embeddedIpv4(b).any { isLocalAddress(java.net.InetAddress.getByAddress(it)) }
    }

    /**
     * The IPv4 addresses an IPv6 address carries: IPv4-mapped (::ffff:a.b.c.d) and -compatible (::a.b.c.d),
     * NAT64 (64:ff9b::/96), 6to4 (2002:aabb:ccdd::/16) and Teredo (2001:0::/32: the server's address, and the
     * client's in the last 32 bits, each bit flipped). A tunnel to the router is as local as the router.
     */
    internal fun embeddedIpv4(b: ByteArray): List<ByteArray> {
        if (b.size != 16) return emptyList()
        fun u(i: Int) = b[i].toInt() and 0xFF
        val out = ArrayList<ByteArray>()
        if ((0 until 10).all { u(it) == 0 } && u(10) == 0xFF && u(11) == 0xFF) out += b.copyOfRange(12, 16)
        if ((0 until 12).all { u(it) == 0 } && (12 until 16).any { u(it) != 0 }) out += b.copyOfRange(12, 16)
        if (u(0) == 0x00 && u(1) == 0x64 && u(2) == 0xFF && u(3) == 0x9B && (4 until 12).all { u(it) == 0 }) out += b.copyOfRange(12, 16)
        if (u(0) == 0x20 && u(1) == 0x02) out += b.copyOfRange(2, 6)
        if (u(0) == 0x20 && u(1) == 0x01 && u(2) == 0 && u(3) == 0) {
            out += b.copyOfRange(4, 8)
            out += ByteArray(4) { (b[12 + it].toInt() xor 0xFF).toByte() }
        }
        return out
    }

    /**
     * Whether [authority] (host with an optional port) names the phone itself or the home network: guests may
     * only add links from the Internet, so the page can't make the host's phone fetch the router, the TV or
     * another device at home. Names are checked as written (a public name that points home is not looked up).
     */
    private val HOME_NAMES = listOf("localhost", "local", "lan", "home", "home.arpa", "fritz.box", "internal")

    fun isLocalHost(authority: String): Boolean {
        val a = authority.lowercase().trim()
        val host = if (a.startsWith("[")) a.substringAfter('[').substringBefore(']') else a.substringBeforeLast(':').takeIf { a.count { it == ':' } == 1 } ?: a
        if (host.isEmpty() || HOME_NAMES.any { host == it || host.endsWith(".$it") } || !host.contains('.') && !host.contains(':')) return true
        if (host.contains(':')) {
            if (host == "::" || host == "::1" || host.startsWith("fe80") || host.startsWith("fc") || host.startsWith("fd") ||
                host.startsWith("::ffff:")
            ) return true
            // An IPv6 literal (only hex digits, colons, dots): read without any look-up, and tunnels that carry an
            // IPv4 address (6to4, Teredo, NAT64) count as that address. Anything else with colons is refused.
            if (host.any { !(it.isDigit() || it in 'a'..'f' || it == ':' || it == '.') }) return true
            val bytes = ipv6Bytes(host) ?: return true
            return isLocalAddress(java.net.InetAddress.getByAddress(bytes))
        }
        val parts = host.split('.')
        if (parts.size == 4 && parts.all { it.isNotEmpty() && it.all(Char::isDigit) }) {
            val n = parts.map { it.toIntOrNull() ?: return true }
            if (n.any { it > 255 }) return true
            return n[0] == 0 || n[0] == 10 || n[0] == 127 || (n[0] == 169 && n[1] == 254) || (n[0] == 172 && n[1] in 16..31) ||
                (n[0] == 192 && n[1] == 168) || (n[0] == 100 && n[1] in 64..127) || n[0] >= 224
        }
        // Numbers written another way (one big number, hex, octal) are refused rather than guessed.
        return parts.last().all { it.isDigit() } || host.startsWith("0x") || parts.any { it.startsWith("0x") }
    }

    /** The 16 bytes of the IPv6 literal [text] (lower case, no brackets or zone), or null when it isn't one. Never looks anything up. */
    internal fun ipv6Bytes(text: String): ByteArray? {
        if (text.count { it == ':' } < 2 || text.indexOf("::") != text.lastIndexOf("::")) return null
        fun groups(part: String, last: Boolean): List<Int>? {
            if (part.isEmpty()) return emptyList()
            val out = ArrayList<Int>()
            val items = part.split(':')
            for ((n, g) in items.withIndex()) {
                if (last && n == items.lastIndex && '.' in g) {
                    val q = g.split('.')
                    if (q.size != 4 || q.any { it.isEmpty() || it.length > 3 || !it.all(Char::isDigit) || it.toInt() > 255 }) return null
                    out += (q[0].toInt() shl 8) or q[1].toInt()
                    out += (q[2].toInt() shl 8) or q[3].toInt()
                } else {
                    if (g.isEmpty() || g.length > 4) return null
                    out += g.toIntOrNull(16) ?: return null
                }
            }
            return out
        }
        val words: List<Int> = if ("::" in text) {
            val head = groups(text.substringBefore("::"), last = false) ?: return null
            val tail = groups(text.substringAfter("::"), last = true) ?: return null
            if (head.size + tail.size > 7) return null
            head + List(8 - head.size - tail.size) { 0 } + tail
        } else {
            groups(text, last = true)?.takeIf { it.size == 8 } ?: return null
        }
        return ByteArray(16) { i -> (words[i / 2] shr (if (i % 2 == 0) 8 else 0) and 0xFF).toByte() }
    }

    /** A guest's name as shown next to what they added: printable, trimmed, short; "Guest" when empty. */
    fun cleanName(name: String?): String =
        clean(name, MAX_NAME).ifEmpty { "Guest" }

    /** A title for a link or file: [given], else the file name in [fallback] without its type. */
    fun cleanTitle(given: String?, fallback: String): String =
        clean(given, MAX_TITLE).ifEmpty {
            clean(fallback.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/').let(::decode).substringBeforeLast('.'), MAX_TITLE)
        }.ifEmpty { "Video" }

    /** A file name safe to keep on the phone: letters, digits, dot, dash, underscore; never a path. */
    fun safeFileName(name: String?): String {
        val base = (name ?: "").substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.map { if (it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') it else '_' }.joinToString("")
            .trimStart('.').take(100)
        return cleaned.ifEmpty { "video" }
    }

    /** Whether an upload of [length] bytes fits, with [freeBytes] free on the phone and [reserved] bytes still arriving. */
    fun uploadFits(length: Long, freeBytes: Long, reserved: Long = 0): Boolean =
        length in 1..MAX_UPLOAD_BYTES && freeBytes - reserved - length >= KEEP_FREE_BYTES

    /** A small JSON body, or null when it isn't one. */
    fun json(text: String): JSONObject? = try { JSONObject(text) } catch (_: Exception) { null }

    private fun clean(text: String?, max: Int): String =
        (text ?: "").filter { !it.isISOControl() }.trim().take(max)

    private fun decode(s: String): String = try { java.net.URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }
}
