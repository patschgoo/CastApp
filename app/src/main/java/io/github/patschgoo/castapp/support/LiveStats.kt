package io.github.patschgoo.castapp.support

import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Live numbers of the running mirroring session for the Connection panel: what the phone sends, how far
 * behind the TV is, what had to be skipped. The session calls [tick] once a second; the panel reads
 * [current] and [history] and [report] makes the text to copy. Nothing leaves the phone by itself.
 */
object LiveStats {
    /** One second of the session. [lagS]: null when the TV didn't say where it is. */
    data class Second(
        val atS: Int,
        val sentKbps: Int,
        val fps: Int,
        val backlogMs: Int,
        val drops: Int,
        val lagS: Double?,
        val targetKbps: Int,
        /** The phone's Wi-Fi signal this second (dBm), null when Android didn't give a reading. */
        val wifiDbm: Int? = null,
        /** Lower delay Auto had lowered the data this second. */
        val autoLowered: Boolean = false,
    )

    data class Snapshot(
        val running: Boolean,
        val player: String,
        /** The player's name for the screen: a string resource and its argument (0 = not known yet). */
        val playerRes: Int,
        val playerArg: String,
        val video: String,
        val seconds: Int,
        val last: Second?,
        val lagS: Double?,
        val lagAgeS: Int?,
        val drops: Int,
        val catchUps: Int,
        val restarts: Int,
        /** Lower delay Auto has lowered the data right now; [autoLows]: how often it did. */
        val autoLow: Boolean = false,
        val autoLows: Int = 0,
        val stalls: Int = 0,
    )

    private const val KEEP_SECONDS = 120
    private const val LAG_FRESH_MS = 15_000L

    private val bytes = AtomicLong()
    private val frames = AtomicInteger()
    private val drops = AtomicInteger()
    private val dropsTotal = AtomicInteger()
    private val maxBacklogUs = AtomicLong()
    private val catchUps = AtomicInteger()
    private val restarts = AtomicInteger()
    private val autoLows = AtomicInteger()
    private val stalls = AtomicInteger()
    @Volatile private var autoLow = false
    @Volatile private var lagS: Double? = null
    @Volatile private var lagAtMs = 0L
    @Volatile private var startMs = 0L
    @Volatile private var running = false
    @Volatile private var player = ""
    @Volatile private var playerRes = 0
    @Volatile private var playerArg = ""
    @Volatile private var video = ""
    private val history = ArrayDeque<Second>()

    private var run = 0

    /** Starts a new count; returns its number for [end]. */
    @Synchronized
    fun begin(nowMs: Long = System.currentTimeMillis()): Int {
        bytes.set(0); frames.set(0); drops.set(0); dropsTotal.set(0); maxBacklogUs.set(0)
        catchUps.set(0); restarts.set(0); autoLows.set(0); stalls.set(0); autoLow = false
        lagS = null; lagAtMs = 0; startMs = nowMs; running = true
        player = ""; playerRes = 0; playerArg = ""; video = ""
        history.clear()
        return ++run
    }

    /** Ends count [which]; an older cast's late teardown leaves a newer count running. */
    @Synchronized
    fun end(which: Int = run) { if (which == run) running = false }

    /** [english] goes into the copied report, [res] (with [arg]) is shown on the screen. */
    fun player(english: String, res: Int, arg: String = "") {
        player = english; playerRes = res; playerArg = arg
    }
    fun video(description: String) { video = description }
    fun sent(count: Int) { if (running) bytes.addAndGet(count.toLong()) }
    fun frame() { if (running) frames.incrementAndGet() }
    fun dropped() { if (running) { drops.incrementAndGet(); dropsTotal.incrementAndGet() } }
    fun backlog(us: Long) { if (running) maxBacklogUs.accumulateAndGet(us) { a, b -> maxOf(a, b) } }
    fun lag(seconds: Double, nowMs: Long = System.currentTimeMillis()) { lagS = seconds; lagAtMs = nowMs }
    fun catchUp() { catchUps.incrementAndGet() }
    fun restart() { restarts.incrementAndGet() }
    /** The TV paused to buffer while it was playing. */
    fun stall() { if (running) stalls.incrementAndGet() }
    fun autoLow(low: Boolean) { if (low && !autoLow) autoLows.incrementAndGet(); autoLow = low }

