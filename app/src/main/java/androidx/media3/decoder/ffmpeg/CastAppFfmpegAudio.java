package androidx.media3.decoder.ffmpeg;

import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * CastApp's door to FFmpeg's audio decoders (Jellyfin's build of Media3's FFmpeg extension): sound the phone can't
 * decode itself (AC-3 and E-AC-3 on phones without Dolby's decoder, DTS, TrueHD), frame by frame, to 16-bit PCM. It lives in this package because Media3's decoder class is
 * only visible here. Where the library can't load, {@link #supports} says no.
 */
@OptIn(markerClass = UnstableApi.class)
public final class CastAppFfmpegAudio implements AutoCloseable {
    private final FfmpegAudioDecoder decoder;

    /** Can FFmpeg decode this Android sound type ("audio/vnd.dts", "audio/true-hd" ...) on this device? */
    public static boolean supports(String mime) {
        try {
            return FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime);
        } catch (Throwable t) {
            return false;
        }
    }

    public CastAppFfmpegAudio(String mime, int channels, int sampleRate, List<byte[]> csd) throws FfmpegDecoderException {
        Format format = new Format.Builder()
                .setSampleMimeType(mime)
                .setChannelCount(channels)
                .setSampleRate(sampleRate)
                .setInitializationData(csd)
                .build();
        decoder = new FfmpegAudioDecoder(format, 16, 16, 64 * 1024, false);
    }

    public int channelCount() { return decoder.getChannelCount(); }

    public int sampleRate() { return decoder.getSampleRate(); }

    /** Feeds one frame; returns the PCM blocks ready now (interleaved 16-bit), with their times in {@code times}. */
    public List<byte[]> decode(byte[] frame, long timeUs, List<Long> times) throws FfmpegDecoderException {
        List<byte[]> out = new ArrayList<>();
        DecoderInputBuffer input = decoder.dequeueInputBuffer();
        int waited = 0;
        while (input == null && waited < 2000) {
            drain(out, times);
            try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return out; }
            waited++;
            input = decoder.dequeueInputBuffer();
        }
        if (input == null) return out;
        input.ensureSpaceForWrite(frame.length);
        input.data.put(frame);
        input.timeUs = timeUs;
        input.flip();
        decoder.queueInputBuffer(input);
        drain(out, times);
        return out;
    }

    /**
     * Ends the stream: the decoder works on its own thread, so the last frames' PCM may still be inside it. Queues
     * the end and returns what was left (with times), waiting at most about two seconds.
     */
    public List<byte[]> finish(List<Long> times) throws FfmpegDecoderException {
        List<byte[]> out = new ArrayList<>();
        DecoderInputBuffer input = decoder.dequeueInputBuffer();
        int waited = 0;
        while (input == null && waited < 2000) {
            drain(out, times);
            try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return out; }
            waited++;
            input = decoder.dequeueInputBuffer();
        }
        if (input == null) return out;
        input.setFlags(androidx.media3.common.C.BUFFER_FLAG_END_OF_STREAM);
        decoder.queueInputBuffer(input);
        waited = 0;
        while (!drain(out, times) && waited < 2000) {
            try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return out; }
            waited++;
        }
        return out;
    }

    /** Takes every ready block; true once the end of the stream came out. */
    private boolean drain(List<byte[]> out, List<Long> times) throws FfmpegDecoderException {
        boolean ended = false;
        SimpleDecoderOutputBuffer buffer;
        while ((buffer = decoder.dequeueOutputBuffer()) != null) {
            if (buffer.isEndOfStream()) ended = true;
            try {
                ByteBuffer data = buffer.data;
                if (!buffer.isEndOfStream() && data != null && data.remaining() > 0) {
                    byte[] pcm = new byte[data.remaining()];
                    data.duplicate().get(pcm);
                    out.add(pcm);
                    times.add(buffer.timeUs);
                }
            } finally {
                buffer.release();
            }
        }
        return ended;
    }

    @Override
    public void close() {
        decoder.release();
    }
}
