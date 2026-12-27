package com.ds4cc.pulsevault.synth

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders music one bar at a time. Notes are added to three stereo buses that are two bars long,
 * so anything still ringing at the bar line carries over; delay, reverb and filter state persist.
 */
class Mixer {
    enum class Bus { DRUMS, BED, LEAD }

    private val size = BAR_FRAMES * 2
    private val drumsL = FloatArray(size)
    private val drumsR = FloatArray(size)
    private val bedL = FloatArray(size)
    private val bedR = FloatArray(size)
    private val leadL = FloatArray(size)
    private val leadR = FloatArray(size)
    private val sendL = FloatArray(size)
    private val sendR = FloatArray(size)

    // Tempo-synced ping-pong delay: a dotted eighth, 3/16 of a bar.
    private val delayN = BAR_FRAMES * 3 / 16
    private val delayL = FloatArray(delayN)
    private val delayR = FloatArray(delayN)
    private var delayI = 0
    private var dampL = 0f
    private var dampR = 0f
    private val reverbL = Reverb(1423, 1789, 2137, 389)
    private val reverbR = Reverb(1493, 1723, 2203, 433)

    private var bedLp1L = 0f
    private var bedLp2L = 0f
    private var bedLp1R = 0f
    private var bedLp2R = 0f
    private var rumbleL = 0f
    private var rumbleR = 0f
    private var shelfL = 0f
    private var shelfR = 0f
    private var duck = 0f
    private var duckSmooth = 0f
    private val kickAt = IntArray(32)
    private var kicks = 0

    var duckDepth = 0.55f
    var feedback = 0.36f
    var master = 1f

    /** Adds [buf] at frame [at] of the current bar. [pan] is -1 (left) to 1 (right). */
    fun add(bus: Bus, buf: FloatArray, at: Int, gain: Float, pan: Float = 0f, send: Float = 0f) {
        val angle = (pan + 1f) * PI.toFloat() / 4f
        addTo(bus, buf, at, gain * cos(angle) * 1.4142f, gain * sin(angle) * 1.4142f, send)
    }

    /** Adds a left/right pair, used for wide pads and leads. */
    fun addPair(bus: Bus, left: FloatArray, right: FloatArray, at: Int, gain: Float, send: Float = 0f) {
        addTo(bus, left, at, gain, 0f, send)
        addTo(bus, right, at, 0f, gain, send)
    }

    fun kick(at: Int) {
        if (kicks < kickAt.size) kickAt[kicks++] = at
    }

    private fun addTo(bus: Bus, buf: FloatArray, at: Int, gl: Float, gr: Float, send: Float) {
        val l = when (bus) { Bus.DRUMS -> drumsL; Bus.BED -> bedL; Bus.LEAD -> leadL }
        val r = when (bus) { Bus.DRUMS -> drumsR; Bus.BED -> bedR; Bus.LEAD -> leadR }
        val n = min(buf.size, size - at)
        if (gl != 0f) for (i in 0 until n) l[at + i] += buf[i] * gl
        if (gr != 0f) for (i in 0 until n) r[at + i] += buf[i] * gr
        if (send > 0f) {
            val sl = gl * send
            val sr = gr * send
            if (sl != 0f) for (i in 0 until n) sendL[at + i] += buf[i] * sl
            if (sr != 0f) for (i in 0 until n) sendR[at + i] += buf[i] * sr
        }
    }

