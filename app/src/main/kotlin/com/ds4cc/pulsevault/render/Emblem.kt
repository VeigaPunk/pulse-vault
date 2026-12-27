package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Line-art signs, one per signal. Used huge in the background and small on the cards. */
object Emblem {
    private const val TAU = (2 * PI).toFloat()
    private val pts = FloatArray(4 * 96)

    /** A step that eases into place on each beat, like a dial being clicked round. */
    fun ratchet(beat: Double): Float {
        val whole = Math.floor(beat)
        val f = (beat - whole).toFloat()
        val e = 1f - (1f - minOf(1f, f * 2.6f)).let { it * it * it }
        return ((whole % 720).toFloat() + e)
    }

    fun draw(c: Canvas, pen: Pen, signal: Int, x: Float, y: Float, r: Float, beat: Double, color: Int, width: Float) {
        when (signal) {
            0 -> lamp(c, pen, x, y, r, beat, color, width)
            1 -> facets(c, pen, x, y, r, beat, color, width)
            2 -> currents(c, pen, x, y, r, beat, color, width)
            3 -> hour(c, pen, x, y, r, beat, color, width)
            4 -> beacon(c, pen, x, y, r, beat, color, width)
            else -> loop(c, pen, x, y, r, beat, color, width)
        }
    }

    /** The vault dial: graduated outer ring that clicks one notch per beat. */
    fun dial(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, notch: Float, color: Int, width: Float, ticks: Int = 48) {
        pen.ring(c, x, y, r, width, color)
        pen.ring(c, x, y, r * 0.8f, width * 0.7f, color)
        rays(c, pen, x, y, r * 0.84f, r * 0.94f, ticks, notch * TAU / ticks, color, width)
        rays(c, pen, x, y, r * 0.84f, r * 1.0f, ticks / 4, notch * TAU / ticks, color, width * 1.8f)
    }

    private fun rays(c: Canvas, pen: Pen, x: Float, y: Float, r0: Float, r1: Float, n: Int, turn: Float, color: Int, width: Float) {
        for (i in 0 until n) {
            val a = turn + i * TAU / n
            pts[i * 4] = x + cos(a) * r0
            pts[i * 4 + 1] = y + sin(a) * r0
            pts[i * 4 + 2] = x + cos(a) * r1
            pts[i * 4 + 3] = y + sin(a) * r1
        }
        pen.line.color = color
        pen.line.strokeWidth = width
        c.drawLines(pts, 0, n * 4, pen.line)
    }

    /** Amber Signal: a lamp with short and long rays. */
    private fun lamp(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        val t = ratchet(beat) * TAU / 64
        pen.ring(c, x, y, r * 0.42f, w, color)
        pen.ring(c, x, y, r * 0.28f, w, color)
        rays(c, pen, x, y, r * 0.55f, r * 0.72f, 16, t, color, w)
        rays(c, pen, x, y, r * 0.55f, r, 16, t + TAU / 32, color, w)
    }

    /** Glass Circuit: nested hexagons turning against each other, joined at the corners. */
    private fun facets(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        val t = ratchet(beat) * TAU / 96
        polygon(c, pen, x, y, r, 6, t, color, w)
        polygon(c, pen, x, y, r * 0.66f, 6, -t + TAU / 12, color, w)
        polygon(c, pen, x, y, r * 0.33f, 6, t, color, w)
        for (i in 0 until 6) {
            val a = t + i * TAU / 6
            val b = -t + TAU / 12 + i * TAU / 6
            pts[i * 4] = x + cos(a) * r
            pts[i * 4 + 1] = y + sin(a) * r
            pts[i * 4 + 2] = x + cos(b) * r * 0.66f
            pts[i * 4 + 3] = y + sin(b) * r * 0.66f
        }
        c.drawLines(pts, 0, 24, pen.line)
    }

    private fun polygon(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, n: Int, turn: Float, color: Int, w: Float) {
        for (i in 0 until n) {
            val a = turn + i * TAU / n
            val b = turn + (i + 1) * TAU / n
            pts[i * 4] = x + cos(a) * r
            pts[i * 4 + 1] = y + sin(a) * r
            pts[i * 4 + 2] = x + cos(b) * r
            pts[i * 4 + 3] = y + sin(b) * r
        }
        pen.line.color = color
        pen.line.strokeWidth = w
        c.drawLines(pts, 0, n * 4, pen.line)
    }

