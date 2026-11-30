package io.github.patschgoo.castapp.capture

import io.github.patschgoo.castapp.stream.MediaSource
import java.io.InputStream

/** One chapter of a video file: from [startMs] to [endMs] (-1 = until the next one), named [title]. */
data class Chapter(val startMs: Long, val endMs: Long, val title: String)

/**
 * The chapters of a Matroska file (MKV/WebM): the first edition's chapter atoms with their first name.
 * Reads only the start of the file and, where the index (SeekHead) says they're further in, the
 * chapters element itself; never the whole file. Media3 and Android's MediaExtractor don't hand these out.
 */
object MkvChapters {
    private const val EBML = 0x1A45DFA3L
    private const val SEGMENT = 0x18538067L
    private const val SEEK_HEAD = 0x114D9B74L
    private const val SEEK = 0x4DBBL
    private const val SEEK_ID = 0x53ABL
    private const val SEEK_POSITION = 0x53ACL
    private const val CHAPTERS = 0x1043A770L
    private const val EDITION = 0x45B9L
    private const val ATOM = 0xB6L
    private const val TIME_START = 0x91L
    private const val TIME_END = 0x92L
    private const val HIDDEN = 0x98L
    private const val DISPLAY = 0x80L
    private const val STRING = 0x85L
    private const val CLUSTER = 0x1F43B675L

    private const val HEAD_BYTES = 512 * 1024
    private const val MAX_CHAPTERS_BYTES = 1024 * 1024

    fun read(source: MediaSource): List<Chapter> {
        val head = source.open(0).use { readUpTo(it, HEAD_BYTES) }
        val r = Reader(head)
        if (r.id() != EBML) return emptyList()
        r.skip(r.size())
        if (r.id() != SEGMENT) return emptyList()
        r.size()
        val segmentData = r.pos.toLong()
        var chaptersAt = -1L
        while (r.left() > 0) {
            val id = r.id()
            val size = r.size()
            if (id < 0 || size < 0) break
            when (id) {
                CHAPTERS -> return if (r.left() >= size) chapters(Reader(head, r.pos, r.pos + size.toInt())) else fetch(source, segmentData, r.pos.toLong() - segmentData - headerLength(id, size))
                SEEK_HEAD -> if (r.left() >= size) seekTo(Reader(head, r.pos, r.pos + size.toInt()), CHAPTERS)?.let { chaptersAt = it }
                CLUSTER -> break
            }
            if (r.left() < size) break
            r.skip(size)
        }
        return if (chaptersAt >= 0) fetch(source, segmentData, chaptersAt) else emptyList()
    }

    /** Parses a whole Chapters element's content. */
    internal fun chapters(r: Reader): List<Chapter> {
        while (r.left() > 0) {
            val id = r.id()
            val size = r.size()
            if (id < 0 || size < 0 || size > r.left()) return emptyList()
            if (id == EDITION) {
                val out = ArrayList<Chapter>()
                val e = Reader(r.data, r.pos, r.pos + size.toInt())
                while (e.left() > 0) {
                    val aid = e.id()
                    val asize = e.size()
                    if (aid < 0 || asize < 0 || asize > e.left()) break
                    if (aid == ATOM) atom(Reader(e.data, e.pos, e.pos + asize.toInt()))?.let { out += it }
                    e.skip(asize)
                }
                if (out.isNotEmpty()) return out.sortedBy { it.startMs }
            }
            r.skip(size)
        }
        return emptyList()
    }

