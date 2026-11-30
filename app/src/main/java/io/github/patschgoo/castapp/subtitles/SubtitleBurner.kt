package io.github.patschgoo.castapp.subtitles

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.util.Log
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.CueDecoder
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import io.github.patschgoo.castapp.capture.GlScaler
import io.github.patschgoo.castapp.stream.MediaSource
import java.io.EOFException

/**
 * Burns one subtitle track into a converted video (Chromecasts: styled ASS/SSA keeps its look, picture
 * subtitles become visible at all). A reader runs ahead of the picture through the file (or reads a
 * subtitle file at once) into a [BurnTimeline]; for each picture the converter draws, [frameAt] paints
 * the subtitles of that moment with Media3's subtitle view onto a transparent picture of the video's
 * size, which [GlScaler] lays over the frame.
 *
 * [offsetUs]: the user's timing correction (positive = later).
 */
@OptIn(UnstableApi::class)
class SubtitleBurner(
    private val context: Context,
    private val style: SubtitleStyle,
    private val offsetUs: Long,
    private val feed: Feed,
) : GlScaler.Overlay {
    /** Fills the timeline from [fromUs] on (subtitle times) until it's done or [stopped]. */
    fun interface Feed {
        fun read(timeline: BurnTimeline<Cue>, fromUs: Long, stopped: () -> Boolean)
    }

    val timeline = BurnTimeline<Cue>()
    @Volatile private var stopped = false
    private var thread: Thread? = null

    fun start(fromUs: Long) {
        thread = Thread({
            try {
                feed.read(timeline, (fromUs - offsetUs).coerceAtLeast(0), { stopped })
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                Log.w(TAG, "Reading the subtitles to burn in failed", e)
            } finally {
                timeline.finish()
            }
        }, "burn-subtitles").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        stopped = true
        thread?.interrupt()
    }

    /** Before the picture at [timeUs] is drawn: waits (a while) until the subtitles of that moment were read. */
    fun awaitFor(timeUs: Long) {
        if (!timeline.awaitReadTo(timeUs - offsetUs + LEAD_US, WAIT_MS)) Log.i(TAG, "Subtitles not read up to ${timeUs / 1000} ms yet")
    }

    // ---- painting (on the GL thread) ----

    private var view: SubtitleView? = null
    private var bitmap: Bitmap? = null
    private var shownKey = -1L
    private var version = 0L

    override fun frameAt(timeUs: Long, width: Int, height: Int): GlScaler.Overlay.Frame? {
        if (width <= 0 || height <= 0) return null
        val (key, cues) = timeline.at(timeUs - offsetUs)
        if (key == 0L) {
            shownKey = 0
            return null
        }
        var bmp = bitmap
        if (bmp == null || bmp.width != width || bmp.height != height) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap = bmp
            shownKey = -1
        }
        if (key != shownKey) {
            paint(bmp, cues)
            shownKey = key
            version++
        }
        return GlScaler.Overlay.Frame(bmp, version)
    }

    override fun release() {
        bitmap?.recycle()
        bitmap = null
        view = null
    }

    private fun paint(bmp: Bitmap, cues: List<Cue>) {
        val v = view ?: SubtitleView(context).also {
            applyStyle(it)
            view = it
        }
        v.setCues(cues)
        v.measure(View.MeasureSpec.makeMeasureSpec(bmp.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(bmp.height, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, bmp.width, bmp.height)
        bmp.eraseColor(Color.TRANSPARENT)
        v.draw(Canvas(bmp))
    }

    /** The phone's subtitle look, as CastApp TV applies it; styled lines keep their own colours and places. */
    private fun applyStyle(v: SubtitleView) {
        val edge = if (style.background == SubtitleBackground.SHADOW) CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW else CaptionStyleCompat.EDGE_TYPE_OUTLINE
        val typeface = when (style.font) {
            SubtitleFont.SANS -> null
            SubtitleFont.SERIF -> Typeface.SERIF
            SubtitleFont.MONO -> Typeface.MONOSPACE
            SubtitleFont.CASUAL -> Typeface.create("casual", Typeface.NORMAL)
        }
        v.setStyle(CaptionStyleCompat(style.foregroundArgb, style.backgroundArgb, Color.TRANSPARENT, edge, Color.BLACK, typeface))
        v.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * style.size.scale)
        v.setBottomPaddingFraction(style.position.lift)
        v.setApplyEmbeddedStyles(true)
        v.setApplyEmbeddedFontSizes(true)
    }

    companion object {
        private const val TAG = "SubtitleBurner"

        /** The reader stays this far ahead of the picture. */
        private const val LEAD_US = 500_000L

        /** At most this long per picture for the reader (it reads far faster than the phone converts). */
        private const val WAIT_MS = 10_000L

        /** Track [ordinal] (its place among the file's subtitle tracks) inside the video file. */
        fun track(source: MediaSource, ordinal: Int) = Feed { timeline, fromUs, stopped -> readTrack(source, ordinal, timeline, fromUs, stopped) }

        /** A subtitle file (ASS/SSA) next to the video, read at once. */
        fun file(bytes: ByteArray) = Feed { timeline, _, _ ->
            val format = Format.Builder().setSampleMimeType(MimeTypes.TEXT_SSA).build()
            DefaultSubtitleParserFactory().create(format).parse(bytes, SubtitleParser.OutputOptions.allCues()) { c ->
                timeline.add(c.startTimeUs, if (c.durationUs == C.TIME_UNSET) -1 else c.durationUs, c.cues)
            }
        }

        private fun extractors(): Array<Extractor> = DefaultExtractorsFactory()
            .setTextTrackTranscodingEnabled(true)
            .setSubtitleParserFactory(DefaultSubtitleParserFactory())
            .createExtractors()

        /**
         * Reads the file with Media3's extractors (they turn every kind of subtitle, pictures too, into
         * cues), from the key place before [fromUs] where the file has an index. The times of the other
         * tracks' samples tell how far it got.
         */
        private fun readTrack(source: MediaSource, ordinal: Int, timeline: BurnTimeline<Cue>, fromUs: Long, stopped: () -> Boolean) {
            var textSeen = 0
            val decoder = CueDecoder()
            var pendingSeek = -1L
            var seekDone = fromUs <= 0
            val output = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = when {
                    type == C.TRACK_TYPE_TEXT && textSeen++ == ordinal -> EmbeddedSubtitles.Collector { timeUs, bytes ->
                        val c = try { decoder.decode(timeUs, bytes, 0, bytes.size) } catch (_: Exception) { null } ?: return@Collector
                        timeline.add(c.startTimeUs, if (c.durationUs == C.TIME_UNSET) -1 else c.durationUs, c.cues)
                    }
                    type == C.TRACK_TYPE_TEXT -> DiscardingTrackOutput()
                    else -> object : TrackOutput by DiscardingTrackOutput() {
                        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
                            timeline.readTo(timeUs)
                        }
                    }
                }

                override fun endTracks() {}

                override fun seekMap(seekMap: SeekMap) {
                    if (!seekDone && seekMap.isSeekable) pendingSeek = seekMap.getSeekPoints(fromUs).first.position
                    seekDone = true
                }
            }
            val length = source.length
            var position = 0L
            var extractor: Extractor? = null
            val holder = PositionHolder()
            var reopen = 0
            try {
                while (!stopped()) {
                    val stream = source.open(position)
                    try {
                        val input = DefaultExtractorInput(EmbeddedSubtitles.StreamReader(stream), position, if (length > 0) length else C.LENGTH_UNSET.toLong())
                        val ex = extractor ?: (EmbeddedSubtitles.sniff(input, extractors()) ?: return).also {
                            it.init(output)
                            extractor = it
                        }
                        var result = Extractor.RESULT_CONTINUE
                        var jumped = false
                        while (result == Extractor.RESULT_CONTINUE && !stopped()) {
                            result = ex.read(input, holder)
                            if (pendingSeek >= 0) {
                                // To the place the index names for the start: read on from there.
                                position = pendingSeek
                                pendingSeek = -1
                                ex.seek(position, fromUs)
                                jumped = true
                                break
                            }
                        }
                        if (jumped) continue
                        if (result != Extractor.RESULT_SEEK || ++reopen > MAX_REOPEN) return
                        position = holder.position
                    } finally {
                        try { stream.close() } catch (_: Exception) {}
                    }
                }
            } catch (_: EOFException) {
            } finally {
                extractor?.release()
            }
        }

        private const val MAX_REOPEN = 100_000
    }
}