    /** Violet Current: a bundle of phase-shifted waves held in a ring. */
    private fun currents(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        pen.ring(c, x, y, r, w, color)
        val phase = ((beat % 32) * 0.35).toFloat()
        for (k in -1..1) wave(c, pen, x, y + k * r * 0.2f, r * 0.94f, r * (0.3f - 0.07f * k), 1.5f, phase + k * 0.8f, color, w)
    }

    private fun wave(c: Canvas, pen: Pen, x: Float, y: Float, half: Float, amp: Float, cycles: Float, phase: Float, color: Int, w: Float) {
        val n = 40
        for (i in 0 until n) {
            val a = i / n.toFloat() * 2 - 1
            val b = (i + 1) / n.toFloat() * 2 - 1
            pts[i * 4] = x + a * half
            pts[i * 4 + 1] = y + sin(a * cycles * TAU / 2 + phase) * amp * (1 - a * a)
            pts[i * 4 + 2] = x + b * half
            pts[i * 4 + 3] = y + sin(b * cycles * TAU / 2 + phase) * amp * (1 - b * b)
        }
        pen.line.color = color
        pen.line.strokeWidth = w
        c.drawLines(pts, 0, n * 4, pen.line)
    }

    /** Blue Hour: a clock face whose hands move with the music. */
    private fun hour(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        pen.ring(c, x, y, r, w, color)
        rays(c, pen, x, y, r * 0.84f, r * 0.93f, 12, 0f, color, w)
        val m = ratchet(beat) * TAU / 48 - TAU / 4
        val h = (ratchet(beat) / 12f) * TAU / 48 + 0.7f
        pen.stroke(c, x, y, x + cos(m) * r * 0.72f, y + sin(m) * r * 0.72f, w * 1.4f, color)
        pen.stroke(c, x, y, x + cos(h) * r * 0.46f, y + sin(h) * r * 0.46f, w * 2f, color)
        pen.arc(c, x, y, r * 0.6f, 200f, 140f, w, color)
        pen.circle(c, x, y, w * 2.4f, color)
    }

    /** Last Transmission: a mast throwing arcs that step outward on every beat. */
    private fun beacon(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        val top = y - r * 0.25f
        pen.stroke(c, x, top, x - r * 0.3f, y + r, w, color)
        pen.stroke(c, x, top, x + r * 0.3f, y + r, w, color)
        for (i in 1..3) {
            val q = i / 4f
            pen.stroke(c, x - r * 0.3f * q, top + (y + r - top) * q, x + r * 0.3f * q, top + (y + r - top) * q, w, color)
        }
        pen.circle(c, x, top, w * 2.6f, color)
        val f = (beat - Math.floor(beat)).toFloat()
        for (i in 0 until 4) {
            val k = (i + f) / 4f
            val a = color.fade((color ushr 24) / 255f * (1f - k) * 1.3f)
            pen.arc(c, x, top, r * (0.2f + 0.8f * k), -42f, 84f, w, a)
            pen.arc(c, x, top, r * (0.2f + 0.8f * k), 138f, 84f, w, a)
        }
    }

    /** Open Channel: a lemniscate with a bead running round it, one lap every four beats. */
    private fun loop(c: Canvas, pen: Pen, x: Float, y: Float, r: Float, beat: Double, color: Int, w: Float) {
        val n = 64
        for (i in 0 until n) {
            lemniscate(i * TAU / n, x, y, r, i * 4)
            lemniscate((i + 1) * TAU / n, x, y, r, i * 4 + 2)
        }
        pen.line.color = color
        pen.line.strokeWidth = w
        c.drawLines(pts, 0, n * 4, pen.line)
        lemniscate(((beat / 4) % 1.0).toFloat() * TAU, x, y, r, 0)
        pen.circle(c, pts[0], pts[1], w * 3f, color)
    }

    private fun lemniscate(t: Float, x: Float, y: Float, r: Float, at: Int) {
        val d = 1 + sin(t) * sin(t)
        pts[at] = x + r * cos(t) / d
        pts[at + 1] = y + r * 1.25f * sin(t) * cos(t) / d
    }
}
