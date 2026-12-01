package io.github.patschgoo.castapp.party

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL

/**
 * The network half of the party's link check (cross-check 2026-12-01): a guest's link may name a public host
 * that points home (its name resolves to 192.168.x.x) or answer with a redirect to the router or the TV. Before a
 * link goes into the queue the phone looks up every host on the way and follows up to [MAX_HOPS] redirects
 * itself; the queue gets the last, checked address.
 */
object PartyLinkCheck {
    const val MAX_HOPS = 5
    private const val TIMEOUT_MS = 5000

    /** The checked address to play, or the problem. */
    data class Result(val url: String?, val problem: PartyRules.LinkProblem?)

    fun check(
        url: String,
        resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
        next: (String) -> String? = ::redirectOf,
    ): Result {
        var current = url.trim()
        repeat(MAX_HOPS + 1) {
            PartyRules.linkProblem(current)?.let { return Result(null, it) }
            val host = URI(current).host ?: return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            val addresses = try {
                resolve(host.removePrefix("[").removeSuffix("]"))
            } catch (_: Exception) {
                return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            }
            if (addresses.isEmpty() || addresses.any(PartyRules::isLocalAddress)) return Result(null, PartyRules.LinkProblem.LOCAL)
            val target = try { next(current) } catch (_: Exception) { null } ?: return Result(current, null)
            current = try { URI(current).resolve(target).toString() } catch (_: Exception) { return Result(null, PartyRules.LinkProblem.NOT_HTTP) }
        }
        return Result(null, PartyRules.LinkProblem.NOT_HTTP) // too many redirects
    }

    /** Where the address sends the player on (a 3xx Location), or null when it answers itself. */
    fun redirectOf(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.requestMethod = "GET"
            c.setRequestProperty("Range", "bytes=0-0")
            val code = c.responseCode
            return if (code in 300..399) c.getHeaderField("Location") else null
        } finally {
            c.disconnect()
        }
    }
}