    /** Closes one second; [targetKbps]: the bitrate the encoder is set to, [wifiDbm]: the phone's Wi-Fi signal. */
    @Synchronized
    fun tick(targetKbps: Int, nowMs: Long = System.currentTimeMillis(), wifiDbm: Int? = null) {
        if (!running) return
        val lag = lagS?.takeIf { nowMs - lagAtMs <= LAG_FRESH_MS }
        history.addLast(
            Second(
                atS = ((nowMs - startMs) / 1000).toInt(),
                sentKbps = (bytes.getAndSet(0) * 8 / 1000).toInt(),
                fps = frames.getAndSet(0),
                backlogMs = (maxBacklogUs.getAndSet(0) / 1000).toInt(),
                drops = drops.getAndSet(0),
                lagS = lag,
                targetKbps = targetKbps,
                wifiDbm = wifiDbm,
                autoLowered = autoLow,
            ),
        )
        while (history.size > KEEP_SECONDS) history.removeFirst()
    }

    @Synchronized
    fun history(): List<Second> = history.toList()

    @Synchronized
    fun current(nowMs: Long = System.currentTimeMillis()): Snapshot = Snapshot(
        running = running,
        player = player,
        playerRes = playerRes,
        playerArg = playerArg,
        video = video,
        seconds = if (startMs == 0L) 0 else ((nowMs - startMs) / 1000).toInt(),
        last = history.lastOrNull(),
        lagS = lagS,
        lagAgeS = if (lagS == null) null else ((nowMs - lagAtMs) / 1000).toInt(),
        drops = dropsTotal.get(),
        catchUps = catchUps.get(),
        restarts = restarts.get(),
        autoLow = autoLow,
        autoLows = autoLows.get(),
        stalls = stalls.get(),
    )

    /**
     * The text to paste into a chat: a header ([header] lines: app, phone, TV, settings, Wi-Fi), the
     * totals, then one line per second (newest last) and the cast diary's last lines. English, like the debug log.
     */
    fun report(header: List<String>, diary: List<String>, nowMs: Long = System.currentTimeMillis()): String {
        val s = current(nowMs)
        val rows = history()
        return buildString {
            append("CastApp connection test\n")
            header.forEach { append(it).append('\n') }
            append("Player: ").append(s.player.ifEmpty { "?" }).append('\n')
            if (s.video.isNotEmpty()) append("Video: ").append(s.video).append('\n')
            append("Running for ").append(s.seconds).append(" s")
            append(", skipped to catch up ").append(s.drops).append("x")
            append(", TV sped up ").append(s.catchUps).append("x")
            append(", player started fresh ").append(s.restarts).append("x")
            append(", TV stalled ").append(s.stalls).append("x")
            append(", Auto lowered ").append(s.autoLows).append("x").append(if (s.autoLow) " (lowered now)" else "").append('\n')
            append("TV behind phone: ").append(s.lagS?.let { "%.1f s".format(Locale.US, it) } ?: "not reported by this TV").append('\n')
            if (rows.isNotEmpty()) {
                append("Averages (last ").append(rows.size).append(" s): sent ")
                append(rows.map { it.sentKbps }.average().toInt()).append(" kbit/s, ")
                append("%.1f".format(Locale.US, rows.map { it.fps }.average())).append(" fps, ")
                append("worst phone backlog ").append(rows.maxOf { it.backlogMs }).append(" ms\n")
                append("\nsec  sent kbit/s  target  fps  backlog ms  skips  TV behind  Wi-Fi dBm  Auto lowered\n")
                for (r in rows) {
                    append(String.format(Locale.US, "%4d  %11d  %6d  %3d  %10d  %5d  %9s  %9s  %s\n",
                        r.atS, r.sentKbps, r.targetKbps, r.fps, r.backlogMs, r.drops,
                        r.lagS?.let { "%.1f s".format(Locale.US, it) } ?: "-",
                        r.wifiDbm?.toString() ?: "-", if (r.autoLowered) "yes" else "no"))
                }
            }
            if (diary.isNotEmpty()) {
                append("\nCast diary (last lines):\n")
                diary.takeLast(20).forEach { append(maskAddresses(it)).append('\n') }
            }
        }
    }

    private val IPV4 = Regex("""\b(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})\b""")

    /** Home addresses in the diary become x.x.x.42: enough to tell devices apart, nothing more for a chat. */
    private val IPV6 = Regex("""(?<![\w:.])(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}(?:%\w+)?(?![\w:])""")

    /**
     * Home addresses in the diary become x.x.x.42 (IPv6: x:…:42): enough to tell devices apart, nothing more for a
     * chat. An IPv6 address needs "::" or at least five colons, so clock times (12:30:45) stay as they are.
     */
    fun maskAddresses(line: String): String = IPV6.replace(IPV4.replace(line) { "x.x.x.${it.groupValues[4]}" }) { m ->
        val text = m.value.substringBefore('%')
        if (!text.contains("::") && text.count { it == ':' } < 5) m.value
        else "x:…:" + text.substringAfterLast(':').ifEmpty { "0" }
    }
}