    private fun atom(r: Reader): Chapter? {
        var start = -1L
        var end = -1L
        var hidden = false
        var title = ""
        while (r.left() > 0) {
            val id = r.id()
            val size = r.size()
            if (id < 0 || size < 0 || size > r.left()) break
            when (id) {
                TIME_START -> start = r.uint(size.toInt()) / 1_000_000
                TIME_END -> end = r.uint(size.toInt()) / 1_000_000
                HIDDEN -> hidden = r.uint(size.toInt()) != 0L
                DISPLAY -> if (title.isEmpty()) {
                    val d = Reader(r.data, r.pos, r.pos + size.toInt())
                    while (d.left() > 0) {
                        val did = d.id()
                        val dsize = d.size()
                        if (did < 0 || dsize < 0 || dsize > d.left()) break
                        if (did == STRING && title.isEmpty()) title = String(d.data, d.pos, dsize.toInt(), Charsets.UTF_8).trim()
                        d.skip(dsize)
                    }
                }
            }
            if (id != TIME_START && id != TIME_END && id != HIDDEN) r.skip(size)
        }
        return if (start < 0 || hidden) null else Chapter(start, end, title)
    }

    /** The position (from the segment's data) the SeekHead gives for [target], or null. */
    private fun seekTo(r: Reader, target: Long): Long? {
        while (r.left() > 0) {
            val id = r.id()
            val size = r.size()
            if (id < 0 || size < 0 || size > r.left()) return null
            if (id == SEEK) {
                val s = Reader(r.data, r.pos, r.pos + size.toInt())
                var seekId = -1L
                var position = -1L
                while (s.left() > 0) {
                    val sid = s.id()
                    val ssize = s.size()
                    if (sid < 0 || ssize < 0 || ssize > s.left()) break
                    when (sid) {
                        SEEK_ID -> seekId = s.uint(ssize.toInt())
                        SEEK_POSITION -> position = s.uint(ssize.toInt())
                        else -> s.skip(ssize)
                    }
                }
                if (seekId == target && position >= 0) return position
            }
            r.skip(size)
        }
        return null
    }

    private fun fetch(source: MediaSource, segmentData: Long, at: Long): List<Chapter> {
        val bytes = source.open(segmentData + at).use { readUpTo(it, MAX_CHAPTERS_BYTES) }
        val r = Reader(bytes)
        if (r.id() != CHAPTERS) return emptyList()
        val size = r.size()
        if (size < 0 || size > r.left()) return emptyList()
        return chapters(Reader(bytes, r.pos, r.pos + size.toInt()))
    }

    private fun headerLength(id: Long, size: Long): Int = idLength(id) + sizeLength(size)
    private fun idLength(id: Long): Int = when { id <= 0xFF -> 1; id <= 0xFFFF -> 2; id <= 0xFFFFFF -> 3; else -> 4 }
    private fun sizeLength(size: Long): Int { var n = 1; while (n < 8 && size >= (1L shl (7 * n)) - 1) n++; return n }

    private fun readUpTo(input: InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    internal class Reader(val data: ByteArray, var pos: Int = 0, private val end: Int = data.size) {
        fun left(): Int = end - pos

        /** An element ID with its length marker kept, -1 at the end or when broken. */
        fun id(): Long {
            if (left() < 1) return -1
            val first = data[pos].toInt() and 0xFF
            val len = Integer.numberOfLeadingZeros(first) - 23
            if (len !in 1..4 || left() < len) return -1
            var v = 0L
            for (i in 0 until len) v = (v shl 8) or (data[pos + i].toLong() and 0xFF)
            pos += len
            return v
        }

        /** An element size without its marker; -1 when unknown ("until the end") or broken. */
        fun size(): Long {
            if (left() < 1) return -1
            val first = data[pos].toInt() and 0xFF
            val len = Integer.numberOfLeadingZeros(first) - 23
            if (len !in 1..8 || left() < len) return -1
            var v = (first and (0xFF ushr len)).toLong()
            var allOnes = v == (0xFF ushr len).toLong()
            for (i in 1 until len) {
                val b = data[pos + i].toLong() and 0xFF
                if (b != 0xFFL) allOnes = false
                v = (v shl 8) or b
            }
            pos += len
            return if (allOnes) -1 else v
        }

        fun uint(size: Int): Long {
            var v = 0L
            for (i in 0 until size.coerceAtMost(8)) v = (v shl 8) or (data[pos + i].toLong() and 0xFF)
            pos += size
            return v
        }

        fun skip(size: Long) {
            pos = (pos + size.coerceAtMost(left().toLong()).toInt())
        }
    }
}
