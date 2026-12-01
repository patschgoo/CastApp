package io.github.patschgoo.castapp.stream

import io.github.patschgoo.castapp.support.LiveStats
import java.io.OutputStream
import java.net.Socket
import java.net.SocketException
import java.util.Collections

/**
 * Serves the live screen stream to the Cast receiver.
 *
 *  - /<token>/stream.mp4       progressive fragmented MP4 (lowest latency)
 *  - /<token>/hls/live.m3u8    HLS playlist (compatibility mode)
 *  - /<token>/hls/master.m3u8  the same as a master playlist that names the codecs (HEVC)
 *  - /<token>/hls/init.mp4, /<token>/hls/segN.m4s
 *  - /<token>/audio.aac         sound only, as a live ADTS/AAC stream (speakers)
 *  - /<token>/live.ts           MPEG transport stream for DLNA TVs
 */
class StreamServer(private val hub: StreamHub, preferredPort: Int) : TokenHttpServer(preferredPort, "stream-http") {

    @Volatile private var hls: HlsSegmenter? = null
    private val liveClients = Collections.synchronizedSet(HashSet<LiveClientQueue>())

    val mp4Path: String get() = "/$token/stream.mp4"
    val hlsPath: String get() = "/$token/hls/live.m3u8"
    val hlsMasterPath: String get() = "/$token/hls/master.m3u8"
    val audioPath: String get() = "/$token/audio.aac"
    val tsPath: String get() = "/$token/live.ts"

    val activeStreamClients: Int get() = liveClients.size

    private class Mp4Connection(val host: String, val seq: Long) {
        @Volatile var sentUs = 0L
    }
    private val mp4Seq = java.util.concurrent.atomic.AtomicLong()
    private val mp4Connections = Collections.synchronizedSet(HashSet<Mp4Connection>())

    /**
     * How much media the newest MP4 stream to [host] has sent so far (microseconds of its output timeline),
     * or -1 when it has none open. The TV's play position on the same timeline tells how far behind
     * the phone its picture is. The newest, because Google's player asks again after it ran dry (each
     * request starts a fresh timeline at 0) and may keep the old connection open for a while.
     */
    fun mp4SentUs(host: String): Long = synchronized(mp4Connections) {
        mp4Connections.filter { it.host == host }.maxByOrNull { it.seq }?.sentUs ?: -1L
    }

    /** Peak video bitrate announced in the HLS master playlist. */
    @Volatile var bandwidthHint: Int = 8_000_000

    /** Starts the HLS segmenter (idempotent) and returns it. */
    fun enableHls(): HlsSegmenter {
        hls?.let { return it }
        val segmenter = HlsSegmenter(hub)
        hls = segmenter
        hub.subscribe(segmenter)
        return segmenter
    }

    /** Ends every stream connection (the TV reloads and gets the new format). */
    fun restartStreams() {
        hls?.let { hub.unsubscribe(it) }
        hls = null
        synchronized(liveClients) { liveClients.forEach { it.close() } }
    }

    override fun stop() {
        hls?.let { hub.unsubscribe(it) }
        hls = null
        synchronized(liveClients) { liveClients.forEach { it.close() } }
        super.stop()
    }

    override fun handle(request: Request, subPath: String, socket: Socket, out: OutputStream) {
        val head = request.isHead
        when {
            subPath == "stream.mp4" -> serveLiveMp4(socket, out, head)
            subPath == "audio.aac" -> serveLiveAudio(socket, out, head)
            subPath == "live.ts" -> serveLiveTs(socket, out, head)
            subPath == "hls/live.m3u8" -> {
                val segmenter = hls ?: return notFound(out)
                serveBytes(out, segmenter.playlist().toByteArray(), "application/vnd.apple.mpegurl", head)
            }
            subPath == "hls/master.m3u8" -> {
                if (hls == null) return notFound(out)
                val video = hub.videoConfig ?: return notFound(out)
                val text = HlsSegmenter.masterPlaylist(video, hub.publishedAudioRate != null, bandwidthHint)
                serveBytes(out, text.toByteArray(), "application/vnd.apple.mpegurl", head)
            }
            subPath == "hls/init.mp4" -> {
                val init = hub.currentInitSegment() ?: return notFound(out)
                serveBytes(out, init, "video/mp4", head)
            }
            subPath.startsWith("hls/seg") && subPath.endsWith(".m4s") -> {
                val index = subPath.removePrefix("hls/seg").removeSuffix(".m4s").toLongOrNull()
                val data = index?.let { hls?.segment(it) } ?: return notFound(out)
                serveBytes(out, data, "video/mp4", head)
                if (!head) LiveStats.sent(data.size)
            }
            else -> notFound(out)
        }
    }

