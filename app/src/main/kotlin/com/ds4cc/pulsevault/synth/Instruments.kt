package com.ds4cc.pulsevault.synth

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * A subtractive voice: up to three detuned oscillators, a sub, a two-pole low-pass with its
 * own decay envelope, and an attack/decay/sustain/release amplitude. All times in seconds.
 */
class Patch(
    val wave: Wave,
    val voices: Int = 1,
    /** Detune spread in cents between the outer oscillators. */
    val spread: Float = 0f,
    val sub: Float = 0f,
    val attack: Float = 0.004f,
    val decay: Float = 0.3f,
    val sustain: Float = 0f,
    val release: Float = 0.08f,
    val cutoff: Float = 12000f,
    /** Extra cutoff at the note start that decays over [cutoffDecay]. */
    val cutoffPeak: Float = 0f,
    val cutoffDecay: Float = 0.2f,
    /** Two-operator FM instead of the wavetable when above zero. */
    val fm: Float = 0f,
    val fmRatio: Float = 2f,
    val fmDecay: Float = 0.3f,
    val vibrato: Float = 0f,
)

object Instruments {
    /** Renders one note. [phase] offsets the oscillators so two renders form a wide stereo pair. */
    fun note(p: Patch, midi: Int, seconds: Float, phase: Float = 0f): FloatArray {
        val hold = (seconds * SAMPLE_RATE).toInt()
        val tail = (p.release * SAMPLE_RATE).toInt()
        val out = FloatArray(hold + tail)
        val hz = midiHz(midi)
        if (p.fm > 0f) fm(p, hz, out, phase) else oscillators(p, hz, out, phase)
        if (p.sub > 0f) {
            // An octave below, unless that would fall under what any speaker can play.
            val inc = (if (hz > 84f) hz * 0.5f else hz) * Tables.SIZE / SAMPLE_RATE
            var ph = 0f
            for (i in out.indices) {
                out[i] += p.sub * Tables.sine[ph.toInt() and Tables.MASK]
                ph += inc
                if (ph >= Tables.SIZE) ph -= Tables.SIZE
            }
        }
        if (p.cutoff < 12000f || p.cutoffPeak > 0f) filter(p, out)
        amplitude(p, out, hold)
        return out
    }

    private fun oscillators(p: Patch, hz: Float, out: FloatArray, phase: Float) {
        val table = Tables.forNote(p.wave, hz)
        val gain = 1f / (0.55f + 0.45f * p.voices)
        for (v in 0 until p.voices) {
            val cents = if (p.voices == 1) phase * 3f else p.spread * (v / (p.voices - 1f) - 0.5f) * (1f + phase * 0.35f)
            val base = hz * 2f.pow(cents / 1200f) * Tables.SIZE / SAMPLE_RATE
            var ph = ((v * 0.37f + phase * 0.23f) % 1f) * Tables.SIZE
            var inc = base
            var lfo = 0f
            for (i in out.indices) {
                if (p.vibrato > 0f && i and 63 == 0) {
                    lfo += 5.2f * 64 / SAMPLE_RATE
                    val depth = p.vibrato * min(1f, i / (0.35f * SAMPLE_RATE))
                    inc = base * (1f + depth * Tables.sine[(lfo * Tables.SIZE).toInt() and Tables.MASK])
                }
                val n = ph.toInt()
                val a = table[n and Tables.MASK]
                out[i] += gain * (a + (table[n + 1 and Tables.MASK] - a) * (ph - n))
                ph += inc
                if (ph >= Tables.SIZE) ph -= Tables.SIZE
            }
        }
    }

    private fun fm(p: Patch, hz: Float, out: FloatArray, phase: Float) {
        val inc = hz * (1f + phase * 0.0012f) * Tables.SIZE / SAMPLE_RATE
        val modInc = inc * p.fmRatio
        val coef = decayCoef(p.fmDecay * 2f)
        var index = p.fm * Tables.SIZE / 6.2832f
        val floor = index * 0.12f
        var c = 0f
        var m = phase * 200f
        for (i in out.indices) {
            val mod = Tables.sine[m.toInt() and Tables.MASK] * (index + floor)
            out[i] += Tables.sine[(c + mod).toInt() and Tables.MASK]
            index *= coef
            c += inc
            if (c >= Tables.SIZE) c -= Tables.SIZE
            m += modInc
            while (m >= Tables.SIZE) m -= Tables.SIZE
        }
    }

    private fun filter(p: Patch, out: FloatArray) {
        var a = 0f
        var b = 0f
        var peak = p.cutoffPeak
        val coef = decayCoef(p.cutoffDecay).pow(32)
        var k = 0f
        for (i in out.indices) {
            if (i and 31 == 0) {
                k = poleCoef(p.cutoff + peak)
                peak *= coef
            }
            a += k * (out[i] - a)
            b += k * (a - b)
            out[i] = b
        }
    }

    private fun amplitude(p: Patch, out: FloatArray, hold: Int) {
        val attack = max(1, (p.attack * SAMPLE_RATE).toInt())
        val coef = decayCoef(p.decay)
        var env = 1f
        var level = 0f
        val rel = max(1, out.size - hold)
        for (i in out.indices) {
            level = if (i < attack) i / attack.toFloat() else {
                env *= coef
                p.sustain + (1f - p.sustain) * env
            }
            if (i >= hold) {
                val r = 1f - (i - hold) / rel.toFloat()
                level *= r * r
            }
            out[i] *= level
        }
    }
}

