package com.ds4cc.pulsevault.synth

import com.ds4cc.pulsevault.core.Signal

/** One-shot sounds, tuned to the current signal so they sit inside its music. Mono. */
enum class Sfx { JUMP, LAND, DEATH, FLAG, CLEAR, TAP, MEDAL }

object SfxBank {
    fun render(sfx: Sfx, signal: Signal): ShortArray {
        // Fold the key into C4..B4 so no signal ends up shrill or dull.
        val key = 60 + signal.root % 12
        val out = when (sfx) {
            Sfx.JUMP -> glide(midiHz(key + 7), midiHz(key + 12), 0.075f, Wave.TRIANGLE, 0.5f)
            Sfx.LAND -> land(midiHz(key - 12))
            Sfx.DEATH -> death(midiHz(key - 12))
            Sfx.FLAG -> chime(intArrayOf(key + 12, key + 19), 0.09f, 0.4f, 0.32f)
            Sfx.CLEAR -> chime(IntArray(8) { key + signal.motif[it] + if (it >= 4) 12 else 0 }, 0.11f, 0.9f, 0.3f)
            Sfx.TAP -> glide(midiHz(key + 24), midiHz(key + 19), 0.045f, Wave.SINE, 0.45f)
            Sfx.MEDAL -> chime(intArrayOf(key + 12, key + 19, key + 24, key + 31), 0.07f, 0.8f, 0.3f)
        }
        return ShortArray(out.size) { Mixer.clip(out[it]) }
    }

    private fun glide(from: Float, to: Float, seconds: Float, wave: Wave, gain: Float): FloatArray {
        val out = FloatArray((seconds * SAMPLE_RATE).toInt())
        val table = Tables.forNote(wave, maxOf(from, to))
        var ph = 0f
        for (i in out.indices) {
            val t = i / out.size.toFloat()
            val env = minOf(1f, i / 60f) * (1f - t) * (1f - t)
            out[i] = table[ph.toInt() and Tables.MASK] * env * gain
            ph += (from + (to - from) * t) * Tables.SIZE / SAMPLE_RATE
            if (ph >= Tables.SIZE) ph -= Tables.SIZE
        }
        return out
    }

    private fun land(hz: Float): FloatArray {
        val out = glide(hz * 1.5f, hz, 0.05f, Wave.SINE, 0.5f)
        val n = Noise(9)
        var low = 0f
        for (i in out.indices) {
            low += 0.2f * (n.next() - low)
            out[i] += low * 0.5f * (1f - i / out.size.toFloat())
        }
        return out
    }

    private fun death(hz: Float): FloatArray {
        val out = FloatArray((0.34f * SAMPLE_RATE).toInt())
        val saw = Tables.forNote(Wave.SAW, hz * 2)
        val n = Noise(666)
        val decay = decayCoef(0.32f)
        val crack = decayCoef(0.09f)
        var env = 1f
        var c = 1f
        var ph = 0f
        var low = 0f
        for (i in out.indices) {
            val t = i / out.size.toFloat()
            val s = saw[ph.toInt() and Tables.MASK] * 0.6f * env + n.next() * 0.55f * c
            low += (0.55f - 0.45f * t) * (s - low)
            out[i] = low * minOf(1f, i / 40f) * (1f - t)
            ph += hz * (2f - 1.75f * t) * Tables.SIZE / SAMPLE_RATE
            if (ph >= Tables.SIZE) ph -= Tables.SIZE
            env *= decay
            c *= crack
        }
        return out
    }

    private val bell = Patch(Wave.SINE, decay = 0.7f, release = 0.2f, fm = 1.5f, fmRatio = 3f, fmDecay = 0.15f)

    private fun chime(notes: IntArray, gap: Float, last: Float, gain: Float): FloatArray {
        val step = (gap * SAMPLE_RATE).toInt()
        val tail = (last * SAMPLE_RATE).toInt()
        val out = FloatArray(step * notes.size + tail)
        for ((i, m) in notes.withIndex()) {
            val b = Instruments.note(bell, m, last * 0.7f)
            val at = i * step
            for (q in 0 until minOf(b.size, out.size - at)) out[at + q] += b[q] * gain
        }
        for (i in 0 until 600) out[out.size - 1 - i] *= i / 600f
        return out
    }
}