    private fun serveLiveAudio(socket: Socket, out: OutputStream, head: Boolean) {
        val config = hub.awaitAudioConfig(10_000)
        if (config == null) {
            writeHead(out, 503, "Service Unavailable", "text/plain", 0)
            return
        }
        writeHead(out, 200, "OK", "audio/aac", -1)
        out.flush()
        if (head) return
        val queue = LiveClientQueue(hub, maxLagUs = 3_000_000, audioOnly = true)
        liveClients.add(queue)
        hub.subscribe(queue)
        try {
            socket.soTimeout = 0
            while (running && !queue.isClosed) {
                val item = queue.take(1000) ?: continue
                val frame = Adts.frame(config, item.sample.data)
                out.write(frame)
                out.flush()
                LiveStats.sent(frame.size)
            }
        } catch (_: SocketException) {
        } finally {
            hub.unsubscribe(queue)
            queue.close()
            liveClients.remove(queue)
        }
    }

    private fun serveLiveTs(socket: Socket, out: OutputStream, head: Boolean) {
        if (hub.awaitInitSegment(10_000) == null) {
            writeHead(out, 503, "Service Unavailable", "text/plain", 0)
            return
        }
        if (hub.videoConfig?.codec == VideoCodec.HEVC) {
            // The transport stream for DLNA TVs is H.264 only.
            writeHead(out, 415, "Unsupported Media Type", "text/plain", 0)
            return
        }
        writeHead(out, 200, "OK", "video/mp2t", -1, MediaServer.dlnaHeaders("video/mp2t", seekable = false))
        out.flush()
        if (head) return
        val muxer = TsMuxer(hub.videoConfig, if (hub.publishedAudioRate != null) hub.audioConfig else null)
        val queue = LiveClientQueue(hub, maxLagUs = 2_000_000)
        liveClients.add(queue)
        hub.subscribe(queue)
        try {
            socket.soTimeout = 0
            while (running && !queue.isClosed) {
                val item = queue.take(1000) ?: continue
                val bytes = muxer.mux(item.sample) ?: continue
                out.write(bytes)
                out.flush()
                LiveStats.sent(bytes.size)
            }
        } catch (_: SocketException) {
        } finally {
            hub.unsubscribe(queue)
            queue.close()
            liveClients.remove(queue)
        }
    }

    private fun serveLiveMp4(socket: Socket, out: OutputStream, head: Boolean) {
        val init = hub.awaitInitSegment(10_000)
        if (init == null) {
            writeHead(out, 503, "Service Unavailable", "text/plain", 0)
            return
        }
        writeHead(out, 200, "OK", "video/mp4", -1)
        if (head) {
            out.flush()
            return
        }
        out.write(init)
        out.flush()

        val queue = LiveClientQueue(hub)
        val serializer = Mp4FragmentSerializer(hub.publishedAudioRate)
        val connection = Mp4Connection(socket.inetAddress?.hostAddress ?: "", mp4Seq.incrementAndGet())
        mp4Connections.add(connection)
        liveClients.add(queue)
        hub.subscribe(queue)
        try {
            socket.soTimeout = 0
            limitSendBuffer(socket)
            while (running && !queue.isClosed) {
                val item = queue.take(1000) ?: continue
                val bytes = serializer.serialize(item.sample, item.discontinuity) ?: continue
                out.write(bytes)
                out.flush()
                LiveStats.sent(bytes.size)
                connection.sentUs = serializer.sentUs
            }
        } catch (_: SocketException) {
        } finally {
            hub.unsubscribe(queue)
            queue.close()
            liveClients.remove(queue)
            mp4Connections.remove(connection)
        }
    }

    /**
     * Android lets a socket's send buffer grow to several megabytes, which at mirroring bitrates is
     * seconds of picture the TV gets late and the drop-and-catch-up in [LiveClientQueue] never sees.
     * A small buffer keeps that backlog in the queue, where it is dropped once it passes its limit.
     * Only for the MP4 stream: DLNA TVs and speakers read in bursts and keep their bigger buffers.
     */
    private fun limitSendBuffer(socket: Socket) {
        try {
            socket.sendBufferSize = LIVE_SEND_BUFFER_BYTES
        } catch (_: Exception) {
        }
    }

    companion object {
        /** About 0.2 s at 8 Mbit/s (the kernel doubles it for its own bookkeeping). */
        const val LIVE_SEND_BUFFER_BYTES = 128 * 1024
    }
}
