package io.github.patschgoo.castapp.capture

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Even loudness (Settings → Sound): a slow automatic volume for 16-bit sound, so a quiet episode and a
 * loud one, or whispers and explosions, end up closer together. It listens over a few seconds, aims
 * the sound at a steady level, changes the volume by at most a few dB a second (no pumping) and never
 * lifts silence. A limiter keeps peaks from clipping.
 *
 * Interleaved samples of [channels] channels at [sampleRate]; one instance per stream (it remembers).
 */
class Leveler(private val sampleRate: Int, private val channels: Int) {
    private var power = TARGET * TARGET
    private var gain = 1.0
    private val blockFrames = (sampleRate / 100).coerceAtLeast(1)

    /** The volume factor right now (for tests). */
    val currentGain: Double get() = gain

    /** Levels [count] samples of [data] from [offset], in place. */
    fun process(data: ShortArray, offset: Int, count: Int) {
        val frames = count / channels
        var f = 0
        while (f < frames) {
            val n = minOf(blockFrames, frames - f)
            val start = offset + f * channels
            val end = start + n * channels
            var sum = 0.0
            for (i in start until end) {
                val x = data[i] / 32768.0
                sum += x * x
            }
            val ms = sum / (n * channels)
            val seconds = n.toDouble() / sampleRate
            // Silence (or near it) doesn't count: the volume holds instead of creeping up.
            if (ms > SILENCE * SILENCE) power += (ms - power) * (seconds / WINDOW_S).coerceAtMost(1.0)
            val wanted = (TARGET / sqrt(power.coerceAtLeast(1e-9))).coerceIn(MIN_GAIN, MAX_GAIN)
            val maxStep = 10.0.pow(MAX_DB_PER_S * seconds / 20)
            val from = gain
            val to = wanted.coerceIn(from / maxStep, from * maxStep)
            for (k in 0 until n) {
                val g = from + (to - from) * (k + 1) / n
                for (c in 0 until channels) {
                    val i = start + k * channels + c
                    data[i] = limit(data[i] * g).toInt().toShort()
                }
            }
            gain = to
            f += n
        }
    }

    /** Soft above the knee, never past full scale. */
    private fun limit(x: Double): Double {
        val a = abs(x)
        if (a <= KNEE) return x
        val over = (a - KNEE) / (FULL - KNEE)
        val soft = KNEE + (FULL - KNEE) * (over / (1 + over))
        return if (x < 0) -soft else soft
    }

    companion object {
        /** About -20 dBFS: dialogue sits comfortably, with room for peaks. */
        private const val TARGET = 0.1
        private const val SILENCE = 0.003
        private const val WINDOW_S = 3.0
        private const val MIN_GAIN = 0.25
        private const val MAX_GAIN = 4.0
        private const val MAX_DB_PER_S = 6.0
        private const val FULL = 32767.0
        private const val KNEE = 0.8 * 32767.0
    }
}
