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
        if (b.size == 16 && (0 until 10).all { b[it].toInt() == 0 } && b[10].toInt() == -1 && b[11].toInt() == -1) {
            return isLocalAddress(java.net.InetAddress.getByAddress(b.copyOfRange(12, 16)))
        }
        return false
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
            return host == "::" || host == "::1" || host.startsWith("fe80") || host.startsWith("fc") || host.startsWith("fd") ||
                host.startsWith("::ffff:")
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
