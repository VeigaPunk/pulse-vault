package com.ds4cc.pulsevault.synth

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Shared constants: at 120 BPM and 44.1 kHz a beat is exactly 22050 frames. */
const val SAMPLE_RATE = 44100
const val BEAT_FRAMES = SAMPLE_RATE / 2
const val BAR_FRAMES = BEAT_FRAMES * 4
const val SECTION_FRAMES = BAR_FRAMES * 4

fun midiHz(note: Int): Float = (440.0 * 2.0.pow((note - 69) / 12.0)).toFloat()

/** Per-sample multiplier that decays by 60 dB over [seconds]. */
fun decayCoef(seconds: Float): Float = exp(-6.9078 / (max(seconds, 0.0005f) * SAMPLE_RATE)).toFloat()

/** One-pole low-pass coefficient for [hz]. */
fun poleCoef(hz: Float): Float = 1f - exp(-2.0 * PI * min(hz, 18000f) / SAMPLE_RATE).toFloat()

/** Fast deterministic white noise in -1..1. */
class Noise(private var s: Int = 0x1F123BB5) {
    fun next(): Float {
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        return s * 4.656613e-10f
    }
}

enum class Wave { SINE, TRIANGLE, SAW, SQUARE, REED }

/** Band-limited single-cycle tables, one per octave of allowed harmonics. */
object Tables {
    const val SIZE = 2048
    const val MASK = SIZE - 1
    val sine = FloatArray(SIZE) { sin(2.0 * PI * it / SIZE).toFloat() }
    private val harmonics = intArrayOf(1, 2, 4, 8, 16, 32, 64)
    private val cache = arrayOfNulls<FloatArray>(Wave.entries.size * harmonics.size)

    fun forNote(wave: Wave, hz: Float): FloatArray {
        if (wave == Wave.SINE) return sine
        val allowed = 15000f / hz
        var m = harmonics.size - 1
        while (m > 0 && harmonics[m] > allowed) m--
        val key = wave.ordinal * harmonics.size + m
        synchronized(cache) {
            return cache[key] ?: build(wave, harmonics[m]).also { cache[key] = it }
        }
    }

    private fun build(wave: Wave, count: Int): FloatArray {
        val t = FloatArray(SIZE)
        for (h in 1..count) {
            val odd = h and 1 == 1
            val amp = when (wave) {
                Wave.SAW -> 0.62f / h
                Wave.SQUARE -> if (odd) 0.95f / h else 0f
                Wave.TRIANGLE -> if (odd) (if (h / 2 % 2 == 0) 0.81f else -0.81f) / (h * h) else 0f
                // A hollow, slightly nasal tone: odd harmonics plus a soft second and fourth.
                Wave.REED -> if (odd) 0.7f / h else if (h <= 4) 0.22f / h else 0f
                Wave.SINE -> if (h == 1) 1f else 0f
            }
            if (amp == 0f) continue
            for (i in 0 until SIZE) t[i] += amp * sine[i * h and MASK]
        }
        return t
    }
}