    /** Mixes the finished bar to interleaved 16-bit at [offset]; the bed filter glides between cutoffs. */
    fun finishBar(out: ShortArray, offset: Int, cutFrom: Float, cutTo: Float, reverbMix: Float) {
        val duckCoef = decayCoef(0.42f)
        var k = 0f
        var next = 0
        var o = offset
        for (i in 0 until BAR_FRAMES) {
            if (i and 127 == 0) {
                val t = i / BAR_FRAMES.toFloat()
                k = poleCoef(cutFrom + (cutTo - cutFrom) * t)
            }
            if (next < kicks && i >= kickAt[next]) {
                duck = 1f
                next++
            }
            duckSmooth += 0.02f * (duck - duckSmooth)
            duck *= duckCoef
            val g = 1f - duckDepth * duckSmooth
            bedLp1L += k * (bedL[i] - bedLp1L)
            bedLp2L += k * (bedLp1L - bedLp2L)
            bedLp1R += k * (bedR[i] - bedLp1R)
            bedLp2R += k * (bedLp1R - bedLp2R)

            val dl = delayL[delayI]
            val dr = delayR[delayI]
            dampL += 0.35f * (dl - dampL)
            dampR += 0.35f * (dr - dampR)
            // Cross-feed makes the repeats alternate sides.
            delayL[delayI] = sendL[i] + dampR * feedback
            delayR[delayI] = sendR[i] + dampL * feedback
            if (++delayI == delayN) delayI = 0
            val wl = sendL[i] * 0.6f + dl * 0.35f
            val wr = sendR[i] * 0.6f + dr * 0.35f
            val rl = reverbL.process(wl)
            val rr = reverbR.process(wr)

            val lg = 1f - (1f - g) * 0.35f
            val l = drumsL[i] + bedLp2L * g + leadL[i] * lg + dl * 0.7f + rl * reverbMix
            val r = drumsR[i] + bedLp2R * g + leadR[i] * lg + dr * 0.7f + rr * reverbMix
            // Rumble filter, then a gentle high shelf so the mix speaks on phone speakers.
            rumbleL += RUMBLE * (l - rumbleL)
            rumbleR += RUMBLE * (r - rumbleR)
            shelfL += SHELF * (l - shelfL)
            shelfR += SHELF * (r - shelfR)
            out[o++] = clip((l - rumbleL + SHELF_GAIN * (l - shelfL)) * master)
            out[o++] = clip((r - rumbleR + SHELF_GAIN * (r - shelfR)) * master)
        }
        kicks = 0
        shift(drumsL); shift(drumsR); shift(bedL); shift(bedR)
        shift(leadL); shift(leadR); shift(sendL); shift(sendR)
    }

    private fun shift(b: FloatArray) {
        System.arraycopy(b, BAR_FRAMES, b, 0, BAR_FRAMES)
        b.fill(0f, BAR_FRAMES, size)
    }

    companion object {
        private val RUMBLE = poleCoef(34f)
        private val SHELF = poleCoef(1500f)
        private const val SHELF_GAIN = 0.7f

        /** Smooth saturating limiter; output never reaches full scale. */
        fun clip(x: Float): Short {
            val c = if (x > 3f) 3f else if (x < -3f) -3f else x
            val y = c * (27f + c * c) / (27f + 9f * c * c)
            return (y * 31800f).toInt().toShort()
        }
    }
}

/** Three damped combs into one all-pass: small, cheap, good enough for a sense of space. */
private class Reverb(a: Int, b: Int, c: Int, ap: Int) {
    private val b0 = FloatArray(a)
    private val b1 = FloatArray(b)
    private val b2 = FloatArray(c)
    private val b3 = FloatArray(ap)
    private var i0 = 0
    private var i1 = 0
    private var i2 = 0
    private var i3 = 0
    private var d0 = 0f
    private var d1 = 0f
    private var d2 = 0f

    fun process(x: Float): Float {
        val v0 = b0[i0]
        val v1 = b1[i1]
        val v2 = b2[i2]
        d0 += 0.55f * (v0 - d0)
        d1 += 0.55f * (v1 - d1)
        d2 += 0.55f * (v2 - d2)
        b0[i0] = x + d0 * 0.83f
        b1[i1] = x + d1 * 0.81f
        b2[i2] = x + d2 * 0.79f
        if (++i0 == b0.size) i0 = 0
        if (++i1 == b1.size) i1 = 0
        if (++i2 == b2.size) i2 = 0
        val s = (v0 + v1 + v2) * 0.33f
        val z = b3[i3]
        val y = z - 0.5f * s
        b3[i3] = s + 0.5f * y
        if (++i3 == b3.size) i3 = 0
        return y
    }
}