/** Drum voices. Each is rendered once per song and then mixed like a sample. */
object Drums {
    fun kick(from: Float = 165f, to: Float = 47f, punch: Float = 0.045f, decay: Float = 0.42f, click: Float = 0.35f): FloatArray {
        val out = FloatArray((decay * 0.9f * SAMPLE_RATE).toInt())
        val pitch = decayCoef(punch * 4)
        val amp = decayCoef(decay)
        var sweep = from - to
        var ph = 0f
        var env = 1f
        val n = Noise(77)
        var c = click
        for (i in out.indices) {
            val s = Tables.sine[ph.toInt() and Tables.MASK]
            // A touch of saturation gives small speakers something to reproduce.
            val d = s * 1.7f
            out[i] = (d / (1f + (if (d < 0) -d else d) * 0.55f)) * env + n.next() * c
            c *= 0.985f
            ph += (to + sweep) * Tables.SIZE / SAMPLE_RATE
            if (ph >= Tables.SIZE) ph -= Tables.SIZE
            sweep *= pitch
            env *= amp
        }
        fadeEnd(out)
        return out
    }

    fun snare(tone: Float = 190f, body: Float = 0.55f, noise: Float = 0.75f, decay: Float = 0.2f, bright: Float = 1400f): FloatArray {
        val out = FloatArray((decay * SAMPLE_RATE).toInt())
        val n = Noise(4242)
        val amp = decayCoef(decay)
        val bodyAmp = decayCoef(decay * 0.55f)
        val hp = poleCoef(bright)
        var env = 1f
        var benv = body
        var low = 0f
        var ph = 0f
        for (i in out.indices) {
            val w = n.next()
            low += hp * (w - low)
            out[i] = (w - low) * noise * env + Tables.sine[ph.toInt() and Tables.MASK] * benv
            ph += tone * (1f + 0.5f * benv) * Tables.SIZE / SAMPLE_RATE
            if (ph >= Tables.SIZE) ph -= Tables.SIZE
            env *= amp
            benv *= bodyAmp
        }
        fadeEnd(out)
        return out
    }

    fun clap(decay: Float = 0.24f): FloatArray {
        val out = FloatArray((decay * SAMPLE_RATE).toInt())
        val n = Noise(991)
        val lp = poleCoef(4200f)
        val hp = poleCoef(900f)
        var a = 0f
        var b = 0f
        val amp = decayCoef(decay)
        val burst = decayCoef(0.022f)
        var env = 0f
        for (i in out.indices) {
            if (i == 0 || i == 420 || i == 830) env = 0.85f
            if (i == 1300) env = 1f
            a += lp * (n.next() - a)
            b += hp * (a - b)
            out[i] = (a - b) * env * 1.9f
            env *= if (i < 1300) burst else amp
        }
        fadeEnd(out)
        return out
    }

    /** Metallic hat from six clashing squares plus noise. */
    fun hat(decay: Float = 0.05f, metal: Float = 0.5f, bright: Float = 7000f): FloatArray {
        val out = FloatArray((decay * 1.1f * SAMPLE_RATE).toInt())
        val n = Noise(31337)
        val f = floatArrayOf(3271f, 4127f, 5483f, 6329f, 7541f, 8803f)
        val ph = FloatArray(6)
        val hp = poleCoef(bright)
        var low = 0f
        var low2 = 0f
        var env = 1f
        val amp = decayCoef(decay)
        for (i in out.indices) {
            var m = 0f
            for (k in 0 until 6) {
                ph[k] += f[k] / SAMPLE_RATE
                if (ph[k] >= 1f) ph[k] -= 1f
                m += if (ph[k] < 0.5f) 1f else -1f
            }
            val s = m / 6f * metal + n.next() * (1f - metal)
            low += hp * (s - low)
            val h = s - low
            low2 += hp * (h - low2)
            out[i] = (h - low2) * env * 1.6f
            env *= amp
        }
        fadeEnd(out)
        return out
    }

    fun rim(hz: Float = 1650f): FloatArray {
        val out = FloatArray(SAMPLE_RATE / 18)
        val amp = decayCoef(0.045f)
        var env = 1f
        var ph = 0f
        val n = Noise(5)
        for (i in out.indices) {
            out[i] = (Tables.sine[ph.toInt() and Tables.MASK] * 0.7f + n.next() * 0.3f) * env
            ph += hz * Tables.SIZE / SAMPLE_RATE
            if (ph >= Tables.SIZE) ph -= Tables.SIZE
            env *= amp
        }
        return out
    }

    fun tom(hz: Float): FloatArray = kick(from = hz * 1.7f, to = hz, punch = 0.06f, decay = 0.3f, click = 0.08f)

    /** Long noise wash used at section starts. */
    fun crash(seconds: Float = 1.7f): FloatArray {
        val out = hat(seconds, 0.35f, 4200f)
        val fade = SAMPLE_RATE / 300
        for (i in 0 until fade) out[i] *= i / fade.toFloat()
        return out
    }

    /** One-bar noise sweep that rises into the next section. */
    fun riser(frames: Int = BAR_FRAMES): FloatArray {
        val out = FloatArray(frames)
        val n = Noise(808)
        var a = 0f
        var b = 0f
        var k = 0f
        for (i in out.indices) {
            val t = i / frames.toFloat()
            if (i and 63 == 0) k = poleCoef(300f + 9000f * t * t)
            a += k * (n.next() - a)
            b += k * 0.35f * (a - b)
            out[i] = (a - b) * t * t
        }
        for (i in 0 until 400) out[frames - 1 - i] *= i / 400f
        return out
    }

    private fun fadeEnd(out: FloatArray) {
        val n = min(300, out.size)
        for (i in 0 until n) out[out.size - 1 - i] *= i / n.toFloat()
    }
}
