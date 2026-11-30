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
    /** Adds per guest name in a row before the host's queue is protected (no flooding). */
    const val MAX_ITEMS_PER_GUEST = 50

    enum class LinkProblem { NOT_HTTP, YOUTUBE, TOO_LONG }

    /** Why a link can't go in the queue, or null when it can. */
    fun linkProblem(url: String): LinkProblem? {
        if (url.length > 2048) return LinkProblem.TOO_LONG
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return LinkProblem.NOT_HTTP
        val host = lower.substringAfter("://").substringBefore('/').substringBefore(':').removePrefix("www.").removePrefix("m.")
        if (host == "youtube.com" || host == "youtu.be" || host.endsWith(".youtube.com")) return LinkProblem.YOUTUBE
        return null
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

    /** Whether an upload of [length] bytes fits, with [freeBytes] free on the phone. */
    fun uploadFits(length: Long, freeBytes: Long): Boolean =
        length in 1..MAX_UPLOAD_BYTES && freeBytes - length >= KEEP_FREE_BYTES

    /** A small JSON body, or null when it isn't one. */
    fun json(text: String): JSONObject? = try { JSONObject(text) } catch (_: Exception) { null }

    private fun clean(text: String?, max: Int): String =
        (text ?: "").filter { !it.isISOControl() }.trim().take(max)

    private fun decode(s: String): String = try { java.net.URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }
}
