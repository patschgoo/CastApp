package io.github.patschgoo.castapp.party

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL

/**
 * The network half of the party's link check (cross-check 2026-12-01): a guest's link may name a public host
 * that points home (its name resolves to 192.168.x.x) or answer with a redirect to the router or the TV. Before a
 * link goes into the queue the phone looks up every host on the way and follows up to [MAX_HOPS] redirects
 * itself; the queue gets the last, checked address. Each look-up and each request may take [HOP_TIMEOUT_MS], the
 * whole chain [TOTAL_MS] (a slow link is refused rather than holding the page).
 *
 * The gap that is left (DNS rebinding): the name is looked up here, but the TV (or the phone's player) looks it up
 * again when it plays, and a name with a short TTL can answer differently by then. Java can't see TTLs, so the
 * check runs once more right before the item goes to the TV (MediaCastSession.playIndex, for party entries), which narrows
 * the window to a few seconds but can't close it; that would need the phone to fetch and pass on the video itself.
 */
object PartyLinkCheck {
    const val MAX_HOPS = 5
    const val HOP_TIMEOUT_MS = 3000
    const val TOTAL_MS = 8000L

    /** The checked address to play, or the problem. */
    data class Result(val url: String?, val problem: PartyRules.LinkProblem?)

    private val pool = java.util.concurrent.Executors.newCachedThreadPool { r ->
        Thread(r, "party-link-check").apply { isDaemon = true }
    }

    fun check(
        url: String,
        resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
        next: (String) -> String? = { redirectOf(it) },
        now: () -> Long = { System.nanoTime() / 1_000_000 },
        totalMs: Long = TOTAL_MS,
    ): Result {
        val deadline = now() + totalMs
        fun left(): Long = minOf(HOP_TIMEOUT_MS.toLong(), deadline - now())
        var current = url.trim()
        repeat(MAX_HOPS + 1) {
            PartyRules.linkProblem(current)?.let { return Result(null, it) }
            val host = URI(current).host ?: return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            if (left() <= 0) return Result(null, PartyRules.LinkProblem.NOT_HTTP) // too slow
            val addresses = try {
                within(left()) { resolve(host.removePrefix("[").removeSuffix("]")) }
            } catch (_: Exception) {
                return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            }
            if (addresses.isEmpty() || addresses.any(PartyRules::isLocalAddress)) return Result(null, PartyRules.LinkProblem.LOCAL)
            if (left() <= 0) return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            // A host that doesn't answer in time (or at all) is refused: else a slow answer could hide a redirect home.
            val target = try {
                within(left()) { next(current) }
            } catch (_: Exception) {
                return Result(null, PartyRules.LinkProblem.NOT_HTTP)
            } ?: return Result(current, null)
            current = try { URI(current).resolve(target).toString() } catch (_: Exception) { return Result(null, PartyRules.LinkProblem.NOT_HTTP) }
        }
        return Result(null, PartyRules.LinkProblem.NOT_HTTP) // too many redirects
    }

    /** [block] on a helper thread, given up after [ms] (a DNS look-up has no timeout of its own). */
    private fun <T> within(ms: Long, block: () -> T): T {
        val f = pool.submit(java.util.concurrent.Callable { block() })
        try {
            return f.get(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.ExecutionException) {
            throw (e.cause as? Exception) ?: e
        } finally {
            f.cancel(true)
        }
    }

    /** Where the address sends the player on (a 3xx Location), or null when it answers itself. */
    fun redirectOf(url: String, timeoutMs: Int = HOP_TIMEOUT_MS): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.requestMethod = "GET"
            c.setRequestProperty("Range", "bytes=0-0")
            val code = c.responseCode
            return if (code in 300..399) c.getHeaderField("Location") else null
        } finally {
            c.disconnect()
        }
    }

    /**
     * Right before a guest's link goes to the TV: still the same, public address (no new redirect, no name that
     * now points home). False when anything changed or can't be checked in time.
     */
    fun stillPublic(url: String): Boolean = check(url).let { it.problem == null && it.url == url.trim() }
}
