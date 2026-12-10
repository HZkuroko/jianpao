package app.jianpao.track

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A short tick, generated once and reused. No audio file is packaged. */
object ClickSynth {
    const val SAMPLE_RATE = 22050
    private const val DURATION_MS = 50

    val pcm: ShortArray by lazy { synthesize() }

    private fun synthesize(): ShortArray {
        val count = SAMPLE_RATE * DURATION_MS / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val body = exp(-t * 90.0)
            val attack = exp(-t * 420.0)
            val wave = sin(2.0 * PI * 1046.5 * t) * 0.78 + sin(2.0 * PI * 1568.0 * t) * 0.22
            val sample = (wave * body + sin(2.0 * PI * 2093.0 * t) * attack * 0.22) * Short.MAX_VALUE
            out[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
