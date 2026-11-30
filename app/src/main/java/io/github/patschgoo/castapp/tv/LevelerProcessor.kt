package io.github.patschgoo.castapp.tv

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import io.github.patschgoo.castapp.capture.Leveler
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * CastApp TV's even loudness: [Leveler] inside the player, for decoded 16-bit sound (Dolby passed on
 * over HDMI is left alone). [enabled] follows what the phone sent with each video (`castapp:level`).
 */
@OptIn(UnstableApi::class)
class LevelerProcessor : BaseAudioProcessor() {
    @Volatile var enabled = false
    private var leveler: Leveler? = null
    private var channels = 2
    private var samples = ShortArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Other sample formats pass by untouched (the processor is inactive then).
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) return AudioProcessor.AudioFormat.NOT_SET
        channels = inputAudioFormat.channelCount
        leveler = Leveler(inputAudioFormat.sampleRate, channels)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val l = leveler
        if (!enabled || l == null) {
            out.put(inputBuffer)
        } else {
            val count = size / 2
            if (samples.size < count) samples = ShortArray(count)
            inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(samples, 0, count)
            inputBuffer.position(inputBuffer.position() + count * 2)
            l.process(samples, 0, count - count % channels)
            out.order(ByteOrder.nativeOrder()).asShortBuffer().put(samples, 0, count)
            out.position(out.position() + count * 2)
            // An odd byte at the end (never in practice) passes as it is.
            while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        }
        out.flip()
    }

    override fun onReset() {
        leveler = null
        samples = ShortArray(0)
    }
}
